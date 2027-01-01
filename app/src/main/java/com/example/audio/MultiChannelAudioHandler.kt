package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.audiofx.Equalizer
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.Closeable
import java.nio.ByteBuffer

/**
 * Low-latency multi-channel [AudioTrack] router handling separate Media (`USAGE_MEDIA`),
 * Navigation/TTS (`USAGE_ASSISTANCE_NAVIGATION_GUIDANCE`), and Phone Call/System
 * (`USAGE_VOICE_COMMUNICATION`) streams. Supports both raw 16-bit PCM and AAC decoding via
 * [MediaCodec] (`audio/mp4a-latm`), with per-channel enable toggles for Bluetooth pass-through.
 */
class MultiChannelAudioHandler(
    initialConfig: AudioSinkConfig = AudioSinkConfig(),
    private val maxQueuePacketsPerChannel: Int = DEFAULT_MAX_QUEUE_PACKETS,
    private val onAudioAck: (channelId: Int) -> Unit = {},
    private val onLog: (isError: Boolean, tag: String, message: String) -> Unit = { _, _, _ -> },
) : Closeable {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _config = MutableStateFlow(initialConfig)
    val config: StateFlow<AudioSinkConfig> = _config.asStateFlow()

    private val _telemetry = MutableStateFlow(
        AudioSinkType.entries.associateWith { type ->
            AudioChannelTelemetry(
                sinkType = type,
                enabled = initialConfig.isEnabled(type),
            )
        },
    )
    val telemetry: StateFlow<Map<AudioSinkType, AudioChannelTelemetry>> = _telemetry.asStateFlow()

    private val _eqPreset = MutableStateFlow(EqPreset.FLAT)
    val eqPreset: StateFlow<EqPreset> = _eqPreset.asStateFlow()

    private val _eqEffectAvailable = MutableStateFlow(true)
    val eqEffectAvailable: StateFlow<Boolean> = _eqEffectAvailable.asStateFlow()

    @Volatile
    private var isDucked: Boolean = false

    @Volatile
    private var speedVolumeGain: Float = 1.0f

    private val players: Map<AudioSinkType, ChannelAudioPlayer> =
        AudioSinkType.entries.associateWith { sinkType ->
            ChannelAudioPlayer(
                sinkType = sinkType,
                scope = scope,
                queueCapacity = maxQueuePacketsPerChannel,
                onAck = { onAudioAck(sinkType.channelId) },
                onTelemetryUpdate = { update ->
                    _telemetry.update { current ->
                        current + (sinkType to update)
                    }
                },
                onEqAvailabilityChanged = { available ->
                    if (sinkType == AudioSinkType.MEDIA) {
                        _eqEffectAvailable.value = available
                    }
                },
                onLog = onLog,
            )
        }

    init {
        applyConfigToPlayers(initialConfig)
    }

    fun setEqPreset(preset: EqPreset) {
        _eqPreset.value = preset
        players[AudioSinkType.MEDIA]?.setEqPreset(preset)
        onLog(false, "EQ", "Equalizer preset set to ${preset.label}")
    }

    fun setDuckingEnabled(ducked: Boolean) {
        if (isDucked == ducked) return
        isDucked = ducked
        applyEffectiveVolumeGain()
        onLog(false, "AUDIO", if (ducked) "Audio ducked for reverse camera (25%)" else "Audio volume restored")
    }

    fun setSpeedVolumeGain(gain: Float) {
        val safe = gain.coerceIn(0f, 1f)
        if (kotlin.math.abs(speedVolumeGain - safe) < 0.01f) return
        speedVolumeGain = safe
        applyEffectiveVolumeGain()
    }

    private fun applyEffectiveVolumeGain() {
        val effective = SpeedVolumeController.combineWithDucking(
            speedGain = speedVolumeGain,
            isDucked = isDucked,
            duckGain = DUCK_VOLUME_GAIN,
        )
        players[AudioSinkType.MEDIA]?.setVolumeGain(effective)
        players[AudioSinkType.NAVIGATION]?.setVolumeGain(effective)
    }

    fun updateConfig(newConfig: AudioSinkConfig) {
        val prev = _config.value
        _config.value = newConfig
        applyConfigToPlayers(newConfig)
        for (type in AudioSinkType.entries) {
            if (prev.isEnabled(type) != newConfig.isEnabled(type)) {
                val stateLabel = if (newConfig.isEnabled(type)) "enabled" else "muted (BT pass-through)"
                onLog(false, "AUDIO", "${type.label} sink $stateLabel")
            }
        }
        if (prev.codecFormat != newConfig.codecFormat) {
            onLog(false, "AUDIO", "Audio codec mode set to ${newConfig.codecFormat.label}")
        }
    }

    fun enqueueAudioPacket(channelId: Int, messageId: Int, payload: ByteArray) {
        val sinkType = AudioSinkType.fromChannelId(channelId) ?: return
        if (!_config.value.isEnabled(sinkType)) return
        val audioBytes = AapAudioFormatDetector.extractAudioPayload(messageId, payload)
        if (audioBytes.isEmpty()) return
        players[sinkType]?.enqueue(audioBytes, _config.value.codecFormat)
    }

    fun resetTelemetry() {
        val cfg = _config.value
        _telemetry.value = AudioSinkType.entries.associateWith { type ->
            val current = _telemetry.value[type]
            AudioChannelTelemetry(
                sinkType = type,
                enabled = cfg.isEnabled(type),
                activeCodec = if (cfg.isEnabled(type)) "STANDBY" else "BT BYPASS",
                isTrackInitialized = current?.isTrackInitialized ?: false,
            )
        }
    }

    /**
     * Releases native AudioTrack / AAC MediaCodec resources for channels that are disabled
     * or currently idle (when [isSessionActive] is false).
     */
    fun trimIdleResources(isSessionActive: Boolean) {
        val cfg = _config.value
        for ((type, player) in players) {
            if (!cfg.isEnabled(type) || !isSessionActive) {
                player.releaseIfIdle(forceRelease = !isSessionActive)
            }
        }
    }

    override fun close() {
        players.values.forEach { it.close() }
        scope.cancel()
    }

    private fun applyConfigToPlayers(cfg: AudioSinkConfig) {
        for (type in AudioSinkType.entries) {
            val enabled = cfg.isEnabled(type)
            players[type]?.setEnabled(enabled)
            _telemetry.update { current ->
                val existing = current[type] ?: AudioChannelTelemetry(type)
                current + (
                    type to existing.copy(
                        enabled = enabled,
                        activeCodec = if (!enabled) "BT BYPASS" else existing.activeCodec.takeUnless { it == "BT BYPASS" } ?: "STANDBY",
                    )
                    )
            }
        }
    }

    private class ChannelAudioPlayer(
        private val sinkType: AudioSinkType,
        private val scope: CoroutineScope,
        queueCapacity: Int,
        private val onAck: () -> Unit,
        private val onTelemetryUpdate: (AudioChannelTelemetry) -> Unit,
        private val onEqAvailabilityChanged: (Boolean) -> Unit,
        private val onLog: (Boolean, String, String) -> Unit,
    ) : Closeable {

        private val queue = Channel<QueuedAudio>(capacity = queueCapacity)
        private val resourceMutex = Mutex()
        private var workerJob: Job? = null

        @Volatile
        private var enabled: Boolean = true

        @Volatile
        private var audioTrack: AudioTrack? = null

        @Volatile
        private var equalizer: Equalizer? = null

        @Volatile
        private var pendingEqPreset: EqPreset = EqPreset.FLAT

        @Volatile
        private var volumeGain: Float = 1.0f

        @Volatile
        private var aacDecoder: MediaCodec? = null

        private var packetsReceived: Long = 0L
        private var bytesPlayed: Long = 0L
        private var currentCodecLabel: String = "STANDBY"
        private var currentSampleRate: Int = sinkType.defaultSampleRateHz
        private var currentChannels: Int = sinkType.defaultChannelCount

        init {
            workerJob = scope.launch {
                try {
                    for (item in queue) {
                        if (!enabled) continue
                        processItem(item)
                    }
                } catch (_: CancellationException) {
                    // Normal shutdown
                }
            }
        }

        fun setEnabled(isEnabled: Boolean) {
            enabled = isEnabled
            if (!isEnabled) {
                scope.launch {
                    resourceMutex.withLock { releaseResourcesLocked() }
                }
            }
        }

        fun setEqPreset(preset: EqPreset) {
            pendingEqPreset = preset
            val eq = equalizer ?: return
            applyEqPresetToEffect(eq, preset)
        }

        fun setVolumeGain(gain: Float) {
            val safe = gain.coerceIn(0f, 1f)
            volumeGain = safe
            audioTrack?.let { track ->
                if (track.state == AudioTrack.STATE_INITIALIZED) {
                    runCatching { track.setVolume(safe) }
                }
            }
        }

        fun enqueue(data: ByteArray, codecMode: AudioCodecFormat) {
            if (!enabled) return
            queue.trySend(QueuedAudio(data, codecMode))
        }

        fun releaseIfIdle(forceRelease: Boolean) {
            if (!forceRelease && enabled) return
            scope.launch {
                resourceMutex.withLock {
                    if (forceRelease || !enabled) {
                        releaseResourcesLocked()
                        emitTelemetry()
                    }
                }
            }
        }

        override fun close() {
            enabled = false
            queue.close()
            val job = workerJob
            workerJob = null
            job?.cancel()
            if (job != null) {
                runBlocking {
                    withTimeoutOrNull(200L) { job.join() }
                }
            }
            releaseResourcesSync()
        }

        private suspend fun processItem(item: QueuedAudio) {
            resourceMutex.withLock {
                if (!enabled) return
                packetsReceived++
                val isAac = when (item.codecMode) {
                    AudioCodecFormat.AAC_ADTS -> true
                    AudioCodecFormat.PCM_16BIT -> false
                    AudioCodecFormat.AUTO -> AapAudioFormatDetector.isAdtsAacFrame(item.data)
                }

                if (isAac) {
                    currentCodecLabel = "AAC"
                    val pcm = decodeAacToPcm(item.data)
                    if (pcm.isNotEmpty()) {
                        writePcmToTrack(pcm)
                    }
                } else {
                    currentCodecLabel = "PCM16"
                    writePcmToTrack(item.data)
                }
                emitTelemetry()
                onAck()
            }
        }

        private fun writePcmToTrack(pcm: ByteArray) {
            val track = ensureAudioTrack() ?: return
            val written = runCatching {
                track.write(pcm, 0, pcm.size, AudioTrack.WRITE_NON_BLOCKING)
            }.getOrDefault(0)
            if (written > 0) {
                bytesPlayed += written.toLong()
            }
        }

        private fun ensureAudioTrack(): AudioTrack? {
            audioTrack?.let { if (it.state == AudioTrack.STATE_INITIALIZED) return it }
            val minBuffer = AudioTrack.getMinBufferSize(
                currentSampleRate,
                if (currentChannels >= 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            if (minBuffer <= 0) {
                onLog(true, "AUDIO", "Invalid minBufferSize for ${sinkType.label} ($currentSampleRate Hz)")
                return null
            }

            return runCatching {
                val attrs = AudioAttributes.Builder()
                    .setUsage(sinkType.audioUsage)
                    .setContentType(sinkType.contentType)
                    .build()

                val format = AudioFormat.Builder()
                    .setSampleRate(currentSampleRate)
                    .setChannelMask(
                        if (currentChannels >= 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO,
                    )
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build()

                AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(minBuffer * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                    .build()
                    .also {
                        it.setVolume(volumeGain)
                        it.play()
                        audioTrack = it
                        if (sinkType == AudioSinkType.MEDIA) {
                            attachEqualizer(it.audioSessionId)
                        }
                        onLog(
                            false,
                            "AUDIO",
                            "AudioTrack ready: ${sinkType.shortLabel} @ ${currentSampleRate}Hz/${currentChannels}ch (low-latency)",
                        )
                    }
            }.onFailure { err ->
                onLog(true, "AUDIO", "AudioTrack init failed (${sinkType.shortLabel}): ${err.message}")
            }.getOrNull()
        }

        private fun attachEqualizer(sessionId: Int) {
            releaseEqualizerOnly()
            if (sessionId == 0) {
                onEqAvailabilityChanged(false)
                return
            }
            runCatching {
                Equalizer(0, sessionId).apply {
                    enabled = true
                    applyEqPresetToEffect(this, pendingEqPreset)
                    equalizer = this
                    onEqAvailabilityChanged(true)
                }
            }.onFailure { err ->
                onEqAvailabilityChanged(false)
                onLog(false, "EQ", "Platform Equalizer unavailable: ${err.message ?: err.javaClass.simpleName}")
            }
        }

        private fun applyEqPresetToEffect(eq: Equalizer, preset: EqPreset) {
            runCatching {
                val bandCount = eq.numberOfBands.toInt()
                if (bandCount <= 0) return
                val range = eq.bandLevelRange ?: return
                val centerFreqsHz = IntArray(bandCount) { band ->
                    (eq.getCenterFreq(band.toShort()) / 1_000).coerceAtLeast(20)
                }
                val levelsMb = EqPreset.computeBandLevelsMb(
                    preset = preset,
                    bandCenterFreqHz = centerFreqsHz,
                    minMb = range[0],
                    maxMb = range[1],
                )
                for (band in 0 until bandCount) {
                    eq.setBandLevel(band.toShort(), levelsMb[band])
                }
            }.onFailure { err ->
                onLog(true, "EQ", "Failed applying EQ preset ${preset.label}: ${err.message}")
            }
        }

        private fun decodeAacToPcm(aacFrame: ByteArray): ByteArray {
            val decoder = ensureAacDecoder() ?: return ByteArray(0)
            return try {
                val inIdx = decoder.dequeueInputBuffer(CODEC_TIMEOUT_US)
                if (inIdx >= 0) {
                    val inBuf = decoder.getInputBuffer(inIdx) ?: return ByteArray(0)
                    inBuf.clear()
                    val len = minOf(aacFrame.size, inBuf.remaining())
                    inBuf.put(aacFrame, 0, len)
                    decoder.queueInputBuffer(inIdx, 0, len, 0L, 0)
                }

                val info = MediaCodec.BufferInfo()
                val pcmOut = mutableListOf<Byte>()
                while (true) {
                    val outIdx = decoder.dequeueOutputBuffer(info, CODEC_TIMEOUT_US)
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val fmt = decoder.outputFormat
                        val sr = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        val ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        if (sr != currentSampleRate || ch != currentChannels) {
                            currentSampleRate = sr
                            currentChannels = ch
                            releaseAudioTrackOnly()
                        }
                        continue
                    }
                    if (outIdx < 0) break
                    val outBuf = decoder.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        val chunk = ByteArray(info.size)
                        outBuf.get(chunk)
                        chunk.forEach { pcmOut.add(it) }
                    }
                    decoder.releaseOutputBuffer(outIdx, false)
                }
                pcmOut.toByteArray()
            } catch (e: Exception) {
                onLog(true, "AUDIO", "AAC decode error (${sinkType.shortLabel}): ${e.message}")
                ByteArray(0)
            }
        }

        private fun ensureAacDecoder(): MediaCodec? {
            aacDecoder?.let { return it }
            return runCatching {
                val format = MediaFormat.createAudioFormat(
                    MediaFormat.MIMETYPE_AUDIO_AAC,
                    currentSampleRate,
                    currentChannels,
                ).apply {
                    setInteger(MediaFormat.KEY_IS_ADTS, 1)
                    setInteger(
                        MediaFormat.KEY_AAC_PROFILE,
                        MediaCodecInfo.CodecProfileLevel.AACObjectLC,
                    )
                    // Standard 2-byte AudioSpecificConfig for AAC-LC
                    val asc = buildAacAudioSpecificConfig(currentSampleRate, currentChannels)
                    setByteBuffer("csd-0", ByteBuffer.wrap(asc))
                }
                MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                    configure(format, null, null, 0)
                    start()
                    aacDecoder = this
                    onLog(false, "AUDIO", "AAC MediaCodec decoder initialized (${sinkType.shortLabel})")
                }
            }.onFailure { err ->
                onLog(true, "AUDIO", "AAC decoder init failed (${sinkType.shortLabel}): ${err.message}")
            }.getOrNull()
        }

        private fun releaseResourcesLocked() {
            releaseResourcesSync()
        }

        private fun releaseResourcesSync() {
            releaseAudioTrackOnly()
            val decoder = aacDecoder
            aacDecoder = null
            if (decoder != null) {
                runCatching { decoder.stop() }
                runCatching { decoder.release() }
            }
        }

        private fun releaseAudioTrackOnly() {
            releaseEqualizerOnly()
            val track = audioTrack
            audioTrack = null
            if (track != null) {
                runCatching { track.pause() }
                runCatching { track.flush() }
                runCatching { track.release() }
            }
        }

        private fun releaseEqualizerOnly() {
            val eq = equalizer
            equalizer = null
            if (eq != null) {
                runCatching { eq.release() }
            }
        }

        private fun emitTelemetry() {
            onTelemetryUpdate(
                AudioChannelTelemetry(
                    sinkType = sinkType,
                    enabled = enabled,
                    activeCodec = if (!enabled) "BT BYPASS" else currentCodecLabel,
                    sampleRateHz = currentSampleRate,
                    channelCount = currentChannels,
                    packetsReceived = packetsReceived,
                    bytesPlayed = bytesPlayed,
                    underrunCount = runCatching { audioTrack?.underrunCount ?: 0 }.getOrDefault(0),
                    isTrackInitialized = audioTrack != null,
                ),
            )
        }

        private fun buildAacAudioSpecificConfig(sampleRate: Int, channelCount: Int): ByteArray {
            val freqIdx = when (sampleRate) {
                96_000 -> 0
                88_200 -> 1
                64_000 -> 2
                48_000 -> 3
                44_100 -> 4
                32_000 -> 5
                24_000 -> 6
                22_050 -> 7
                16_000 -> 8
                12_000 -> 9
                11_025 -> 10
                8_000 -> 11
                else -> 3
            }
            val audioObjectType = 2 // AAC-LC
            val b0 = (audioObjectType shl 3) or (freqIdx ushr 1)
            val b1 = ((freqIdx and 0x01) shl 7) or ((channelCount and 0x0F) shl 3)
            return byteArrayOf(b0.toByte(), b1.toByte())
        }

        private data class QueuedAudio(
            val data: ByteArray,
            val codecMode: AudioCodecFormat,
        )

        companion object {
            private const val CODEC_TIMEOUT_US = 5_000L
        }
    }

    companion object {
        const val DUCK_VOLUME_GAIN = 0.25f
        const val DEFAULT_MAX_QUEUE_PACKETS = 64
    }
}
