package com.example.ui

import com.example.usb.UsbDeviceSnapshot
import com.example.wifi.DiscoveredHeadunitServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutoConnectSelectorTest {

    private fun server(name: String, host: String, port: Int) = DiscoveredHeadunitServer(
        serviceName = name,
        serviceType = "_android-auto._tcp.",
        host = host,
        port = port,
    )

    private fun usb(
        id: Int,
        vid: Int,
        pid: Int,
        name: String,
        isAoa: Boolean = false,
    ) = UsbDeviceSnapshot(
        deviceId = id,
        deviceName = "/dev/bus/usb/001/$id",
        vendorId = vid,
        productId = pid,
        vendorLabel = "Google",
        productLabel = name,
        isAoaMode = isAoa,
        hasAdb = false,
        hasAccessoryAudio = false,
        hasPermission = true,
        interfaceCount = 1,
    )

    @Test
    fun pickWifiServer_emptyList_returnsNull() {
        assertNull(AutoConnectSelector.pickWifiServer(emptyList(), "192.168.1.20", 5277))
    }

    @Test
    fun pickWifiServer_prefersExactHostAndPortMatch() {
        val servers = listOf(
            server("First", "192.168.1.10", 5277),
            server("LastHostDiffPort", "192.168.1.20", 5288),
            server("ExactMatch", "192.168.1.20", 5277),
        )
        val picked = AutoConnectSelector.pickWifiServer(servers, " 192.168.1.20 ", 5277)
        assertEquals("ExactMatch", picked?.serviceName)
    }

    @Test
    fun pickWifiServer_fallsBackToHostOnlyMatchWhenPortChanges() {
        val servers = listOf(
            server("First", "192.168.1.10", 5277),
            server("SameHostNewPort", "192.168.1.20", 5299),
        )
        val picked = AutoConnectSelector.pickWifiServer(servers, "192.168.1.20", 5277)
        assertEquals("SameHostNewPort", picked?.serviceName)
    }

    @Test
    fun pickWifiServer_fallsBackToFirstDiscoveredWhenNoSavedMatch() {
        val servers = listOf(
            server("First", "192.168.1.10", 5277),
            server("Second", "192.168.1.11", 5277),
        )
        val picked = AutoConnectSelector.pickWifiServer(servers, "192.168.1.99", 5277)
        assertEquals("First", picked?.serviceName)
    }

    @Test
    fun pickUsbDevice_emptyList_returnsNull() {
        assertNull(AutoConnectSelector.pickUsbDevice(emptyList(), "0x18D1:0x4EE7"))
    }

    @Test
    fun pickUsbDevice_prefersLastVidPidCaseInsensitive() {
        val first = usb(id = 1, vid = 0x18D1, pid = 0x2D01, name = "AOA Phone", isAoa = true)
        val saved = usb(id = 2, vid = 0x04E8, pid = 0x6860, name = "Galaxy", isAoa = false)
        val picked = AutoConnectSelector.pickUsbDevice(
            devices = listOf(first, saved),
            lastVidPid = "0x04e8:0x6860",
        )
        assertEquals(saved.deviceId, picked?.deviceId)
    }

    @Test
    fun pickUsbDevice_prefersAoaDeviceWhenNoSavedMatch() {
        val normal = usb(id = 1, vid = 0x04E8, pid = 0x6860, name = "Galaxy", isAoa = false)
        val aoa = usb(id = 2, vid = 0x18D1, pid = 0x2D01, name = "Pixel AOA", isAoa = true)
        val picked = AutoConnectSelector.pickUsbDevice(
            devices = listOf(normal, aoa),
            lastVidPid = "",
        )
        assertEquals(aoa.deviceId, picked?.deviceId)
    }

    @Test
    fun pickUsbDevice_fallsBackToFirstWhenNoSavedOrAoa() {
        val first = usb(id = 1, vid = 0x04E8, pid = 0x6860, name = "Galaxy", isAoa = false)
        val second = usb(id = 2, vid = 0x18D1, pid = 0x4EE7, name = "Pixel", isAoa = false)
        val picked = AutoConnectSelector.pickUsbDevice(
            devices = listOf(first, second),
            lastVidPid = "0x9999:0x9999",
        )
        assertEquals(first.deviceId, picked?.deviceId)
    }
}
