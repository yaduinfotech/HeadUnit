package com.example.wifi

import android.content.Context
import android.net.ConnectivityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Discovers standard Android Auto Head Unit Server instances listening on TCP port `5277`
 * (which typically do NOT advertise mDNS).
 *
 * Probe order minimizes time-to-connect on phone hotspots and home Wi-Fi:
 * 1. Last saved host IP
 * 2. Active Wi-Fi default gateway IP(s) from [ConnectivityManager.getLinkProperties]
 * 3. Common mobile hotspot gateway IPs (`192.168.43.1`, `192.168.49.1`, `172.20.10.1`, `192.168.137.1`)
 * 4. Bounded parallel `/24` sweep of every active non-loopback site-local IPv4 interface
 */
class LocalSubnetServerScanner(
    context: Context,
    private val maxConcurrentProbes: Int = MAX_CONCURRENT_PROBES,
    private val onLog: (isError: Boolean, tag: String, message: String) -> Unit = { _, _, _ -> },
) {
    private val appContext = context.applicationContext

    suspend fun scanForServers(
        lastSavedHost: String,
        port: Int = TcpHeadunitClient.DEFAULT_PORT,
        onServerFound: (DiscoveredHeadunitServer) -> Unit,
        onConnectedSocket: ((DiscoveredHeadunitServer, Socket) -> Unit)? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        val localIps = getActiveLocalIpv4Addresses()
        val gatewayIps = getActiveGatewayIpv4Addresses()
        val (priorityHosts, subnetHosts) = partitionCandidateHosts(
            lastSavedHost = lastSavedHost,
            gatewayIps = gatewayIps,
            localIpv4Addresses = localIps,
        )

        onLog(
            false,
            "SCAN",
            "Probing port $port (${priorityHosts.size} priority + ${subnetHosts.size} LAN hosts)",
        )

        val foundAny = AtomicBoolean(false)
        val semaphore = Semaphore(maxConcurrentProbes)

        // Phase 1: probe priority hosts (last saved, gateway, common hotspot IPs) immediately
        if (priorityHosts.isNotEmpty()) {
            probeBatchUntilFirstFound(
                hosts = priorityHosts,
                port = port,
                timeoutMs = PRIORITY_TIMEOUT_MS,
                semaphore = semaphore,
                foundAny = foundAny,
                onServerFound = onServerFound,
                onConnectedSocket = onConnectedSocket,
            )
        }

        // Phase 2: bounded parallel sweep across active /24 subnet(s)
        if (!foundAny.get() && subnetHosts.isNotEmpty()) {
            probeBatchUntilFirstFound(
                hosts = subnetHosts,
                port = port,
                timeoutMs = SUBNET_TIMEOUT_MS,
                semaphore = semaphore,
                foundAny = foundAny,
                onServerFound = onServerFound,
                onConnectedSocket = onConnectedSocket,
            )
        }

        foundAny.get()
    }

    private suspend fun probeBatchUntilFirstFound(
        hosts: List<String>,
        port: Int,
        timeoutMs: Int,
        semaphore: Semaphore,
        foundAny: AtomicBoolean,
        onServerFound: (DiscoveredHeadunitServer) -> Unit,
        onConnectedSocket: ((DiscoveredHeadunitServer, Socket) -> Unit)?,
    ) {
        try {
            coroutineScope {
                hosts.map { host ->
                    async {
                        if (foundAny.get()) return@async
                        semaphore.withPermit {
                            if (foundAny.get()) return@withPermit
                            val connected = openSocketOrNull(host, port, timeoutMs) ?: return@withPermit
                            if (foundAny.compareAndSet(false, true)) {
                                val server = DiscoveredHeadunitServer(
                                    serviceName = "Head Unit Server ($host)",
                                    serviceType = "_tcp-probe.",
                                    host = host,
                                    port = port,
                                )
                                onLog(false, "SCAN", "Found Head Unit Server at $host:$port")
                                if (onConnectedSocket != null) {
                                    onServerFound(server)
                                    onConnectedSocket(server, connected)
                                } else {
                                    runCatching { connected.close() }
                                    onServerFound(server)
                                }
                                this@coroutineScope.cancel()
                            } else {
                                runCatching { connected.close() }
                            }
                        }
                    }
                }.awaitAll()
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            if (!foundAny.get()) throw ce
        }
    }

    private fun openSocketOrNull(host: String, port: Int, timeoutMs: Int): Socket? {
        val socket = Socket()
        return try {
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress(host, port), timeoutMs)
            socket
        } catch (_: Exception) {
            runCatching { socket.close() }
            null
        }
    }

    private fun getActiveGatewayIpv4Addresses(): List<String> {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return emptyList()
        return runCatching {
            val activeNet = cm.activeNetwork ?: return emptyList()
            val props = cm.getLinkProperties(activeNet) ?: return emptyList()
            props.routes
                .mapNotNull { it.gateway as? Inet4Address }
                .mapNotNull { it.hostAddress }
                .filter { it != "0.0.0.0" && isValidIpv4(it) }
                .distinct()
        }.getOrDefault(emptyList())
    }

    private fun getActiveLocalIpv4Addresses(): List<String> {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            val results = mutableListOf<String>()
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        addr.hostAddress?.let { results.add(it) }
                    }
                }
            }
            results.distinct()
        }.getOrDefault(emptyList())
    }

    companion object {
        const val MAX_CONCURRENT_PROBES = 24
        const val PRIORITY_TIMEOUT_MS = 450
        const val SUBNET_TIMEOUT_MS = 320

        val COMMON_HOTSPOT_GATEWAYS: List<String> = listOf(
            "192.168.43.1", // Android portable Wi-Fi hotspot default
            "192.168.49.1", // Android Wi-Fi Direct group owner default
            "172.20.10.1", // iPhone / tethering default
            "192.168.137.1", // Windows mobile hotspot default
        )

        /**
         * Pure helper partitioning unique candidate IPv4 addresses into high-priority targets
         * (last saved host, default gateways, common hotspot gateways) and `/24` LAN peers,
         * always excluding this device's own local IP addresses.
         */
        fun partitionCandidateHosts(
            lastSavedHost: String,
            gatewayIps: List<String>,
            localIpv4Addresses: List<String>,
        ): Pair<List<String>, List<String>> {
            val selfSet = localIpv4Addresses.filter { isValidIpv4(it) }.toSet()
            val seen = mutableSetOf<String>()

            val priority = mutableListOf<String>()
            fun addPriority(ip: String) {
                val trimmed = ip.trim()
                if (isValidIpv4(trimmed) && trimmed !in selfSet && seen.add(trimmed)) {
                    priority.add(trimmed)
                }
            }

            if (lastSavedHost.isNotBlank()) addPriority(lastSavedHost)
            gatewayIps.forEach { addPriority(it) }
            COMMON_HOTSPOT_GATEWAYS.forEach { addPriority(it) }

            val subnetPeers = mutableListOf<String>()
            for (localIp in selfSet) {
                val prefix = localIp.substringBeforeLast('.', missingDelimiterValue = "")
                if (prefix.isEmpty()) continue
                // Probe .1 first inside each subnet just in case LinkProperties omitted it
                val dotOne = "$prefix.1"
                if (dotOne !in selfSet && seen.add(dotOne)) {
                    priority.add(dotOne)
                }
                for (hostOctet in 2..254) {
                    val candidate = "$prefix.$hostOctet"
                    if (candidate !in selfSet && seen.add(candidate)) {
                        subnetPeers.add(candidate)
                    }
                }
            }
            return priority to subnetPeers
        }

        fun isValidIpv4(value: String): Boolean {
            val parts = value.split('.')
            if (parts.size != 4) return false
            return parts.all { part ->
                val num = part.toIntOrNull() ?: return false
                num in 0..255 && part == num.toString()
            }
        }
    }
}
