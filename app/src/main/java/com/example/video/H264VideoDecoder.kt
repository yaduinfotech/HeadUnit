package com.example.video

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.os.SystemClock
import android.view.Surface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.Closeable
import java.nio.ByteBuffer

/**
 * Low-latency H.264 (`video/avc`) [MediaCodec] decoder rendering directly into a [SurfaceView]'s
 * [Surface]. Selects hardware-accelerated or software-only AVC decoders via [MediaCodecList],
 * applies low-latency format flags, extracts Annex-B SPS/PPS codec-specific data (`csd-0`/`csd-1`),
 * and reports real decode/render telemetry.
 */
class H264VideoDecoder(
    initialConfig: VideoDecoderConfig = VideoDecoderConfig(),
    private val maxQueuedPackets: Int = DEFAULT_MAX_QUEUED_PACKETS,
    private val maxInputSizeBytes: Int = DEFAULT_MAX_INPUT_SIZE_BYTES,
    private val onFrameRenderedAck: (sessionId: Int) -> Unit = {},
    private val onLog: (isError: Boolean, tag: String, message: String) -> Unit = { _, _, _ -> },
) : Closeable {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val codecMutex = Mutex()
    private val packetQueue = Channel<EncodedVideoPacket>(capacity = maxQueuedPackets)

    private val _config = MutableStateFlow(initialConfig)
    val config: StateFlow<VideoDecoderConfig> = _config.asStateFlow()

    private val _decoderState = MutableStateFlow<VideoDecoderState>(VideoDecoderState.WaitingForSurface)
    val decoderState: StateFlow<VideoDecoderState> = _decoderState.asStateFlow()

    private val _telemetry = MutableStateFlow(VideoTelemetry())
    val telemetry: StateFlow<VideoTelemetry> = _telemetry.asStateFlow()

    @Volatile
    private var currentSurface: Surface? = null

    @Volatile
    private var mediaCodec: MediaCodec? = null

    @Volatile
    private var activeCodecName: String? = null

    @Volatile
    private var activeCodecIsHardware: Boolean = true

    @Volatile
    private var activeConfig: VideoDecoderConfig? = null

    @Volatile
    private var cachedSps: ByteArray? = null

    @Volatile
    private var cachedPps: ByteArray? = null

    @Volatile
    private var drainRunning: Boolean = false

    private var feedJob: Job? = null
    private var drainJob: Job? = null
    private var activeSessionId: Int = 0
    private var pendingAckCount: Int = 0

    init {
        startFeedLoop()
    }

    fun attachSurface(surface: Surface) {
        if (!surface.isValid) return
        val cfg = _config.value
        if (currentSurface === surface && mediaCodec != null && activeConfig == cfg) {
            return
        }
        currentSurface = surface
        scope.launch {
            configureDecoderLocked(surface, cfg)
        }
    }

    fun detachSurface() {
        currentSurface = null
        scope.launch {
            releaseCodecLocked(resetToWaiting = true)
        }
    }

    fun updateConfig(newConfig: VideoDecoderConfig) {
        val previous = _config.value
        _config.value = newConfig
        val needsReconfigure = previous.resolution != newConfig.resolution ||
            previous.targetFps != newConfig.targetFps ||
            previous.useHardwareDecoder != newConfig.useHardwareDecoder

        if (needsReconfigure) {
            onLog(
                false,
                "VIDEO",
                "Config updated: ${newConfig.resolution.label}@${newConfig.targetFps}fps, ${newConfig.dpi} DPI, ${if (newConfig.useHardwareDecoder) "HW" else "SW"} decoder",
            )
            val surface = currentSurface
            if (surface != null && surface.isValid) {
                scope.launch {
                    configureDecoderLocked(surface, newConfig)
                }
            }
        }
    }

    fun setActiveSessionId(sessionId: Int) {
        activeSessionId = sessionId
    }

    /**
     * Parses and enqueues an incoming AAP Video Channel packet (`0x0000` with 8-byte BE
     * timestamp prefix or `0x0001` raw H.264 NAL units).
     */
    fun enqueueVideoPacket(messageId: Int, payload: ByteArray) {
        val (timestampUs, nalBytes) = when (messageId) {
            AapVideoMessageId.MEDIA_WITH_TIMESTAMP -> H264NalParser.stripMediaTimestampHeader(payload)
            AapVideoMessageId.MEDIA_DATA -> (SystemClock.elapsedRealtimeNanos() / 1_000L) to payload
            else -> return
        }
        if (nalBytes.isEmpty()) return

        _telemetry.update { it.copy(bytesReceived = it.bytesReceived + nalBytes.size.toLong()) }

        val nalUnits = H264NalParser.extractNalUnits(nalBytes)
        var foundConfigUpdate = false
        var hasIdr = false
        for (unit in nalUnits) {
            when {
                unit.isSps -> {
                    cachedSps = unit.bytes
                    foundConfigUpdate = true
                }

                unit.isPps -> {
                    cachedPps = unit.bytes
                    foundConfigUpdate = true
                }

                unit.isIdr -> hasIdr = true
            }
        }

        if (foundConfigUpdate || hasIdr) {
            _telemetry.update { prev ->
                prev.copy(
                    spsDetected = cachedSps != null,
                    ppsDetected = cachedPps != null,
                    keyframeCount = if (hasIdr) prev.keyframeCount + 1 else prev.keyframeCount,
                )
            }
        }

        val packet = EncodedVideoPacket(
            data = nalBytes,
            presentationTimeUs = timestampUs,
            isCodecConfig = foundConfigUpdate && !hasIdr,
            isKeyFrame = hasIdr,
        )

        val enqueued = packetQueue.trySend(packet).isSuccess
        if (!enqueued) {
            _telemetry.update { it.copy(droppedPackets = it.droppedPackets + 1) }
        }
    }

    fun resetTelemetry() {
        _telemetry.value = VideoTelemetry(
            codecName = activeCodecName,
            isHardwareAccelerated = activeCodecIsHardware,
            spsDetected = cachedSps != null,
            ppsDetected = cachedPps != null,
        )
    }

    override fun close() {
        drainRunning = false
        packetQueue.close()
        feedJob?.cancel()
        val job = drainJob
        drainJob = null
        job?.cancel()
        if (job != null) {
            kotlinx.coroutines.runBlocking {
                kotlinx.coroutines.withTimeoutOrNull(250L) { job.join() }
            }
        }
        currentSurface = null
        activeConfig = null
        val codec = mediaCodec
        mediaCodec = null
        if (codec != null) {
            runCatching { codec.stop() }
            runCatching { codec.release() }
        }
        scope.cancel()
    }

    private fun startFeedLoop() {
        feedJob = scope.launch {
            try {
                for (packet in packetQueue) {
                    feedPacket(packet)
                }
            } catch (_: CancellationException) {
                // Normal shutdown
            }
        }
    }

    private fun startDrainLoop(codec: MediaCodec) {
        drainRunning = true
        drainJob = scope.launch {
            val bufferInfo = MediaCodec.BufferInfo()
            while (isActive && drainRunning && mediaCodec === codec) {
                val outputIndex = try {
                    codec.dequeueOutputBuffer(bufferInfo, OUTPUT_TIMEOUT_US)
                } catch (_: IllegalStateException) {
                    break
                } catch (_: MediaCodec.CodecException) {
                    break
                }

                if (!drainRunning || mediaCodec !== codec) {
                    if (outputIndex >= 0) {
                        runCatching { codec.releaseOutputBuffer(outputIndex, false) }
                    }
                    break
                }

                if (outputIndex >= 0) {
                    val render = bufferInfo.size > 0
                    try {
                        codec.releaseOutputBuffer(outputIndex, render)
                        if (render) {
                            _telemetry.update { prev ->
                                prev.copy(
                                    framesRendered = prev.framesRendered + 1,
                                    lastPresentationTimeUs = bufferInfo.presentationTimeUs,
                                )
                            }
                            if (_decoderState.value is VideoDecoderState.Ready) {
                                val cfg = _config.value
                                _decoderState.value = VideoDecoderState.Decoding(
                                    codecName = activeCodecName ?: "video/avc",
                                    isHardwareAccelerated = activeCodecIsHardware,
                                    width = cfg.resolution.width,
                                    height = cfg.resolution.height,
                                )
                            }
                            pendingAckCount++
                            if (pendingAckCount >= ACK_BATCH_SIZE) {
                                pendingAckCount = 0
                                onFrameRenderedAck(activeSessionId)
                            }
                        }
                    } catch (_: IllegalStateException) {
                        break
                    }
                }
            }
        }
    }

    private suspend fun feedPacket(packet: EncodedVideoPacket) {
        codecMutex.withLock {
            val codec = mediaCodec ?: return
            try {
                val inputIndex = codec.dequeueInputBuffer(INPUT_TIMEOUT_US)
                if (inputIndex < 0) {
                    _telemetry.update { it.copy(droppedPackets = it.droppedPackets + 1) }
                    return
                }
                val inputBuffer = codec.getInputBuffer(inputIndex) ?: return
                inputBuffer.clear()
                if (packet.data.size > inputBuffer.remaining()) {
                    _telemetry.update { it.copy(droppedPackets = it.droppedPackets + 1) }
                    codec.queueInputBuffer(inputIndex, 0, 0, packet.presentationTimeUs, 0)
                    return
                }
                inputBuffer.put(packet.data)
                var flags = 0
                if (packet.isCodecConfig) flags = flags or MediaCodec.BUFFER_FLAG_CODEC_CONFIG
                if (packet.isKeyFrame) flags = flags or MediaCodec.BUFFER_FLAG_KEY_FRAME
                codec.queueInputBuffer(inputIndex, 0, packet.data.size, packet.presentationTimeUs, flags)
                _telemetry.update { it.copy(framesQueued = it.framesQueued + 1) }
            } catch (e: Exception) {
                onLog(true, "VIDEO", "Input feed error: ${e.message ?: e.javaClass.simpleName}")
                _telemetry.update { it.copy(droppedPackets = it.droppedPackets + 1) }
            }
        }
    }

    private suspend fun configureDecoderLocked(surface: Surface, cfg: VideoDecoderConfig) {
        codecMutex.withLock {
            if (currentSurface !== surface || !surface.isValid) return
            if (mediaCodec != null && activeConfig == cfg) return

            releaseCodecInternal()
            val selected = selectAvcDecoder(preferHardware = cfg.useHardwareDecoder)
            if (selected == null) {
                val msg = "No H.264 (video/avc) MediaCodec decoder available on this device."
                _decoderState.value = VideoDecoderState.Error(msg)
                onLog(true, "VIDEO", msg)
                return
            }

            try {
                val format = MediaFormat.createVideoFormat(
                    MIME_AVC,
                    cfg.resolution.width,
                    cfg.resolution.height,
                ).apply {
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, maxInputSizeBytes)
                    setInteger(MediaFormat.KEY_PRIORITY, 0) // Real-time priority
                    setInteger(MediaFormat.KEY_OPERATING_RATE, cfg.targetFps)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
                    }
                    cachedSps?.let { setByteBuffer("csd-0", ByteBuffer.wrap(it)) }
                    cachedPps?.let { setByteBuffer("csd-1", ByteBuffer.wrap(it)) }
                }

                val codec = MediaCodec.createByCodecName(selected.name)
                codec.configure(format, surface, null, 0)
                codec.start()

                mediaCodec = codec
                activeConfig = cfg
                activeCodecName = selected.name
                activeCodecIsHardware = selected.isHardware
                _telemetry.update {
                    it.copy(
                        codecName = selected.name,
                        isHardwareAccelerated = selected.isHardware,
                    )
                }
                _decoderState.value = VideoDecoderState.Ready(
                    codecName = selected.name,
                    isHardwareAccelerated = selected.isHardware,
                    width = cfg.resolution.width,
                    height = cfg.resolution.height,
                )
                startDrainLoop(codec)
                onLog(
                    false,
                    "VIDEO",
                    "Configured ${selected.name} (${if (selected.isHardware) "HW" else "SW"}) @ ${cfg.resolution.width}x${cfg.resolution.height}",
                )
            } catch (e: Exception) {
                val msg = "MediaCodec configure failed (${selected.name}): ${e.message ?: e.javaClass.simpleName}"
                _decoderState.value = VideoDecoderState.Error(msg)
                onLog(true, "VIDEO", msg)
                releaseCodecInternal()
            }
        }
    }

    private suspend fun releaseCodecLocked(resetToWaiting: Boolean) {
        codecMutex.withLock {
            releaseCodecInternal()
            if (resetToWaiting) {
                _decoderState.value = VideoDecoderState.WaitingForSurface
            }
        }
    }

    private suspend fun releaseCodecInternal() {
        drainRunning = false
        val job = drainJob
        drainJob = null
        if (job != null) {
            job.cancel()
            job.join()
        }
        val codec = mediaCodec
        mediaCodec = null
        activeConfig = null
        pendingAckCount = 0
        if (codec != null) {
            runCatching { codec.stop() }
            runCatching { codec.release() }
        }
    }

    private fun selectAvcDecoder(preferHardware: Boolean): SelectedCodec? {
        val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val candidates = codecList.codecInfos
            .filter { !it.isEncoder && it.supportedTypes.any { t -> t.equals(MIME_AVC, ignoreCase = true) } }
            .map { info ->
                SelectedCodec(
                    name = info.name,
                    isHardware = isHardwareDecoder(info),
                )
            }

        if (candidates.isEmpty()) return null
        return candidates.firstOrNull { it.isHardware == preferHardware }
            ?: candidates.first()
    }

    private fun isHardwareDecoder(info: MediaCodecInfo): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            info.isHardwareAccelerated && !info.isSoftwareOnly
        } else {
            val lower = info.name.lowercase()
            !lower.startsWith("omx.google.") &&
                !lower.startsWith("c2.android.") &&
                !lower.contains(".sw.")
        }
    }

    private data class SelectedCodec(
        val name: String,
        val isHardware: Boolean,
    )

    private data class EncodedVideoPacket(
        val data: ByteArray,
        val presentationTimeUs: Long,
        val isCodecConfig: Boolean,
        val isKeyFrame: Boolean,
    )

    companion object {
        const val MIME_AVC = MediaFormat.MIMETYPE_VIDEO_AVC
        private const val DEFAULT_MAX_QUEUED_PACKETS = 24
        private const val DEFAULT_MAX_INPUT_SIZE_BYTES = 1_048_576
        private const val TARGET_FRAME_RATE = 60
        private const val INPUT_TIMEOUT_US = 8_000L
        private const val OUTPUT_TIMEOUT_US = 10_000L
        private const val ACK_BATCH_SIZE = 1
    }
}
