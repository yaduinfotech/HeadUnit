package com.example.protocol.tls

import java.nio.ByteBuffer
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLEngineResult

/**
 * Wraps [SSLEngine] to execute TLS 1.2 handshake steps and seal/open application payloads
 * carried inside Android Auto `SSL_HANDSHAKE (0x0003)` and encrypted channel frames.
 */
class AapTlsEngine(
    private val sslEngine: SSLEngine,
) {
    private val emptyBuffer = ByteBuffer.allocate(0)
    private var appBufferSize = maxOf(sslEngine.session.applicationBufferSize, 16_384)
    private var netBufferSize = maxOf(sslEngine.session.packetBufferSize, 16_384)
    private var inboundNetBuffer = ByteBuffer.allocate(netBufferSize)

    val handshakeStatus: SSLEngineResult.HandshakeStatus
        get() = sslEngine.handshakeStatus

    val activeCipherSuite: String
        get() = sslEngine.session.cipherSuite ?: "TLS"

    val activeProtocol: String
        get() = sslEngine.session.protocol ?: DeviceTlsKeystoreManager.TLS_PROTOCOL

    fun beginHandshake() {
        sslEngine.beginHandshake()
    }

    /**
     * Generates outbound TLS handshake bytes while [SSLEngineResult.HandshakeStatus.NEED_WRAP]
     * and runs any delegated cryptographic tasks.
     */
    @Synchronized
    fun produceHandshakeData(): ByteArray? {
        runDelegatedTasks()
        if (sslEngine.handshakeStatus != SSLEngineResult.HandshakeStatus.NEED_WRAP) {
            return null
        }
        val chunks = mutableListOf<ByteArray>()
        var total = 0
        var guard = 0
        while (sslEngine.handshakeStatus == SSLEngineResult.HandshakeStatus.NEED_WRAP) {
            if (++guard > MAX_HANDSHAKE_STEPS) {
                throw IllegalStateException("TLS handshake wrap made no progress")
            }
            val out = ByteBuffer.allocate(netBufferSize)
            val result = sslEngine.wrap(emptyBuffer, out)
            when (result.status) {
                SSLEngineResult.Status.OK -> {
                    out.flip()
                    if (out.hasRemaining()) {
                        val bytes = ByteArray(out.remaining())
                        out.get(bytes)
                        chunks.add(bytes)
                        total += bytes.size
                    }
                    runDelegatedTasks()
                }

                SSLEngineResult.Status.BUFFER_OVERFLOW -> {
                    netBufferSize = maxOf(netBufferSize * 2, sslEngine.session.packetBufferSize)
                }

                SSLEngineResult.Status.CLOSED -> {
                    throw IllegalStateException("TLS handshake closed or rejected by server")
                }

                SSLEngineResult.Status.BUFFER_UNDERFLOW -> break
            }
        }
        if (total == 0) return null
        val combined = ByteArray(total)
        var pos = 0
        for (chunk in chunks) {
            System.arraycopy(chunk, 0, combined, pos, chunk.size)
            pos += chunk.size
        }
        return combined
    }

    /**
     * Feeds inbound TLS handshake bytes received from the peer inside `SSL_HANDSHAKE (0x0003)`.
     */
    @Synchronized
    fun consumeHandshakeData(data: ByteArray) {
        appendInboundNetBytes(data)
        inboundNetBuffer.flip()
        try {
            var keepGoing = true
            var guard = 0
            while (keepGoing &&
                inboundNetBuffer.hasRemaining() &&
                sslEngine.handshakeStatus == SSLEngineResult.HandshakeStatus.NEED_UNWRAP
            ) {
                if (++guard > MAX_HANDSHAKE_STEPS) {
                    throw IllegalStateException("TLS handshake unwrap made no progress")
                }
                val appOut = ByteBuffer.allocate(appBufferSize)
                val result = sslEngine.unwrap(inboundNetBuffer, appOut)
                when (result.status) {
                    SSLEngineResult.Status.OK -> {
                        runDelegatedTasks()
                    }

                    SSLEngineResult.Status.BUFFER_OVERFLOW -> {
                        appBufferSize = maxOf(appBufferSize * 2, sslEngine.session.applicationBufferSize)
                    }

                    SSLEngineResult.Status.BUFFER_UNDERFLOW -> {
                        keepGoing = false
                    }

                    SSLEngineResult.Status.CLOSED -> {
                        throw IllegalStateException("TLS handshake closed or rejected by server")
                    }
                }
            }
        } finally {
            inboundNetBuffer.compact()
        }
        runDelegatedTasks()
    }

    @Synchronized
    fun encrypt(plaintext: ByteArray): ByteArray {
        val src = ByteBuffer.wrap(plaintext)
        var out = ByteBuffer.allocate(maxOf(netBufferSize, plaintext.size + 512))
        while (true) {
            val result = sslEngine.wrap(src, out)
            when (result.status) {
                SSLEngineResult.Status.OK -> {
                    if (!src.hasRemaining()) break
                }

                SSLEngineResult.Status.BUFFER_OVERFLOW -> {
                    val grown = ByteBuffer.allocate(out.capacity() * 2)
                    out.flip()
                    grown.put(out)
                    out = grown
                }

                else -> error("TLS wrap failed with status=${result.status}")
            }
        }
        out.flip()
        return ByteArray(out.remaining()).also { out.get(it) }
    }

    @Synchronized
    fun decrypt(ciphertext: ByteArray): ByteArray {
        appendInboundNetBytes(ciphertext)
        inboundNetBuffer.flip()
        val output = mutableListOf<ByteArray>()
        var total = 0
        try {
            while (inboundNetBuffer.hasRemaining()) {
                val dst = ByteBuffer.allocate(appBufferSize)
                val result = sslEngine.unwrap(inboundNetBuffer, dst)
                when (result.status) {
                    SSLEngineResult.Status.OK -> {
                        dst.flip()
                        if (dst.hasRemaining()) {
                            val chunk = ByteArray(dst.remaining())
                            dst.get(chunk)
                            output.add(chunk)
                            total += chunk.size
                        }
                    }

                    SSLEngineResult.Status.BUFFER_OVERFLOW -> {
                        appBufferSize = maxOf(appBufferSize * 2, sslEngine.session.applicationBufferSize)
                    }

                    SSLEngineResult.Status.BUFFER_UNDERFLOW -> break
                    SSLEngineResult.Status.CLOSED -> break
                }
            }
        } finally {
            inboundNetBuffer.compact()
        }
        val combined = ByteArray(total)
        var pos = 0
        for (chunk in output) {
            System.arraycopy(chunk, 0, combined, pos, chunk.size)
            pos += chunk.size
        }
        return combined
    }

    @Synchronized
    fun close() {
        runCatching { sslEngine.closeOutbound() }
    }

    private fun runDelegatedTasks() {
        while (sslEngine.handshakeStatus == SSLEngineResult.HandshakeStatus.NEED_TASK) {
            val task = sslEngine.delegatedTask ?: break
            task.run()
        }
    }

    private fun appendInboundNetBytes(data: ByteArray) {
        if (inboundNetBuffer.remaining() < data.size) {
            val required = inboundNetBuffer.position() + data.size + 1024
            val grown = ByteBuffer.allocate(maxOf(inboundNetBuffer.capacity() * 2, required))
            inboundNetBuffer.flip()
            grown.put(inboundNetBuffer)
            inboundNetBuffer = grown
        }
        inboundNetBuffer.put(data)
    }

    companion object {
        private const val MAX_HANDSHAKE_STEPS = 32
    }
}
