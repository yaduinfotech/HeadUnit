package com.example.protocol

import com.example.protocol.tls.AapTlsEngine
import com.example.protocol.tls.DeviceTlsKeystoreManager
import com.example.wifi.TcpHeadunitClient
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngineResult
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

class AapFramingAndTlsTest {

    @Test
    fun encodeAndDecode_singleBulkEncryptedFrame() {
        val body = AapFrameCodec.prependMessageId(AapControlMessageId.PING_REQUEST, byteArrayOf(1, 2, 3, 4))
        val frames = AapFrameCodec.fragmentMessage(
            channelId = AapChannelId.CONTROL,
            payload = body,
            isControl = true,
            isEncrypted = true,
        )
        assertEquals(1, frames.size)
        val wire = AapFrameCodec.encodeFrame(frames[0].header, frames[0].payload)
        val parsedHeader = AapFrameCodec.decodeBaseHeader(wire)

        assertEquals(AapChannelId.CONTROL, parsedHeader.channelId)
        assertTrue(parsedHeader.isFirst)
        assertTrue(parsedHeader.isLast)
        assertTrue(parsedHeader.isControlMessage)
        assertTrue(parsedHeader.isEncrypted)
        assertEquals(body.size, parsedHeader.payloadLength)
        assertArrayEquals(body, wire.copyOfRange(4, wire.size))
    }

    @Test
    fun fragmentAndReassemble_multiFrameAcrossChannels() {
        val videoPayload = ByteArray(1024) { (it % 251).toByte() }
        val controlPayload = AapFrameCodec.prependMessageId(AapControlMessageId.PING_RESPONSE, byteArrayOf(9, 8))

        val videoFrames = AapFrameCodec.fragmentMessage(
            channelId = AapChannelId.VIDEO,
            payload = videoPayload,
            isControl = false,
            isEncrypted = true,
            maxFramePayload = 300,
        )
        assertEquals(4, videoFrames.size)
        assertTrue(videoFrames[0].header.isFragmentedFirst)
        assertEquals(videoPayload.size, videoFrames[0].header.totalMessageLength)

        val wireFirst = AapFrameCodec.encodeFrame(videoFrames[0].header, videoFrames[0].payload)
        val parsedFirst = AapFrameCodec.decodeBaseHeader(wireFirst)
        assertTrue(parsedFirst.isFragmentedFirst)
        assertEquals(videoPayload.size, AapFrameCodec.decodeTotalLength(wireFirst, 4))

        val controlFrame = AapFrameCodec.fragmentMessage(
            channelId = AapChannelId.CONTROL,
            payload = controlPayload,
            isControl = true,
            isEncrypted = true,
        ).single()

        val reassembler = AapFrameCodec.FrameReassembler()
        assertNull(reassembler.push(videoFrames[0]))
        assertNull(reassembler.push(videoFrames[1]))
        // Interleave control frame mid-stream
        val completedControl = reassembler.push(controlFrame)
        assertArrayEquals(controlPayload, completedControl)
        assertNull(reassembler.push(videoFrames[2]))
        val completedVideo = reassembler.push(videoFrames[3])
        assertArrayEquals(videoPayload, completedVideo)
    }

    @Test
    fun versionRequestAndResponse_roundTrip() {
        val req = AapFrameCodec.encodeVersionRequest(major = 1, minor = 7)
        val (msgId, body) = AapFrameCodec.splitMessageId(req)
        assertEquals(AapControlMessageId.VERSION_REQUEST, msgId)
        assertEquals(4, body.size)

        val respBody = byteArrayOf(0x00, 0x01, 0x00, 0x06, 0x00, 0x00)
        val parsed = AapFrameCodec.decodeVersionResponse(respBody)
        assertEquals(1, parsed.major)
        assertEquals(6, parsed.minor)
        assertEquals(0, parsed.status)
    }

    @Test
    fun tcpValidation_checksHostAndPortRanges() {
        assertTrue(TcpHeadunitClient.isValidHost("192.168.43.1"))
        assertTrue(TcpHeadunitClient.isValidHost("pixel-server.local"))
        assertFalse(TcpHeadunitClient.isValidHost(""))
        assertFalse(TcpHeadunitClient.isValidHost("192.168.1.1 bad"))

        assertEquals(5277, TcpHeadunitClient.parseValidPort("5277"))
        assertNull(TcpHeadunitClient.parseValidPort("0"))
        assertNull(TcpHeadunitClient.parseValidPort("70000"))
        assertNull(TcpHeadunitClient.parseValidPort("abc"))
    }

    @Test
    fun selfSignedX509_completesTls12EngineHandshakeAndEncryptsPayload() {
        val clientCtx = buildSelfSignedSslContext("ClientTest")
        val serverCtx = buildSelfSignedSslContext("ServerTest")

        val clientEngine = AapTlsEngine(
            clientCtx.createSSLEngine().apply {
                useClientMode = true
                enabledProtocols = arrayOf("TLSv1.2")
            },
        )
        val serverEngine = AapTlsEngine(
            serverCtx.createSSLEngine().apply {
                useClientMode = false
                needClientAuth = true
                enabledProtocols = arrayOf("TLSv1.2")
            },
        )

        clientEngine.beginHandshake()
        serverEngine.beginHandshake()

        var rounds = 0
        while (rounds < 16 &&
            (clientEngine.handshakeStatus != SSLEngineResult.HandshakeStatus.NOT_HANDSHAKING ||
                serverEngine.handshakeStatus != SSLEngineResult.HandshakeStatus.NOT_HANDSHAKING)
        ) {
            clientEngine.produceHandshakeData()?.let { serverEngine.consumeHandshakeData(it) }
            serverEngine.produceHandshakeData()?.let { clientEngine.consumeHandshakeData(it) }
            rounds++
        }

        assertEquals(SSLEngineResult.HandshakeStatus.NOT_HANDSHAKING, clientEngine.handshakeStatus)
        assertEquals(SSLEngineResult.HandshakeStatus.NOT_HANDSHAKING, serverEngine.handshakeStatus)

        val secret = "OpenHeadunit-AAP-Frame".toByteArray(Charsets.UTF_8)
        val ciphertext = clientEngine.encrypt(secret)
        assertFalse(secret.contentEquals(ciphertext))
        val decrypted = serverEngine.decrypt(ciphertext)
        assertArrayEquals(secret, decrypted)
    }

    private fun buildSelfSignedSslContext(cn: String): SSLContext {
        val rng = SecureRandom()
        val kp = KeyPairGenerator.getInstance("RSA").apply { initialize(2048, rng) }.generateKeyPair()
        val now = Date()
        val after = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            time = now
            add(Calendar.YEAR, 1)
        }.time

        val certDer = DeviceTlsKeystoreManager.buildSelfSignedX509Der(
            commonName = cn,
            organization = "OpenHeadunit",
            serial = BigInteger(64, rng).add(BigInteger.ONE),
            notBefore = now,
            notAfter = after,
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
            .generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate
        assertNotNull(cert)
        cert.verify(kp.public)

        val secret = "test-pass".toCharArray()
        val ks = KeyStore.getInstance("PKCS12").apply {
            load(null, secret)
            setKeyEntry("k", kp.private, secret, arrayOf(cert))
        }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(ks, secret)
        }
        val trustAll = arrayOf<TrustManager>(
            object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            },
        )
        return SSLContext.getInstance("TLSv1.2").apply {
            init(kmf.keyManagers, trustAll, rng)
        }
    }
}
