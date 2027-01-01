package com.example.wifi

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.Closeable
import java.util.ArrayDeque
import java.util.concurrent.Executors

data class DiscoveredHeadunitServer(
    val serviceName: String,
    val serviceType: String,
    val host: String,
    val port: Int,
) {
    val endpointKey: String get() = "$host:$port"
}

/**
 * Discovers Android Auto Head Unit Server instances on the local Wi-Fi / hotspot subnet
 * via Android's [NsdManager] (mDNS / DNS-SD), managing a [WifiManager.MulticastLock] and
 * serializing service resolutions to avoid `FAILURE_ALREADY_ACTIVE`.
 */
class NsdServerDiscovery(
    context: Context,
    private val onLog: (isError: Boolean, tag: String, message: String) -> Unit = { _, _, _ -> },
) : Closeable {

    private val appContext = context.applicationContext
    private val nsdManager: NsdManager? =
        appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val wifiManager: WifiManager? =
        appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val resolveLock = Any()
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private val activeListeners = mutableListOf<NsdManager.DiscoveryListener>()
    private var multicastLock: WifiManager.MulticastLock? = null
    private val resolveExecutor = Executors.newSingleThreadExecutor()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _servers = MutableStateFlow<List<DiscoveredHeadunitServer>>(emptyList())
    val servers: StateFlow<List<DiscoveredHeadunitServer>> = _servers.asStateFlow()

    fun startDiscovery() {
        val manager = nsdManager ?: run {
            onLog(true, "mDNS", "NsdManager service unavailable on this device")
            return
        }
        if (_isScanning.value) return

        _servers.value = emptyList()
        acquireMulticastLock()
        _isScanning.value = true

        var startedAny = false
        for (serviceType in SERVICE_TYPES) {
            val listener = createDiscoveryListener(serviceType)
            try {
                manager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
                activeListeners.add(listener)
                startedAny = true
            } catch (e: RuntimeException) {
                onLog(true, "mDNS", "Failed starting $serviceType discovery: ${e.message}")
            }
        }

        if (startedAny) {
            onLog(false, "mDNS", "Scanning local Wi-Fi for ${SERVICE_TYPES.joinToString(", ")}")
        } else {
            stopDiscovery()
        }
    }

    fun stopDiscovery() {
        val manager = nsdManager
        synchronized(resolveLock) {
            resolveQueue.clear()
            resolving = false
        }
        val listenersCopy = activeListeners.toList()
        activeListeners.clear()
        if (manager != null) {
            for (listener in listenersCopy) {
                runCatching { manager.stopServiceDiscovery(listener) }
            }
        }
        releaseMulticastLock()
        if (_isScanning.value) {
            _isScanning.value = false
            onLog(false, "mDNS", "Stopped mDNS discovery")
        }
    }

    override fun close() {
        stopDiscovery()
        resolveExecutor.shutdownNow()
    }

    private fun createDiscoveryListener(expectedType: String): NsdManager.DiscoveryListener {
        return object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {
                onLog(false, "mDNS", "Discovery started for $serviceType")
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                enqueueResolve(serviceInfo)
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                val lostName = serviceInfo.serviceName
                _servers.update { current ->
                    current.filterNot { it.serviceName == lostName }
                }
                onLog(false, "mDNS", "Service lost: $lostName")
            }

            override fun onDiscoveryStopped(serviceType: String) {
                onLog(false, "mDNS", "Discovery stopped for $serviceType")
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                onLog(true, "mDNS", "Start failed for $expectedType (code=$errorCode)")
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                onLog(true, "mDNS", "Stop failed for $expectedType (code=$errorCode)")
            }
        }
    }

    private fun enqueueResolve(serviceInfo: NsdServiceInfo) {
        synchronized(resolveLock) {
            resolveQueue.addLast(serviceInfo)
            if (!resolving) {
                resolveNextLocked()
            }
        }
    }

    private fun resolveNextLocked() {
        val manager = nsdManager ?: run {
            resolving = false
            return
        }
        val next = resolveQueue.pollFirst() ?: run {
            resolving = false
            return
        }
        resolving = true

        val onResolved: (NsdServiceInfo) -> Unit = { resolved ->
            val hostAddress = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                resolved.hostAddresses.firstOrNull()?.hostAddress
            } else {
                @Suppress("DEPRECATION")
                resolved.host?.hostAddress
            }
            val port = resolved.port
            if (!hostAddress.isNullOrBlank() && port > 0) {
                val server = DiscoveredHeadunitServer(
                    serviceName = resolved.serviceName,
                    serviceType = resolved.serviceType,
                    host = hostAddress,
                    port = port,
                )
                _servers.update { current ->
                    (current.filterNot { it.endpointKey == server.endpointKey } + server)
                        .sortedBy { it.serviceName }
                }
                onLog(false, "mDNS", "Resolved ${server.serviceName} at ${server.host}:${server.port}")
            }
            synchronized(resolveLock) { resolveNextLocked() }
        }

        val onFailed: (Int) -> Unit = { errorCode ->
            onLog(true, "mDNS", "Resolve failed for ${next.serviceName} (code=$errorCode)")
            synchronized(resolveLock) { resolveNextLocked() }
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                manager.registerServiceInfoCallback(
                    next,
                    resolveExecutor,
                    object : NsdManager.ServiceInfoCallback {
                        override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                            onFailed(errorCode)
                        }

                        override fun onServiceUpdated(serviceInfo: NsdServiceInfo) {
                            runCatching { manager.unregisterServiceInfoCallback(this) }
                            onResolved(serviceInfo)
                        }

                        override fun onServiceLost() {
                            runCatching { manager.unregisterServiceInfoCallback(this) }
                            synchronized(resolveLock) { resolveNextLocked() }
                        }

                        override fun onServiceInfoCallbackUnregistered() = Unit
                    },
                )
            } else {
                @Suppress("DEPRECATION")
                manager.resolveService(
                    next,
                    object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                            onFailed(errorCode)
                        }

                        override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                            onResolved(serviceInfo)
                        }
                    },
                )
            }
        } catch (e: RuntimeException) {
            onLog(true, "mDNS", "Resolve exception for ${next.serviceName}: ${e.message}")
            synchronized(resolveLock) { resolveNextLocked() }
        }
    }

    private fun acquireMulticastLock() {
        val manager = wifiManager ?: return
        if (multicastLock?.isHeld == true) return
        val lock = manager.createMulticastLock("openheadunit_mdns_lock").apply {
            setReferenceCounted(false)
        }
        runCatching {
            lock.acquire()
            multicastLock = lock
        }.onFailure {
            onLog(true, "mDNS", "Could not acquire multicast lock: ${it.message}")
        }
    }

    private fun releaseMulticastLock() {
        val lock = multicastLock ?: return
        multicastLock = null
        runCatching {
            if (lock.isHeld) lock.release()
        }
    }

    companion object {
        // Common mDNS service types used by Android Auto Head Unit Server / wireless projection apps.
        val SERVICE_TYPES: List<String> = listOf(
            "_android-auto._tcp.",
            "_aap._tcp.",
        )
    }
}
