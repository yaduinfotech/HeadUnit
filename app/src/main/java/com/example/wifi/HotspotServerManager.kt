package com.example.wifi

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.Closeable
import java.io.IOException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException

data class HotspotCredentials(
    val ssid: String,
    val passphrase: String,
    val hostIp: String,
    val port: Int = TcpHeadunitClient.DEFAULT_PORT,
    val bssid: String = DEFAULT_BSSID,
) {
    companion object {
        const val DEFAULT_BSSID = "02:00:00:00:00:00"
    }
}

sealed interface HotspotServerState {
    data object Idle : HotspotServerState
    data object Starting : HotspotServerState

    data class Listening(
        val credentials: HotspotCredentials,
        val isLocalOnlyHotspotActive: Boolean,
    ) : HotspotServerState

    data class ClientConnected(
        val credentials: HotspotCredentials,
        val remoteIp: String,
    ) : HotspotServerState

    data class Error(
        val message: String,
        val tcpListenerActive: Boolean = false,
    ) : HotspotServerState
}

/**
 * Starts an Android Local-Only Hotspot (API 26+) paired with a TCP `5277` [ServerSocket]
 * listener so an Android Auto phone can connect directly to this head unit wirelessly.
 */
class HotspotServerManager(
    context: Context,
    private val port: Int = TcpHeadunitClient.DEFAULT_PORT,
    private val onClientAccepted: (remoteIp: String, port: Int, socket: Socket) -> Unit,
    private val onLog: (isError: Boolean, tag: String, message: String) -> Unit = { _, _, _ -> },
) : Closeable {

    private val appContext = context.applicationContext
    private val wifiManager: WifiManager? =
        appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<HotspotServerState>(HotspotServerState.Idle)
    val state: StateFlow<HotspotServerState> = _state.asStateFlow()

    @Volatile
    private var reservation: WifiManager.LocalOnlyHotspotReservation? = null

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var activeCredentials: HotspotCredentials? = null

    private var acceptJob: Job? = null

    val currentCredentials: HotspotCredentials?
        get() = activeCredentials?.let { creds ->
            val refreshed = resolveHotspotIpv4(getLocalIpv4Candidates())
            creds.copy(hostIp = refreshed).also { activeCredentials = it }
        }

    fun requiredPermissions(): Array<String> = requiredHotspotPermissions(Build.VERSION.SDK_INT)

    fun hasRequiredPermission(): Boolean =
        requiredPermissions().all { perm ->
            ContextCompat.checkSelfPermission(appContext, perm) == PackageManager.PERMISSION_GRANTED
        }

    @SuppressLint("MissingPermission")
    fun startHotspotAndServer() {
        val wm = wifiManager
        if (wm == null) {
            _state.value = HotspotServerState.Error("Wi-Fi hardware is unavailable on this device.")
            return
        }
        if (!hasRequiredPermission()) {
            _state.value = HotspotServerState.Error("Grant nearby Wi-Fi permission to start hotspot.")
            return
        }
        if (_state.value is HotspotServerState.Starting || _state.value is HotspotServerState.Listening) {
            return
        }

        stopInternal(resetState = false)
        _state.value = HotspotServerState.Starting
        onLog(false, "AP", "Starting Local-Only Hotspot + TCP $port listener...")

        try {
            wm.startLocalOnlyHotspot(
                object : WifiManager.LocalOnlyHotspotCallback() {
                    override fun onStarted(res: WifiManager.LocalOnlyHotspotReservation) {
                        reservation = res
                        val creds = extractCredentials(res)
                        activeCredentials = creds
                        onLog(false, "AP", "Hotspot ready: SSID=${creds.ssid}, IP=${creds.hostIp}:$port")
                        startTcpListener(creds, hotspotActive = true)
                    }

                    override fun onStopped() {
                        onLog(false, "AP", "Local-Only Hotspot stopped by system")
                        stopInternal(resetState = true)
                    }

                    override fun onFailed(reason: Int) {
                        val message = failureMessage(reason)
                        onLog(true, "AP", message)
                        // Fallback: still open TCP listener so an existing system hotspot works
                        val fallbackCreds = HotspotCredentials(
                            ssid = "Head Unit Hotspot",
                            passphrase = "",
                            hostIp = resolveHotspotIpv4(getLocalIpv4Candidates()),
                            port = port,
                        )
                        activeCredentials = fallbackCreds
                        startTcpListener(fallbackCreds, hotspotActive = false, overrideError = message)
                    }
                },
                mainHandler,
            )
        } catch (e: SecurityException) {
            val msg = "Hotspot permission denied: ${e.message ?: "check permissions"}"
            onLog(true, "AP", msg)
            _state.value = HotspotServerState.Error(msg)
        } catch (e: IllegalStateException) {
            val msg = "Hotspot already active or busy. Stop tethering or open Hotspot settings."
            onLog(true, "AP", "$msg (${e.message})")
            val fallbackCreds = HotspotCredentials(
                ssid = "System Hotspot",
                passphrase = "",
                hostIp = resolveHotspotIpv4(getLocalIpv4Candidates()),
                port = port,
            )
            activeCredentials = fallbackCreds
            startTcpListener(fallbackCreds, hotspotActive = false, overrideError = msg)
        }
    }

    /**
     * Starts only the TCP `5277` listener when the user enables the device's system hotspot manually.
     */
    fun startTcpListenerOnly() {
        val creds = HotspotCredentials(
            ssid = "System Hotspot",
            passphrase = "",
            hostIp = resolveHotspotIpv4(getLocalIpv4Candidates()),
            port = port,
        )
        activeCredentials = creds
        startTcpListener(creds, hotspotActive = false)
    }

    fun stop() {
        stopInternal(resetState = true)
    }

    override fun close() {
        stopInternal(resetState = true)
        scope.cancel()
    }

    private fun startTcpListener(
        creds: HotspotCredentials,
        hotspotActive: Boolean,
        overrideError: String? = null,
    ) {
        acceptJob?.cancel()
        runCatching { serverSocket?.close() }
        serverSocket = null

        acceptJob = scope.launch {
            try {
                val ss = ServerSocket().apply {
                    reuseAddress = true
                    soTimeout = ACCEPT_TIMEOUT_MS
                    bind(InetSocketAddress(port))
                }
                serverSocket = ss

                val refreshedIp = if (hotspotActive) {
                    awaitApIpv4()
                } else {
                    resolveHotspotIpv4(getLocalIpv4Candidates())
                }
                val liveCreds = creds.copy(hostIp = refreshedIp)
                activeCredentials = liveCreds

                if (overrideError != null) {
                    _state.value = HotspotServerState.Error(
                        message = overrideError,
                        tcpListenerActive = true,
                    )
                } else {
                    _state.value = HotspotServerState.Listening(
                        credentials = liveCreds,
                        isLocalOnlyHotspotActive = hotspotActive,
                    )
                }
                onLog(false, "AP", "TCP server listening on ${liveCreds.hostIp}:$port")

                while (isActive && !ss.isClosed) {
                    val client = try {
                        ss.accept()
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
                    val remoteIp = client.inetAddress?.hostAddress ?: "phone"
                    onLog(false, "AP", "Accepted Android Auto client from $remoteIp:$port")
                    _state.value = HotspotServerState.ClientConnected(
                        credentials = liveCreds,
                        remoteIp = remoteIp,
                    )
                    onClientAccepted(remoteIp, port, client)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: IOException) {
                if (isActive) {
                    val msg = "TCP server error on port $port: ${e.message ?: e.javaClass.simpleName}"
                    onLog(true, "AP", msg)
                    _state.value = HotspotServerState.Error(msg, tcpListenerActive = false)
                }
            } finally {
                runCatching { serverSocket?.close() }
                serverSocket = null
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun extractCredentials(res: WifiManager.LocalOnlyHotspotReservation): HotspotCredentials {
        val ssid: String
        val passphrase: String
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val softAp = res.softApConfiguration
            ssid = softAp.ssid?.ifBlank { "OpenHeadunit-AP" } ?: "OpenHeadunit-AP"
            passphrase = softAp.passphrase.orEmpty()
        } else {
            val cfg = res.wifiConfiguration
            ssid = cfg?.SSID?.trim('"')?.ifBlank { "OpenHeadunit-AP" } ?: "OpenHeadunit-AP"
            passphrase = cfg?.preSharedKey?.trim('"').orEmpty()
        }
        val ip = resolveHotspotIpv4(getLocalIpv4Candidates())
        return HotspotCredentials(
            ssid = ssid,
            passphrase = passphrase,
            hostIp = ip,
            port = port,
        )
    }

    private fun stopInternal(resetState: Boolean) {
        acceptJob?.cancel()
        acceptJob = null
        val ss = serverSocket
        serverSocket = null
        runCatching { ss?.close() }

        val res = reservation
        reservation = null
        runCatching { res?.close() }

        activeCredentials = null
        if (resetState) {
            _state.value = HotspotServerState.Idle
        }
    }

    private suspend fun awaitApIpv4(): String {
        repeat(9) {
            val candidates = getLocalIpv4Candidates()
            val hasApInterface = candidates.any { (name, _) ->
                name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("softap")
            }
            if (hasApInterface) return resolveHotspotIpv4(candidates)
            delay(200L)
        }
        return resolveHotspotIpv4(getLocalIpv4Candidates())
    }

    private fun getLocalIpv4Candidates(): List<Pair<String, String>> {
        return runCatching {
            val out = mutableListOf<Pair<String, String>>()
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        addr.hostAddress?.let { ip -> out.add(nif.name.lowercase() to ip) }
                    }
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun failureMessage(reason: Int): String = when (reason) {
        WifiManager.LocalOnlyHotspotCallback.ERROR_NO_CHANNEL ->
            "Hotspot failed: no Wi-Fi channel available. Use Hotspot Settings."
        WifiManager.LocalOnlyHotspotCallback.ERROR_TETHERING_DISALLOWED ->
            "Hotspot blocked by system policy. Use Hotspot Settings."
        WifiManager.LocalOnlyHotspotCallback.ERROR_INCOMPATIBLE_MODE ->
            "Hotspot incompatible with current Wi-Fi mode. Turn off existing hotspot first."
        else ->
            "Unable to start Local-Only Hotspot (error $reason)."
    }

    companion object {
        const val DEFAULT_HOTSPOT_IP = "192.168.43.1"
        private const val ACCEPT_TIMEOUT_MS = 1_000

        fun requiredHotspotPermissions(sdkInt: Int): Array<String> {
            return if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
                arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
            } else {
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
            }
        }

        /**
         * Pure selector favoring AP-style interfaces (`ap*`, `swlan*`, `softap*`, `wlan*`)
         * and falling back to `192.168.43.1` when the OS has not finished assigning the AP IP yet.
         */
        fun resolveHotspotIpv4(candidates: List<Pair<String, String>>): String {
            if (candidates.isEmpty()) return DEFAULT_HOTSPOT_IP
            val apPreferred = candidates.firstOrNull { (name, _) ->
                name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("softap")
            }
            if (apPreferred != null) return apPreferred.second
            val wlan = candidates.firstOrNull { (name, _) -> name.startsWith("wlan") }
            if (wlan != null) return wlan.second
            return candidates.first().second
        }
    }
}
