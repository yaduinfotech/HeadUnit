package com.example.protocol

import com.example.protocol.tls.AapTlsEngine
import com.example.protocol.tls.DeviceTlsKeystoreManager
import com.example.transport.ProjectionTransport
import com.example.ui.handshakeStageLabel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Calendar
import java.util.Date
import java.util.TimeZone
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

class HandshakeTimeoutAndTlsTest {

    @Test
    fun versionNegotiation_timesOutAfterEightSeconds() = runBlocking {
        val fakeClock = AtomicLong(1_000L)
        val observedReadTimeouts = mutableListOf<Int>()
        val transport = FakeProjectionTransport(
            onRead = { timeoutMs ->
                observedReadTimeouts.add(timeoutMs)
                fakeClock.addAndGet(1_000L)
                0 // Simulate idle read timeout
            },
        )

        val session = AapFramingSession(
            handshakeStageTimeoutMs = 8_000L,
            handshakeReadTimeoutMs = 1_000,
            clockMs = { fakeClock.get() },
            ensureKeystoreReady = {},
            sslEngineProvider = { buildClientEngine() },
        )
        try {
            session.start(transport)
            val finalState = withTimeout(5_000L) {
                session.sessionState.first { it is FramingSessionState.Error }
            } as FramingSessionState.Error
            assertEquals(
                "Server did not reply to version request (0 B rx, timed out after 8s)",
                finalState.message,
            )
            assertTrue(observedReadTimeouts.isNotEmpty())
            assertTrue(observedReadTimeouts.all { it in 1..1_000 })
        } finally {
            session.close()
        }
    }

    @Test
    fun tlsHandshake_timesOutAfterEightSeconds_withoutCountingKeystorePrep() = runBlocking {
        val fakeClock = AtomicLong(5_000L)
        val transport = FakeProjectionTransport(
            onRead = { _ ->
                fakeClock.addAndGet(1_000L)
                0
            },
        )

        // Enqueue a valid VERSION_RESPONSE (1.6, status=0)
        val versionRespPayload = AapFrameCodec.prependMessageId(
            AapControlMessageId.VERSION_RESPONSE,
            byteArrayOf(0x00, 0x01, 0x00, 0x06, 0x00, 0x00),
        )
        val versionRespFrame = AapFrameCodec.fragmentMessage(
            channelId = AapChannelId.CONTROL,
            payload = versionRespPayload,
            isControl = false,
            isEncrypted = false,
        ).single()
        transport.enqueueInbound(AapFrameCodec.encodeFrame(versionRespFrame.header, versionRespFrame.payload))

        val session = AapFramingSession(
            handshakeStageTimeoutMs = 8_000L,
            handshakeReadTimeoutMs = 1_000,
            clockMs = { fakeClock.get() },
            ensureKeystoreReady = {
                // Simulate a very slow 12-second first-run RSA keygen; must NOT trip TLS timeout
                fakeClock.addAndGet(12_000L)
            },
            sslEngineProvider = { buildClientEngine() },
        )
        try {
            session.start(transport)
            val finalState = withTimeout(5_000L) {
                session.sessionState.first { it is FramingSessionState.Error }
            } as FramingSessionState.Error
            assertEquals("TLS handshake timed out after 8s", finalState.message)
        } finally {
            session.close()
        }
    }

    @Test
    fun serverCloseDuringVersionCheck_emitsErrorInsteadOfClosed() = runBlocking {
        val readCalls = AtomicInteger(0)
        val transport = FakeProjectionTransport(
            onRead = {
                readCalls.incrementAndGet()
                -1 // Immediate EOF from peer
            },
        )
        val session = AapFramingSession(
            ensureKeystoreReady = {},
            sslEngineProvider = { buildClientEngine() },
        )
        try {
            session.start(transport)
            val finalState = withTimeout(5_000L) {
                session.sessionState.first { it is FramingSessionState.Error }
            } as FramingSessionState.Error
            assertTrue(finalState.message.contains("Transport closed", ignoreCase = true))
        } finally {
            session.close()
        }
    }

