package com.example.wifi

import com.example.transport.ProjectionTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicLong

sealed interface TcpConnectionState {
    data object Idle : TcpConnectionState

    data class Connecting(
        val host: String,
        val port: Int,
    ) : TcpConnectionState

    data class Connected(
        val host: String,
        val port: Int,
        val localAddress: String,
        val tcpNoDelay: Boolean,
        val connectionId: Long = 0L,
    ) : TcpConnectionState

    data class Error(
        val message: String,
        val host: String? = null,
        val port: Int? = null,
    ) : TcpConnectionState
}

/**
 * Low-latency TCP Socket Client connecting to a phone's Android Auto Head Unit Server
 * (default port 5277) over a Wi-Fi hotspot or Wi-Fi Direct link.
 *
 * Implements [ProjectionTransport] so the exact same AAP framing and TLS 1.2 session
 * layer runs interchangeably over USB AOA bulk endpoints or Wi-Fi TCP sockets.
 */
class TcpHeadunitClient(
    private val socketBufferBytes: Int = DEFAULT_SOCKET_BUFFER_BYTES,
    private val onLog: (isError: Boolean, tag: String, message: String) -> Unit = { _, _, _ -> },
) : ProjectionTransport {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lifecycleMutex = Mutex()
    private val readMutex = Mutex()
    private val writeMutex = Mutex()

    private val _connectionState = MutableStateFlow<TcpConnectionState>(TcpConnectionState.Idle)
    val connectionState: StateFlow<TcpConnectionState> = _connectionState.asStateFlow()

    @Volatile
    private var socket: Socket? = null

    @Volatile
    private var inputStream: InputStream? = null

    @Volatile
    private var outputStream: OutputStream? = null

    private var connectJob: Job? = null
    private val lifecycleGeneration = AtomicLong(0L)

    override val transportName: String = "WIFI-TCP"

    override val isOpen: Boolean
        get() {
            val s = socket
            return s != null && s.isConnected && !s.isClosed && inputStream != null && outputStream != null
        }

    fun connect(
        host: String,
        port: Int = DEFAULT_PORT,
        connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
    ) {
        val trimmedHost = host.trim()
        if (trimmedHost.isEmpty()) {
            _connectionState.value = TcpConnectionState.Error("Server host cannot be empty.")
            return
        }
        if (port !in 1..65535) {
            _connectionState.value = TcpConnectionState.Error("Port must be between 1 and 65535.")
            return
        }

        connectJob?.cancel()
        val generation = lifecycleGeneration.incrementAndGet()
        connectJob = scope.launch {
            lifecycleMutex.withLock {
                if (lifecycleGeneration.get() != generation) return@withLock
                closeSocketLocked()
                _connectionState.value = TcpConnectionState.Connecting(trimmedHost, port)
                onLog(false, "TCP", "Opening socket to $trimmedHost:$port (timeout ${connectTimeoutMs}ms)")

                val candidate = Socket()
                try {
                    candidate.tcpNoDelay = true
                    candidate.keepAlive = true
                    candidate.receiveBufferSize = socketBufferBytes
                    candidate.sendBufferSize = socketBufferBytes
                    candidate.soTimeout = ProjectionTransport.DEFAULT_TRANSFER_TIMEOUT_MS
                    candidate.connect(InetSocketAddress(trimmedHost, port), connectTimeoutMs)

                    val inStream = candidate.getInputStream()
                    val outStream = candidate.getOutputStream()

                    socket = candidate
                    inputStream = inStream
                    outputStream = outStream

                    val localAddr = "${candidate.localAddress?.hostAddress ?: "local"}:${candidate.localPort}"
                    _connectionState.value = TcpConnectionState.Connected(
                        host = trimmedHost,
                        port = port,
                        localAddress = localAddr,
                        tcpNoDelay = candidate.tcpNoDelay,
                        connectionId = generation,
                    )
                    onLog(false, "TCP", "Connected to $trimmedHost:$port from $localAddr (TCP_NODELAY=true)")
                } catch (ce: CancellationException) {
                    runCatching { candidate.close() }
                    _connectionState.value = TcpConnectionState.Idle
                    throw ce
                } catch (e: IOException) {
                    runCatching { candidate.close() }
                    val msg = "TCP connect failed ($trimmedHost:$port): ${e.message ?: e.javaClass.simpleName}"
                    _connectionState.value = TcpConnectionState.Error(msg, trimmedHost, port)
                    onLog(true, "TCP", msg)
                }
            }
        }
    }

    /**
     * Adopts an already-connected [Socket] (from single-socket port scanning or an accepted
     * Local-Only Hotspot TCP server connection) without closing and re-dialing.
     */
    fun attachSocket(
        host: String,
        port: Int,
        connectedSocket: Socket,
    ) {
        connectJob?.cancel()
        val generation = lifecycleGeneration.incrementAndGet()
        connectJob = scope.launch {
            lifecycleMutex.withLock {
                if (lifecycleGeneration.get() != generation) {
                    runCatching { connectedSocket.close() }
                    return@withLock
                }
                closeSocketLocked()
                try {
                    runCatching { connectedSocket.tcpNoDelay = true }
                    runCatching { connectedSocket.keepAlive = true }
                    runCatching { connectedSocket.receiveBufferSize = socketBufferBytes }
                    runCatching { connectedSocket.sendBufferSize = socketBufferBytes }
                    connectedSocket.soTimeout = ProjectionTransport.DEFAULT_TRANSFER_TIMEOUT_MS

                    val inStream = connectedSocket.getInputStream()
                    val outStream = connectedSocket.getOutputStream()

                    socket = connectedSocket
                    inputStream = inStream
                    outputStream = outStream

                    val localAddr = "${connectedSocket.localAddress?.hostAddress ?: "local"}:${connectedSocket.localPort}"
                    _connectionState.value = TcpConnectionState.Connected(
                        host = host,
                        port = port,
                        localAddress = localAddr,
                        tcpNoDelay = runCatching { connectedSocket.tcpNoDelay }.getOrDefault(false),
                        connectionId = generation,
                    )
                    onLog(false, "TCP", "Attached live socket to $host:$port from $localAddr")
                } catch (e: IOException) {
                    runCatching { connectedSocket.close() }
                    val msg = "Socket attach failed ($host:$port): ${e.message ?: e.javaClass.simpleName}"
                    _connectionState.value = TcpConnectionState.Error(msg, host, port)
                    onLog(true, "TCP", msg)
                }
            }
        }
    }

    fun disconnect() {
        connectJob?.cancel()
        val generation = lifecycleGeneration.incrementAndGet()
        scope.launch {
            lifecycleMutex.withLock {
                if (lifecycleGeneration.get() != generation) return@withLock
                val wasOpen = socket != null
                closeSocketLocked()
                _connectionState.value = TcpConnectionState.Idle
                if (wasOpen) {
                    onLog(false, "TCP", "TCP socket closed")
                }
            }
        }
    }

    override suspend fun read(buffer: ByteArray, timeoutMs: Int): Int {
        return withContext(Dispatchers.IO) {
            readMutex.withLock {
                val currentSocket = socket ?: return@withLock -1
                val stream = inputStream ?: return@withLock -1
                try {
                    if (currentSocket.soTimeout != timeoutMs && timeoutMs >= 0) {
                        currentSocket.soTimeout = timeoutMs
                    }
                    stream.read(buffer)
                } catch (_: SocketTimeoutException) {
                    0
                } catch (e: IOException) {
                    onLog(true, "TCP", "Read error: ${e.message ?: e.javaClass.simpleName}")
                    handleUnexpectedDisconnect(e.message)
                    -1
                }
            }
        }
    }

    override suspend fun write(
        data: ByteArray,
        offset: Int,
        length: Int,
        timeoutMs: Int,
    ): Int {
        require(offset >= 0 && length >= 0 && offset + length <= data.size) {
            "Invalid write range: offset=$offset length=$length size=${data.size}"
        }
        return withContext(Dispatchers.IO) {
            writeMutex.withLock {
                val stream = outputStream ?: return@withLock -1
                try {
                    stream.write(data, offset, length)
                    stream.flush()
                    length
                } catch (e: IOException) {
                    onLog(true, "TCP", "Write error: ${e.message ?: e.javaClass.simpleName}")
                    handleUnexpectedDisconnect(e.message)
                    -1
                }
            }
        }
    }

    override fun close() {
        connectJob?.cancel()
        closeSocketLocked()
        scope.cancel()
    }

    private fun handleUnexpectedDisconnect(reason: String?) {
        val current = _connectionState.value
        if (current is TcpConnectionState.Connected) {
            closeSocketLocked()
            _connectionState.value = TcpConnectionState.Error(
                message = "Connection dropped: ${reason ?: "Peer closed socket"}",
                host = current.host,
                port = current.port,
            )
        }
    }

    private fun closeSocketLocked() {
        val s = socket
        val inStream = inputStream
        val outStream = outputStream
        socket = null
        inputStream = null
        outputStream = null
        runCatching { inStream?.close() }
        runCatching { outStream?.close() }
        runCatching { s?.close() }
    }

    companion object {
        const val DEFAULT_PORT = 5277
        const val DEFAULT_CONNECT_TIMEOUT_MS = 5_000
        const val DEFAULT_SOCKET_BUFFER_BYTES = 256 * 1024

        fun isValidHost(value: String): Boolean {
            val trimmed = value.trim()
            if (trimmed.isEmpty() || trimmed.length > 253) return false
            if (trimmed.any { it.isWhitespace() }) return false
            return HOST_PATTERN.matches(trimmed)
        }

        fun parseValidPort(value: String): Int? {
            val port = value.trim().toIntOrNull() ?: return null
            return if (port in 1..65535) port else null
        }

        private val HOST_PATTERN = Regex("^[A-Za-z0-9.:\\-]+$")
    }
}
