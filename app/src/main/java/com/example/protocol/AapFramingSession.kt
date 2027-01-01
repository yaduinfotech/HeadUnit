package com.example.protocol

import com.example.input.ProtoWireReader
import com.example.protocol.tls.AapTlsEngine
import com.example.protocol.tls.DeviceTlsKeystoreManager
import com.example.transport.ProjectionTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayOutputStream
import java.io.Closeable
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLEngineResult
import javax.net.ssl.SSLException

/**
 * Multiplexed Android Auto framing and TLS 1.2 session running over any [ProjectionTransport]
 * (USB AOA bulk endpoints from Step 1 or Wi-Fi TCP port 5277 from Step 2).
 *
 * Handshake sequence on Channel 0 (Control):
 * 1. Sends `VERSION_REQUEST (0x0001)` and parses `VERSION_RESPONSE (0x0002)`.
 * 2. Executes framed TLS 1.2 handshake using `SSL_HANDSHAKE (0x0003)` via [AapTlsEngine].
 * 3. Transitions to [FramingSessionState.Active] and demultiplexes incoming encrypted frames
 *    into [incomingMessages] for Video, Audio, Touch Input, and Sensor channels (Steps 3–4).
 */
class AapFramingSession(
    private val keystoreManager: DeviceTlsKeystoreManager? = null,
    private val serviceDiscoveryConfigProvider: () -> ServiceDiscoveryConfig = { ServiceDiscoveryConfig() },
    private val onLog: (isError: Boolean, tag: String, message: String) -> Unit = { _, _, _ -> },
    private val handshakeStageTimeoutMs: Long = DEFAULT_HANDSHAKE_STAGE_TIMEOUT_MS,
    private val handshakeReadTimeoutMs: Int = DEFAULT_HANDSHAKE_READ_TIMEOUT_MS,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val ensureKeystoreReady: suspend () -> Unit = { keystoreManager?.ensureKeystoreReady() },
    private val sslEngineProvider: suspend () -> SSLEngine = {
        requireNotNull(keystoreManager) { "TLS keystore manager is not configured" }.createClientSslEngine()
    },
    incomingBufferCapacity: Int = DEFAULT_INCOMING_BUFFER_CAPACITY,
) : Closeable {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeMutex = Mutex()
    private val reassembler = AapFrameCodec.FrameReassembler()

    private val _sessionState = MutableStateFlow<FramingSessionState>(FramingSessionState.Idle)
    val sessionState: StateFlow<FramingSessionState> = _sessionState.asStateFlow()

    private val _channelStats = MutableStateFlow<Map<Int, ChannelTelemetry>>(emptyMap())
    val channelStats: StateFlow<Map<Int, ChannelTelemetry>> = _channelStats.asStateFlow()

    private val _openChannels = MutableStateFlow<Set<Int>>(emptySet())
    val openChannels: StateFlow<Set<Int>> = _openChannels.asStateFlow()

    private val _incomingMessages = MutableSharedFlow<AapMessage>(extraBufferCapacity = incomingBufferCapacity)
    val incomingMessages: SharedFlow<AapMessage> = _incomingMessages.asSharedFlow()

    @Volatile
    private var transport: ProjectionTransport? = null

    @Volatile
    private var tlsEngine: AapTlsEngine? = null

    @Volatile
    private var negotiatedVersion: AapProtocolVersion? = null

    @Volatile
    private var stageDeadlineMs: Long? = null

    @Volatile
    private var attemptedVersionFallback: Boolean = false

    @Volatile
    private var versionRxBytes: Long = 0L

    private val versionRxSample = ByteArrayOutputStream(16)

    private var readerJob: Job? = null
    private var pendingReadBuffer = ByteArray(0)

    fun start(activeTransport: ProjectionTransport) {
        if (!activeTransport.isOpen) {
            _sessionState.value = FramingSessionState.Error("Underlying transport is not open.")
            return
        }

        stopSession(sendByeBye = false)
        transport = activeTransport
        reassembler.reset()
        pendingReadBuffer = ByteArray(0)
        _channelStats.value = emptyMap()
        _openChannels.value = setOf(AapChannelId.CONTROL)
        negotiatedVersion = null
        attemptedVersionFallback = false
        versionRxBytes = 0L
        versionRxSample.reset()
        _sessionState.value = FramingSessionState.NegotiatingVersion(activeTransport.transportName)

        readerJob = scope.launch {
            runSessionLoop(activeTransport)
        }
    }

    fun stopSession(sendByeBye: Boolean = true) {
        val currentTransport = transport
        val isEncrypted = _sessionState.value is FramingSessionState.Active
        if (sendByeBye && currentTransport != null && currentTransport.isOpen) {
            scope.launch {
                runCatching {
                    sendMessage(
                        channelId = AapChannelId.CONTROL,
                        messageId = AapControlMessageId.BYEBYE_REQUEST,
                        body = ByteArray(0),
                        isControl = false,
                        encrypt = isEncrypted,
                    )
                }
            }
        }

        readerJob?.cancel()
        readerJob = null
        tlsEngine?.close()
        tlsEngine = null
        transport = null
        reassembler.reset()
        pendingReadBuffer = ByteArray(0)
        stageDeadlineMs = null
        _openChannels.value = emptySet()
        if (_sessionState.value !is FramingSessionState.Idle) {
            _sessionState.value = FramingSessionState.Closed
        }
    }

    suspend fun sendPing(): Boolean {
        val isEncrypted = _sessionState.value is FramingSessionState.Active
        val timestampPayload = ByteArray(8)
        val nowMs = System.currentTimeMillis()
        for (i in 0 until 8) {
            timestampPayload[i] = ((nowMs ushr (56 - i * 8)) and 0xFF).toByte()
        }
        val sent = sendMessage(
            channelId = AapChannelId.CONTROL,
            messageId = AapControlMessageId.PING_REQUEST,
            body = timestampPayload,
            isControl = false,
            encrypt = isEncrypted,
        )
        if (sent) {
            onLog(false, "AAP", "Sent PING_REQUEST (0x000B) encrypted=$isEncrypted")
        }
        return sent
    }

    suspend fun sendVoiceSessionRequest(start: Boolean = true): Boolean {
        if (_sessionState.value !is FramingSessionState.Active) return false
        val body = AapServiceDiscoveryBuilder.buildVoiceSessionRequest(start)
        val sent = sendMessage(
            channelId = AapChannelId.CONTROL,
            messageId = AapControlMessageId.VOICE_SESSION_REQUEST,
            body = body,
            isControl = false,
            encrypt = true,
        )
        if (sent) {
            onLog(false, "AAP", "Sent VOICE_SESSION_REQUEST (${if (start) "START" else "STOP"})")
        }
        return sent
    }

    suspend fun sendMessage(
        channelId: Int,
        messageId: Int,
        body: ByteArray,
        isControl: Boolean = false,
        encrypt: Boolean = _sessionState.value is FramingSessionState.Active,
    ): Boolean {
        val activeTransport = transport ?: return false
        if (!activeTransport.isOpen) return false

        val plainPayload = AapFrameCodec.prependMessageId(messageId, body)
        val wirePayload = if (encrypt) {
            val engine = tlsEngine ?: run {
                onLog(true, "TLS", "Cannot encrypt frame: TLS engine not active")
                return false
            }
            engine.encrypt(plainPayload)
        } else {
            plainPayload
        }

        val frames = AapFrameCodec.fragmentMessage(
            channelId = channelId,
            payload = wirePayload,
            isControl = isControl,
            isEncrypted = encrypt,
        )

        return writeMutex.withLock {
            for (frame in frames) {
                val encoded = AapFrameCodec.encodeFrame(frame.header, frame.payload)
                val written = activeTransport.write(encoded)
                if (written < 0) {
                    onLog(true, "AAP", "Write failed on ${AapChannelId.displayName(channelId)}")
                    return@withLock false
                }
                recordTx(channelId, encoded.size.toLong())
            }
            true
        }
    }

    override fun close() {
        stopSession(sendByeBye = false)
        scope.cancel()
    }

    private suspend fun runSessionLoop(activeTransport: ProjectionTransport) {
        try {
            _sessionState.value = FramingSessionState.NegotiatingVersion(activeTransport.transportName)
            val versionStartMs = clockMs()
            stageDeadlineMs = versionStartMs + versionAttemptBudgetMs()
            sendVersionRequest(activeTransport, PRIMARY_AAP_MAJOR, PRIMARY_AAP_MINOR)

            while (scope.isActive && activeTransport.isOpen) {
                if (handleVersionFallbackOrTimeout(activeTransport)) {
                    continue
                }
                val rawFrame = readNextFrame(activeTransport) ?: continue
                recordRx(
                    rawFrame.header.channelId,
                    (rawFrame.header.headerSizeBytes + rawFrame.payload.size).toLong(),
                )

                val assembled = reassembler.push(rawFrame) ?: continue
                val plaintext = if (rawFrame.header.isEncrypted) {
                    val engine = tlsEngine
                        ?: throw IllegalStateException("Received encrypted frame before TLS handshake finished")
                    engine.decrypt(assembled)
                } else {
                    assembled
                }

                if (plaintext.size < 2) continue
                val (messageId, body) = AapFrameCodec.splitMessageId(plaintext)
                val message = AapMessage(
                    channelId = rawFrame.header.channelId,
                    isControl = rawFrame.header.isControlMessage,
                    isEncrypted = rawFrame.header.isEncrypted,
                    messageId = messageId,
                    payload = body,
                )

                handleIncomingMessage(activeTransport, message)
            }

            when (_sessionState.value) {
                is FramingSessionState.NegotiatingVersion -> {
                    throw IllegalStateException("Server closed connection during version check")
                }

                is FramingSessionState.TlsHandshake -> {
                    throw IllegalStateException("Server closed connection during TLS handshake")
                }

                is FramingSessionState.Error -> Unit
                else -> _sessionState.value = FramingSessionState.Closed
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val msg = formatSessionError(e)
            stageDeadlineMs = null
            tlsEngine?.close()
            tlsEngine = null
            reassembler.reset()
            pendingReadBuffer = ByteArray(0)
            _openChannels.value = emptySet()
            _sessionState.value = FramingSessionState.Error(msg)
            onLog(true, "AAP", "Framing session error: $msg")
        }
    }

    private suspend fun handleIncomingMessage(
        activeTransport: ProjectionTransport,
        message: AapMessage,
    ) {
        if (message.channelId == AapChannelId.CONTROL) {
            when (message.messageId) {
                AapControlMessageId.VERSION_RESPONSE -> {
                    val version = AapFrameCodec.decodeVersionResponse(message.payload)
                    negotiatedVersion = version
                    onLog(false, "AAP", "VERSION_RESPONSE: v$version")
                    if (version.status != 0) {
                        if (!attemptedVersionFallback) {
                            attemptedVersionFallback = true
                            stageDeadlineMs = clockMs() + versionAttemptBudgetMs()
                            onLog(
                                false,
                                "AAP",
                                "Peer rejected v$version; retrying with v$FALLBACK_AAP_MAJOR.$FALLBACK_AAP_MINOR",
                            )
                            sendVersionRequest(activeTransport, FALLBACK_AAP_MAJOR, FALLBACK_AAP_MINOR)
                            return
                        }
                        throw IllegalStateException("Peer rejected protocol version: status=${version.status}")
                    }
                    beginTlsHandshake(activeTransport, version)
                    return
                }

                AapControlMessageId.SSL_HANDSHAKE -> {
                    val engine = tlsEngine
                        ?: throw IllegalStateException("Unexpected TLS handshake frame before version negotiation")
                    engine.consumeHandshakeData(message.payload)
                    flushTlsHandshakeOutbound(engine)
                    if (engine.handshakeStatus == SSLEngineResult.HandshakeStatus.FINISHED ||
                        engine.handshakeStatus == SSLEngineResult.HandshakeStatus.NOT_HANDSHAKING
                    ) {
                        stageDeadlineMs = null
                        val ver = negotiatedVersion ?: AapProtocolVersion(1, 6)
                        sendMessage(
                            channelId = AapChannelId.CONTROL,
                            messageId = AapControlMessageId.AUTH_COMPLETE,
                            body = AapServiceDiscoveryBuilder.buildAuthComplete(status = 0),
                            isControl = false,
                            encrypt = false,
                        )
                        _sessionState.value = FramingSessionState.Active(
                            transportName = activeTransport.transportName,
                            protocolVersion = ver,
                            cipherSuite = engine.activeCipherSuite,
                            tlsProtocol = engine.activeProtocol,
                        )
                        onLog(
                            false,
                            "TLS",
                            "TLS tunnel active + AUTH_COMPLETE sent: ${engine.activeProtocol} / ${engine.activeCipherSuite}",
                        )
                    }
                    return
                }

                AapControlMessageId.SERVICE_DISCOVERY_REQUEST -> {
                    val config = serviceDiscoveryConfigProvider()
                    val responseBody = AapServiceDiscoveryBuilder.buildServiceDiscoveryResponse(config)
                    val sent = sendMessage(
                        channelId = AapChannelId.CONTROL,
                        messageId = AapControlMessageId.SERVICE_DISCOVERY_RESPONSE,
                        body = responseBody,
                        isControl = false,
                        encrypt = true,
                    )
                    onLog(
                        !sent,
                        "SDP",
                        "SERVICE_DISCOVERY_RESPONSE (${responseBody.size} B): ${config.videoResolution.shortLabel}@${config.videoFps}fps ${config.videoDpi}dpi, channels=${config.enabledChannelIds().sorted()}",
                    )
                    return
                }

                AapControlMessageId.CHANNEL_OPEN_REQUEST -> {
                    val fields = ProtoWireReader.parse(message.payload)
                    val requestedChannel = fields[2]?.firstOrNull()?.asInt() ?: -1
                    val enabledChannels = serviceDiscoveryConfigProvider().enabledChannelIds()
                    val accepted = requestedChannel in enabledChannels
                    sendMessage(
                        channelId = requestedChannel.coerceAtLeast(0),
                        messageId = AapControlMessageId.CHANNEL_OPEN_RESPONSE,
                        body = AapServiceDiscoveryBuilder.buildChannelOpenResponse(if (accepted) 0 else -1),
                        isControl = true,
                        encrypt = true,
                    )
                    if (accepted) {
                        _openChannels.update { it + requestedChannel }
                    }
                    onLog(
                        false,
                        "AAP",
                        "CH_OPEN_REQ ch=$requestedChannel (${AapChannelId.displayName(requestedChannel)}) -> ${if (accepted) "OK" else "DISABLED"}",
                    )
                    return
                }

                AapControlMessageId.AUDIO_FOCUS_REQUEST -> {
                    val fields = ProtoWireReader.parse(message.payload)
                    val reqType = fields[1]?.firstOrNull()?.asInt() ?: 1
                    // Map AudioFocusRequestType -> AudioFocusStateType
                    val grantState = when (reqType) {
                        1 -> 1 // GAIN -> GAIN
                        2 -> 2 // GAIN_TRANSIENT -> GAIN_TRANSIENT
                        3 -> 4 // GAIN_TRANSIENT_MAY_DUCK -> GAIN_TRANSIENT_GUIDANCE_ONLY
                        4 -> 3 // RELEASE -> LOSS
                        else -> 1
                    }
                    sendMessage(
                        channelId = AapChannelId.CONTROL,
                        messageId = AapControlMessageId.AUDIO_FOCUS_NOTIFICATION,
                        body = AapServiceDiscoveryBuilder.buildAudioFocusNotification(grantState),
                        isControl = false,
                        encrypt = true,
                    )
                    onLog(false, "AUDIO", "AUDIO_FOCUS_REQ type=$reqType -> granted state=$grantState")
                }

                AapControlMessageId.NAV_FOCUS_REQUEST -> {
                    val fields = ProtoWireReader.parse(message.payload)
                    val reqType = fields[1]?.firstOrNull()?.asInt() ?: 2
                    sendMessage(
                        channelId = AapChannelId.CONTROL,
                        messageId = AapControlMessageId.NAV_FOCUS_NOTIFICATION,
                        body = AapServiceDiscoveryBuilder.buildNavFocusNotification(reqType),
                        isControl = false,
                        encrypt = true,
                    )
                    onLog(false, "NAV", "NAV_FOCUS_REQ type=$reqType -> granted")
                }

                AapControlMessageId.PING_REQUEST -> {
                    sendMessage(
                        channelId = AapChannelId.CONTROL,
                        messageId = AapControlMessageId.PING_RESPONSE,
                        body = message.payload,
                        isControl = false,
                        encrypt = message.isEncrypted,
                    )
                    onLog(false, "AAP", "Replied PING_RESPONSE (0x000C)")
                }

                AapControlMessageId.PING_RESPONSE -> {
                    onLog(false, "AAP", "Received PING_RESPONSE (0x000C) (${message.payload.size} B)")
                }

                AapControlMessageId.BYEBYE_REQUEST -> {
                    onLog(false, "AAP", "Received BYEBYE_REQUEST from peer")
                    sendMessage(
                        channelId = AapChannelId.CONTROL,
                        messageId = AapControlMessageId.BYEBYE_RESPONSE,
                        body = ByteArray(0),
                        isControl = false,
                        encrypt = message.isEncrypted,
                    )
                    _sessionState.value = FramingSessionState.Closed
                }

                else -> {
                    onLog(
                        false,
                        "AAP",
                        "CTRL ${AapControlMessageId.displayName(message.messageId)} (${message.payload.size} B)",
                    )
                }
            }
        } else if (message.isControl && message.messageId == AapControlMessageId.CHANNEL_OPEN_REQUEST) {
            val enabledChannels = serviceDiscoveryConfigProvider().enabledChannelIds()
            val accepted = message.channelId in enabledChannels
            sendMessage(
                channelId = message.channelId,
                messageId = AapControlMessageId.CHANNEL_OPEN_RESPONSE,
                body = AapServiceDiscoveryBuilder.buildChannelOpenResponse(if (accepted) 0 else -1),
                isControl = true,
                encrypt = true,
            )
            if (accepted) {
                _openChannels.update { it + message.channelId }
            }
            onLog(
                false,
                "AAP",
                "CH_OPEN_REQ ch=${message.channelId} (${AapChannelId.displayName(message.channelId)}) -> ${if (accepted) "OK" else "DISABLED"}",
            )
            return
        }
        _incomingMessages.emit(message)
    }

    private suspend fun beginTlsHandshake(
        activeTransport: ProjectionTransport,
        version: AapProtocolVersion,
    ) {
        _sessionState.value = FramingSessionState.TlsHandshake(activeTransport.transportName, version)
        // Pause deadline while ensuring the RSA-2048 keystore exists so first-run keygen
        // never consumes the 8-second TLS handshake timeout.
        stageDeadlineMs = null
        ensureKeystoreReady()
        val sslEngine = sslEngineProvider()
        val engine = AapTlsEngine(sslEngine)
        tlsEngine = engine
        stageDeadlineMs = clockMs() + handshakeStageTimeoutMs
        engine.beginHandshake()
        onLog(false, "TLS", "Initiating framed TLS 1.2 handshake (ClientHello)")
        flushTlsHandshakeOutbound(engine)
    }

    private suspend fun flushTlsHandshakeOutbound(engine: AapTlsEngine) {
        val outbound = engine.produceHandshakeData() ?: return
        val sent = sendMessage(
            channelId = AapChannelId.CONTROL,
            messageId = AapControlMessageId.SSL_HANDSHAKE,
            body = outbound,
            isControl = false,
            encrypt = false,
        )
        if (!sent) {
            throw IllegalStateException("Failed sending SSL_HANDSHAKE frame (${outbound.size} B)")
        }
        onLog(false, "TLS", "Sent SSL_HANDSHAKE fragment (${outbound.size} B)")
    }

    private suspend fun readNextFrame(activeTransport: ProjectionTransport): AapRawFrame? {
        val baseHeaderBytes = readExactly(activeTransport, AapFrameHeader.BASE_HEADER_SIZE_BYTES)
            ?: return null
        val baseHeader = AapFrameCodec.decodeBaseHeader(baseHeaderBytes)
        if (_sessionState.value is FramingSessionState.NegotiatingVersion &&
            (baseHeader.channelId != AapChannelId.CONTROL || baseHeader.payloadLength > MAX_VERSION_FRAME_BYTES)
        ) {
            val preview = baseHeaderBytes.toHexPreview()
            throw IllegalStateException(
                "Unexpected response on version check (header=$preview, len=${baseHeader.payloadLength})",
            )
        }
        val totalLen = if (baseHeader.isFragmentedFirst) {
            val totalBytes = readExactly(activeTransport, 4) ?: return null
            AapFrameCodec.decodeTotalLength(totalBytes)
        } else {
            null
        }
        val payload = if (baseHeader.payloadLength > 0) {
            readExactly(activeTransport, baseHeader.payloadLength) ?: return null
        } else {
            ByteArray(0)
        }
        return AapRawFrame(
            header = baseHeader.copy(totalMessageLength = totalLen),
            payload = payload,
        )
    }

    private suspend fun readExactly(
        activeTransport: ProjectionTransport,
        length: Int,
    ): ByteArray? {
        val out = ByteArrayOutputStream(length)
        if (pendingReadBuffer.isNotEmpty()) {
            val take = minOf(length, pendingReadBuffer.size)
            out.write(pendingReadBuffer, 0, take)
            pendingReadBuffer = if (take < pendingReadBuffer.size) {
                pendingReadBuffer.copyOfRange(take, pendingReadBuffer.size)
            } else {
                ByteArray(0)
            }
        }

        val scratch = ByteArray(maxOf(4_096, length))
        while (out.size() < length) {
            val readTimeoutMs = currentReadTimeoutMs()
            val read = activeTransport.read(scratch, readTimeoutMs)
            if (read < 0) {
                throw IllegalStateException("Transport closed while reading frame bytes")
            }
            if (read == 0) {
                if (handleVersionFallbackOrTimeout(activeTransport)) {
                    if (out.size() == 0) return null
                    continue
                }
                if (out.size() == 0) return null // Idle timeout between frames
                continue
            }
            val needed = length - out.size()
            val copyCount = minOf(read, needed)
            if (_sessionState.value is FramingSessionState.NegotiatingVersion) {
                versionRxBytes += read
                val sampleSpace = MAX_VERSION_HEX_SAMPLE_BYTES - versionRxSample.size()
                if (sampleSpace > 0) {
                    versionRxSample.write(scratch, 0, minOf(read, sampleSpace))
                }
            }
            out.write(scratch, 0, copyCount)
            if (read > copyCount) {
                pendingReadBuffer = scratch.copyOfRange(copyCount, read)
            }
        }
        return out.toByteArray()
    }

    private suspend fun sendVersionRequest(
        activeTransport: ProjectionTransport,
        major: Int,
        minor: Int,
    ) {
        onLog(false, "AAP", "Sending VERSION_REQUEST (0x0001) v$major.$minor over ${activeTransport.transportName}")
        val versionReq = AapFrameCodec.encodeVersionRequest(major = major, minor = minor)
        val reqFrames = AapFrameCodec.fragmentMessage(
            channelId = AapChannelId.CONTROL,
            payload = versionReq,
            isControl = false,
            isEncrypted = false,
        )
        writeMutex.withLock {
            for (frame in reqFrames) {
                val wire = AapFrameCodec.encodeFrame(frame.header, frame.payload)
                onLog(false, "AAP", "TX VERSION_REQUEST v$major.$minor (${wire.size} B): ${wire.toHexPreview()}")
                if (activeTransport.write(wire) < 0) {
                    throw IllegalStateException("Failed writing VERSION_REQUEST to ${activeTransport.transportName}")
                }
                recordTx(AapChannelId.CONTROL, wire.size.toLong())
            }
        }
    }

    private fun versionAttemptBudgetMs(): Long = (handshakeStageTimeoutMs / 2L).coerceAtLeast(1_000L)

    /**
     * When negotiating version, retries once with AAP 1.1 after the first half of the timeout
     * budget elapses; otherwise throws the stage-specific timeout exception.
     */
    private suspend fun handleVersionFallbackOrTimeout(activeTransport: ProjectionTransport): Boolean {
        val deadline = stageDeadlineMs ?: return false
        if (clockMs() < deadline) return false
        if (_sessionState.value is FramingSessionState.NegotiatingVersion && !attemptedVersionFallback) {
            attemptedVersionFallback = true
            stageDeadlineMs = clockMs() + versionAttemptBudgetMs()
            onLog(false, "AAP", "No reply to v$PRIMARY_AAP_MAJOR.$PRIMARY_AAP_MINOR; retrying with v$FALLBACK_AAP_MAJOR.$FALLBACK_AAP_MINOR")
            sendVersionRequest(activeTransport, FALLBACK_AAP_MAJOR, FALLBACK_AAP_MINOR)
            return true
        }
        throwHandshakeTimeoutException()
    }

    private fun currentReadTimeoutMs(): Int {
        val deadline = stageDeadlineMs ?: return ProjectionTransport.DEFAULT_TRANSFER_TIMEOUT_MS
        val remainingMs = deadline - clockMs()
        if (remainingMs <= 0L) {
            // Return minimal read so loop checks fallback or timeout cleanly on the next tick.
            return 1
        }
        return remainingMs.coerceIn(1L, handshakeReadTimeoutMs.toLong()).toInt()
    }

    private fun throwHandshakeTimeoutException(): Nothing {
        val timeoutSeconds = ((handshakeStageTimeoutMs + 500L) / 1_000L).coerceAtLeast(1L)
        val msg = when (_sessionState.value) {
            is FramingSessionState.NegotiatingVersion -> {
                val rx = versionRxBytes
                if (rx == 0L) {
                    "Server did not reply to version request (0 B rx, timed out after ${timeoutSeconds}s)"
                } else {
                    val sample = versionRxSample.toByteArray().toHexPreview()
                    "Incomplete version reply ($rx B rx: $sample, timed out after ${timeoutSeconds}s)"
                }
            }
            is FramingSessionState.TlsHandshake ->
                "TLS handshake timed out after ${timeoutSeconds}s"
            else ->
                "Handshake timed out after ${timeoutSeconds}s"
        }
        throw IllegalStateException(msg)
    }

    private fun ByteArray.toHexPreview(): String = joinToString(" ") { "%02X".format(it) }

    private fun formatSessionError(error: Exception): String {
        val raw = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
        return if (error is SSLException) {
            "TLS handshake rejected: $raw"
        } else {
            raw
        }
    }

    private fun recordTx(channelId: Int, bytes: Long) {
        _channelStats.update { current ->
            val prev = current[channelId] ?: ChannelTelemetry(channelId)
            current + (channelId to prev.copy(txFrames = prev.txFrames + 1, txBytes = prev.txBytes + bytes))
        }
    }

    private fun recordRx(channelId: Int, bytes: Long) {
        _channelStats.update { current ->
            val prev = current[channelId] ?: ChannelTelemetry(channelId)
            current + (channelId to prev.copy(rxFrames = prev.rxFrames + 1, rxBytes = prev.rxBytes + bytes))
        }
    }

    companion object {
        const val DEFAULT_HANDSHAKE_STAGE_TIMEOUT_MS = 8_000L
        const val DEFAULT_HANDSHAKE_READ_TIMEOUT_MS = 1_000
        const val DEFAULT_INCOMING_BUFFER_CAPACITY = 64
        const val PRIMARY_AAP_MAJOR = 1
        const val PRIMARY_AAP_MINOR = 6
        const val FALLBACK_AAP_MAJOR = 1
        const val FALLBACK_AAP_MINOR = 1
        private const val MAX_VERSION_FRAME_BYTES = 256
        private const val MAX_VERSION_HEX_SAMPLE_BYTES = 16
    }
}