    @Test
    fun serverCloseBeforeNextRead_emitsStageSpecificError() = runBlocking {
        val transport = FakeProjectionTransport(
            onRead = { 0 },
        )
        val clock = AtomicLong(0L)
        val transportRef = transport
        transportRef.onReadOverride = {
            transportRef.openFlag.set(false)
            0
        }
        val session = AapFramingSession(
            handshakeStageTimeoutMs = 8_000L,
            clockMs = { clock.get() },
            ensureKeystoreReady = {},
            sslEngineProvider = { buildClientEngine() },
        )
        try {
            session.start(transport)
            val finalState = withTimeout(5_000L) {
                session.sessionState.first { it is FramingSessionState.Error }
            } as FramingSessionState.Error
            assertEquals("Server closed connection during version check", finalState.message)
        } finally {
            session.close()
        }
    }

    @Test
    fun unexpectedHeaderDuringVersionCheck_failsImmediately() = runBlocking {
        val transport = FakeProjectionTransport(
            onRead = { 0 },
        )
        // Simulate non-AAP banner (e.g. "HTTP" = 0x48 0x54 0x54 0x50)
        transport.enqueueInbound(byteArrayOf(0x48, 0x54, 0x54, 0x50))

        val session = AapFramingSession(
            handshakeStageTimeoutMs = 8_000L,
            ensureKeystoreReady = {},
            sslEngineProvider = { buildClientEngine() },
        )
        try {
            session.start(transport)
            val finalState = withTimeout(5_000L) {
                session.sessionState.first { it is FramingSessionState.Error }
            } as FramingSessionState.Error
            assertTrue(finalState.message.startsWith("Unexpected response on version check"))
            assertTrue(finalState.message.contains("48 54 54 50"))
        } finally {
            session.close()
        }
    }

    @Test(expected = javax.net.ssl.SSLException::class)
    fun tlsEngine_alertRecordThrowsSslExceptionDuringHandshakeConsume() {
        val clientRaw = buildClientEngine()
        val clientEngine = AapTlsEngine(clientRaw)
        clientEngine.beginHandshake()
        val clientHello = clientEngine.produceHandshakeData()!!
        assertTrue(clientHello.isNotEmpty())

        // Standard TLS 1.2 warning close_notify alert record:
        // ContentType=Alert(0x15), Version=TLS 1.2(0x03,0x03), Length=2, Level=warning(0x01), Desc=close_notify(0x00)
        val closeNotifyAlert = byteArrayOf(0x15, 0x03, 0x03, 0x00, 0x02, 0x01, 0x00)
        clientEngine.consumeHandshakeData(closeNotifyAlert)
    }

