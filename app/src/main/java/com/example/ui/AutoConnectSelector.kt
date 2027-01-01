package com.example.ui

import com.example.usb.UsbDeviceSnapshot
import com.example.wifi.DiscoveredHeadunitServer

/**
 * Simplified, car-friendly connection status phases used by Wi-Fi, USB, and Projection cards.
 */
enum class SimpleConnectionPhase {
    IDLE,
    SEARCHING,
    CONNECTING,
    CONNECTED,
    ERROR,
}

/**
 * Pure priority selection rules for auto-connecting discovered Wi-Fi servers and USB phones:
 * prefers the last successfully connected device/server, otherwise selects the first available.
 */
object AutoConnectSelector {

    fun pickWifiServer(
        servers: List<DiscoveredHeadunitServer>,
        lastHost: String,
        lastPort: Int,
    ): DiscoveredHeadunitServer? {
        if (servers.isEmpty()) return null
        if (lastHost.isNotBlank()) {
            servers.firstOrNull { it.host == lastHost.trim() && it.port == lastPort }?.let { return it }
            servers.firstOrNull { it.host == lastHost.trim() }?.let { return it }
        }
        return servers.first()
    }

    fun pickUsbDevice(
        devices: List<UsbDeviceSnapshot>,
        lastVidPid: String,
    ): UsbDeviceSnapshot? {
        if (devices.isEmpty()) return null
        if (lastVidPid.isNotBlank()) {
            devices.firstOrNull { it.vidPidFormatted.equals(lastVidPid.trim(), ignoreCase = true) }
                ?.let { return it }
        }
        // Prefer an already-switched AOA device if one exists, otherwise the first attached phone.
        return devices.firstOrNull { it.isAoaMode } ?: devices.first()
    }
}
