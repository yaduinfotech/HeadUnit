package com.example.bluetooth

import android.Manifest
import android.os.Build
import com.example.input.ProtoWireReader
import com.example.wifi.HotspotCredentials
import com.example.wifi.HotspotServerManager
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream

class WirelessAndHotspotTest {

    @Test
    fun rfcommCodec_encodeAndReadFrame_roundTrips() {
        val payload = byteArrayOf(0x0A, 0x05, 0x31, 0x2E, 0x32, 0x2E, 0x33)
        val wire = AaWirelessRfcommCodec.encodeFrame(
            messageId = AaWirelessRfcommCodec.MSG_WIFI_START_REQUEST,
            payload = payload,
        )

        val decoded = AaWirelessRfcommCodec.readFrame(ByteArrayInputStream(wire))
        requireNotNull(decoded)
        assertEquals(AaWirelessRfcommCodec.MSG_WIFI_START_REQUEST, decoded.messageId)
        assertArrayEquals(payload, decoded.payload)
    }

    @Test
    fun rfcommCodec_readFrame_returnsNullOnTruncatedStream() {
        val partial = byteArrayOf(0x00, 0x04, 0x00, 0x01, 0x0A)
        assertNull(AaWirelessRfcommCodec.readFrame(ByteArrayInputStream(partial)))
    }

    @Test
    fun rfcommCodec_buildWifiStartRequest_encodesIpAndPort() {
        val bytes = AaWirelessRfcommCodec.buildWifiStartRequest(
            ipAddress = "192.168.43.1",
            port = 5277,
        )
        val fields = ProtoWireReader.parse(bytes)
        assertEquals("192.168.43.1", fields[1]?.firstOrNull()?.asString())
        assertEquals(5277, fields[2]?.firstOrNull()?.asInt())
    }

    @Test
    fun rfcommCodec_buildWifiInfoResponse_encodesHotspotCredentials() {
        val creds = HotspotCredentials(
            ssid = "OpenHeadunit-AP",
            passphrase = "secret-password",
            hostIp = "192.168.43.1",
            port = 5277,
            bssid = "02:11:22:33:44:55",
        )
        val bytes = AaWirelessRfcommCodec.buildWifiInfoResponse(creds)
        val fields = ProtoWireReader.parse(bytes)
        assertEquals("OpenHeadunit-AP", fields[1]?.firstOrNull()?.asString())
        assertEquals("secret-password", fields[2]?.firstOrNull()?.asString())
        assertEquals("02:11:22:33:44:55", fields[3]?.firstOrNull()?.asString())
        assertEquals(AaWirelessRfcommCodec.SECURITY_MODE_WPA2_PERSONAL, fields[4]?.firstOrNull()?.asInt())
        assertEquals(AaWirelessRfcommCodec.AP_TYPE_DYNAMIC, fields[5]?.firstOrNull()?.asInt())
    }

    @Test
    fun rfcommCodec_parseWifiConnectStatus_readsStatusFieldOrZero() {
        val okBytes = byteArrayOf(0x08, 0x00)
        val errBytes = byteArrayOf(0x08, 0x02)
        assertEquals(0, AaWirelessRfcommCodec.parseWifiConnectStatus(okBytes))
        assertEquals(2, AaWirelessRfcommCodec.parseWifiConnectStatus(errBytes))
        assertEquals(0, AaWirelessRfcommCodec.parseWifiConnectStatus(ByteArray(0)))
    }

    @Test
    fun rfcommCodec_buildWifiVersionResponse_encodesMajorAndMinor() {
        val bytes = AaWirelessRfcommCodec.buildWifiVersionResponse(major = 1, minor = 0)
        val fields = ProtoWireReader.parse(bytes)
        assertEquals(1, fields[1]?.firstOrNull()?.asInt())
        assertEquals(0, fields[2]?.firstOrNull()?.asInt())
    }

    @Test
    fun hotspotIpv4_prefersApInterfacesThenWlanThenFallback() {
        assertEquals(
            "192.168.49.1",
            HotspotServerManager.resolveHotspotIpv4(
                listOf("rmnet0" to "10.0.0.2", "wlan0" to "192.168.1.55", "ap0" to "192.168.49.1"),
            ),
        )
        assertEquals(
            "192.168.137.1",
            HotspotServerManager.resolveHotspotIpv4(
                listOf("eth0" to "10.1.1.5", "swlan0" to "192.168.137.1"),
            ),
        )
        assertEquals(
            "192.168.1.55",
            HotspotServerManager.resolveHotspotIpv4(
                listOf("eth0" to "10.1.1.5", "wlan0" to "192.168.1.55"),
            ),
        )
        assertEquals(
            HotspotServerManager.DEFAULT_HOTSPOT_IP,
            HotspotServerManager.resolveHotspotIpv4(emptyList()),
        )
    }

    @Test
    fun hotspotPermissions_matchSdkLevel() {
        assertArrayEquals(
            arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES),
            HotspotServerManager.requiredHotspotPermissions(Build.VERSION_CODES.TIRAMISU),
        )
        assertArrayEquals(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION),
            HotspotServerManager.requiredHotspotPermissions(Build.VERSION_CODES.R),
        )
    }
}