    @Test
    fun deviceCert_backdatedNotBeforeToleratesClockSkew() {
        assertEquals(24, DeviceTlsKeystoreManager.NOT_BEFORE_CLOCK_SKEW_HOURS)
        val now = Date()
        val notBefore = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            time = now
            add(Calendar.HOUR_OF_DAY, -DeviceTlsKeystoreManager.NOT_BEFORE_CLOCK_SKEW_HOURS)
        }.time
        val notAfter = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            time = now
            add(Calendar.YEAR, 1)
        }.time
        val cert = buildSelfSignedCert(notBefore, notAfter)

        val phoneClockBehindByTwelveHours = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            time = now
            add(Calendar.HOUR_OF_DAY, -12)
        }.time
        cert.checkValidity(phoneClockBehindByTwelveHours)
    }

    @Test
    fun versionNegotiation_fallsBackFrom16To11OnTimeout() = runBlocking {
        val fakeClock = AtomicLong(1_000L)
        val versionRequests = mutableListOf<ByteArray>()
        lateinit var transport: FakeProjectionTransport
        var repliedWith11 = false

        transport = FakeProjectionTransport(
            onRead = { _ ->
                fakeClock.addAndGet(1_000L)
                0
            },
            onWrite = { bytes ->
                if (bytes.size >= 10) {
                    versionRequests.add(bytes)
                    // Second VERSION_REQUEST is the 1.1 fallback; answer it with v1.1 status=0
                    if (versionRequests.size == 2 && !repliedWith11) {
                        repliedWith11 = true
                        val respPayload = AapFrameCodec.prependMessageId(
                            AapControlMessageId.VERSION_RESPONSE,
                            byteArrayOf(0x00, 0x01, 0x00, 0x01, 0x00, 0x00),
                        )
                        val respFrame = AapFrameCodec.fragmentMessage(
                            channelId = AapChannelId.CONTROL,
                            payload = respPayload,
                            isControl = false,
                            isEncrypted = false,
                        ).single()
                        transport.enqueueInbound(AapFrameCodec.encodeFrame(respFrame.header, respFrame.payload))
                    }
                }
            },
        )

        val session = AapFramingSession(
            handshakeStageTimeoutMs = 8_000L,
            handshakeReadTimeoutMs = 1_000,
            clockMs = { fakeClock.get() },
            ensureKeystoreReady = {},
            sslEngineProvider = { buildClientEngine() },
        )
        try {
            session.start(transport)
            val tlsState = withTimeout(5_000L) {
                session.sessionState.first { it is FramingSessionState.TlsHandshake }
            } as FramingSessionState.TlsHandshake
            assertEquals(AapProtocolVersion(1, 1), tlsState.protocolVersion)
            assertEquals(2, versionRequests.size)
            val expectedV16 = AapFrameCodec.encodeVersionRequest(1, 6)
            val expectedV11 = AapFrameCodec.encodeVersionRequest(1, 1)
            assertTrue(versionRequests[0].takeLast(expectedV16.size).toByteArray().contentEquals(expectedV16))
            assertTrue(versionRequests[1].takeLast(expectedV11.size).toByteArray().contentEquals(expectedV11))
        } finally {
            session.close()
        }
    }

    @Test
    fun versionNegotiation_fallsBackFrom16To11OnNonZeroStatus() = runBlocking {
        val versionRequests = mutableListOf<ByteArray>()
        lateinit var transport: FakeProjectionTransport
        transport = FakeProjectionTransport(
            onRead = { 0 },
            onWrite = { bytes ->
                if (bytes.size >= 10) {
                    versionRequests.add(bytes)
                    if (versionRequests.size == 1) {
                        // Reject 1.6 with non-zero status=1
                        val rejectPayload = AapFrameCodec.prependMessageId(
                            AapControlMessageId.VERSION_RESPONSE,
                            byteArrayOf(0x00, 0x01, 0x00, 0x06, 0x00, 0x01),
                        )
                        val rejectFrame = AapFrameCodec.fragmentMessage(
                            channelId = AapChannelId.CONTROL,
                            payload = rejectPayload,
                            isControl = false,
                            isEncrypted = false,
                        ).single()
                        transport.enqueueInbound(AapFrameCodec.encodeFrame(rejectFrame.header, rejectFrame.payload))
                    } else if (versionRequests.size == 2) {
                        // Accept 1.1 with status=0
                        val okPayload = AapFrameCodec.prependMessageId(
                            AapControlMessageId.VERSION_RESPONSE,
                            byteArrayOf(0x00, 0x01, 0x00, 0x01, 0x00, 0x00),
                        )
                        val okFrame = AapFrameCodec.fragmentMessage(
                            channelId = AapChannelId.CONTROL,
                            payload = okPayload,
                            isControl = false,
                            isEncrypted = false,
                        ).single()
                        transport.enqueueInbound(AapFrameCodec.encodeFrame(okFrame.header, okFrame.payload))
                    }
                }
            },
        )

        val session = AapFramingSession(
            handshakeStageTimeoutMs = 8_000L,
            handshakeReadTimeoutMs = 1_000,
            ensureKeystoreReady = {},
            sslEngineProvider = { buildClientEngine() },
        )
        try {
            session.start(transport)
            val tlsState = withTimeout(5_000L) {
                session.sessionState.first { it is FramingSessionState.TlsHandshake }
            } as FramingSessionState.TlsHandshake
            assertEquals(AapProtocolVersion(1, 1), tlsState.protocolVersion)
            assertEquals(2, versionRequests.size)
            val expectedV16 = AapFrameCodec.encodeVersionRequest(1, 6)
            val expectedV11 = AapFrameCodec.encodeVersionRequest(1, 1)
            assertTrue(versionRequests[0].takeLast(expectedV16.size).toByteArray().contentEquals(expectedV16))
            assertTrue(versionRequests[1].takeLast(expectedV11.size).toByteArray().contentEquals(expectedV11))
        } finally {
            session.close()
        }
    }

    @Test
    fun handshakeStageLabel_mapsAllStatesConcisely() {
        assertEquals("Starting session...", handshakeStageLabel(FramingSessionState.Idle))
        assertEquals(
            "Waiting for server version...",
            handshakeStageLabel(FramingSessionState.NegotiatingVersion("WIFI-TCP")),
        )
        assertEquals(
            "Securing connection (TLS)...",
            handshakeStageLabel(FramingSessionState.TlsHandshake("WIFI-TCP", AapProtocolVersion(1, 6))),
        )
        assertEquals("Session closed by server", handshakeStageLabel(FramingSessionState.Closed))
        assertEquals(
            "TLS handshake timed out after 8s",
            handshakeStageLabel(FramingSessionState.Error("TLS handshake timed out after 8s")),
        )
    }

    private fun buildClientEngine(): SSLEngine {
        val now = Date()
        val notBefore = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            time = now
            add(Calendar.HOUR_OF_DAY, -24)
        }.time
        val notAfter = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            time = now
            add(Calendar.YEAR, 1)
        }.time
        val rng = SecureRandom()
        val kp = KeyPairGenerator.getInstance("RSA").apply { initialize(2048, rng) }.generateKeyPair()
        val der = DeviceTlsKeystoreManager.buildSelfSignedX509Der(
            commonName = "TestClient",
            organization = "OpenHeadunit",
            serial = BigInteger(64, rng).add(BigInteger.ONE),
            notBefore = notBefore,
            notAfter = notAfter,
            publicKeyEncoded = kp.public.encoded,
            signer = { tbs ->
                Signature.getInstance("SHA256withRSA").run {
                    initSign(kp.private, rng)
                    update(tbs)
                    sign()
                }
            },
        )
        val cert = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(der)) as X509Certificate
        val pass = "test".toCharArray()
        val ks = KeyStore.getInstance("PKCS12").apply {
            load(null, pass)
            setKeyEntry("k", kp.private, pass, arrayOf(cert))
        }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(ks, pass)
        }
        val trustAll = arrayOf<TrustManager>(
            object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            },
        )
        val ctx = SSLContext.getInstance("TLSv1.2").apply {
            init(kmf.keyManagers, trustAll, rng)
        }
        return ctx.createSSLEngine().apply {
            useClientMode = true
            enabledProtocols = arrayOf("TLSv1.2")
        }
    }

    private fun buildSelfSignedCert(notBefore: Date, notAfter: Date): X509Certificate {
        val rng = SecureRandom()
        val kp = KeyPairGenerator.getInstance("RSA").apply { initialize(2048, rng) }.generateKeyPair()
        val der = DeviceTlsKeystoreManager.buildSelfSignedX509Der(
            commonName = "SkewTest",
            organization = "OpenHeadunit",
            serial = BigInteger(64, rng).add(BigInteger.ONE),
            notBefore = notBefore,
            notAfter = notAfter,
            publicKeyEncoded = kp.public.encoded,
            signer = { tbs ->
                Signature.getInstance("SHA256withRSA").run {
                    initSign(kp.private, rng)
                    update(tbs)
                    sign()
                }
            },
        )
        return CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(der)) as X509Certificate
    }

    private class FakeProjectionTransport(
        private val onRead: (timeoutMs: Int) -> Int,
        private val onWrite: ((ByteArray) -> Unit)? = null,
    ) : ProjectionTransport {
        val openFlag = AtomicBoolean(true)
        var onReadOverride: ((Int) -> Int)? = null
        private val inboundQueue = ConcurrentLinkedQueue<Byte>()

        override val transportName: String = "WIFI-TCP"
        override val isOpen: Boolean get() = openFlag.get()

        fun enqueueInbound(bytes: ByteArray) {
            for (b in bytes) inboundQueue.add(b)
        }

        override suspend fun read(buffer: ByteArray, timeoutMs: Int): Int {
            if (inboundQueue.isNotEmpty()) {
                var count = 0
                while (count < buffer.size) {
                    val next = inboundQueue.poll() ?: break
                    buffer[count++] = next
                }
                return count
            }
            return onReadOverride?.invoke(timeoutMs) ?: onRead(timeoutMs)
        }

        override suspend fun write(data: ByteArray, offset: Int, length: Int, timeoutMs: Int): Int {
            if (!openFlag.get()) return -1
            onWrite?.invoke(data.copyOfRange(offset, offset + length))
            return length
        }

        override fun close() {
            openFlag.set(false)
        }
    }
}
