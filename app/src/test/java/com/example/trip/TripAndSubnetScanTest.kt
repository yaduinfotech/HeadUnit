package com.example.trip

import com.example.ui.HudSpeedUnit
import com.example.wifi.LocalSubnetServerScanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TripAndSubnetScanTest {

    @Test
    fun tripComputerAccumulatesDistanceFiltersJitterAndSpikesAndAutoResets() {
        var now = 1_000L
        val trip = TripComputer(clockMs = { now })

        val start = trip.startNewSession()
        assertTrue(start.isActive)
        assertFalse(start.hasDistanceFix)
        assertEquals(0.0, start.distanceMeters, 0.001)

        // First real GPS fix anchors position
        val s1 = trip.recordLocation(37.7749, -122.4194, accuracyMeters = 8f, timestampMs = now)
        assertTrue(s1.hasDistanceFix)
        assertEquals(0.0, s1.distanceMeters, 0.001)

        // Poor accuracy fix (> 50m) is ignored
        now += 2_000L
        val sBadAcc = trip.recordLocation(37.7800, -122.4194, accuracyMeters = 80f, timestampMs = now)
        assertEquals(0.0, sBadAcc.distanceMeters, 0.001)

        // Tiny stationary jitter (< 3m) is ignored
        now += 2_000L
        val sJitter = trip.recordLocation(37.774905, -122.4194, accuracyMeters = 5f, timestampMs = now)
        assertEquals(0.0, sJitter.distanceMeters, 0.001)

        // Realistic move north (~1,112m in 60s -> ~18.5 m/s)
        now += 56_000L
        val sMove = trip.recordLocation(37.7849, -122.4194, accuracyMeters = 6f, timestampMs = now)
        assertTrue("Expected ~1112m, got ${sMove.distanceMeters}", sMove.distanceMeters in 1_050.0..1_180.0)
        assertEquals(60_000L, sMove.elapsedMillis)
        assertTrue(sMove.averageSpeedMetersPerSec in 17f..20f)

        // Unrealistic GPS multipath spike (> 80 m/s) is ignored
        now += 1_000L
        val sSpike = trip.recordLocation(37.8500, -122.4194, accuracyMeters = 10f, timestampMs = now)
        assertEquals(sMove.distanceMeters, sSpike.distanceMeters, 0.01)

        // Stop preserves final distance & time
        val stopped = trip.stopSession()
        assertFalse(stopped.isActive)
        assertEquals(sMove.distanceMeters, stopped.distanceMeters, 0.01)

        // New session resets automatically
        now += 10_000L
        val reset = trip.startNewSession()
        assertTrue(reset.isActive)
        assertFalse(reset.hasDistanceFix)
        assertEquals(0.0, reset.distanceMeters, 0.001)
        assertEquals(0L, reset.elapsedMillis)
    }

    @Test
    fun tripFormattersHandleUnitsAndElapsedTime() {
        assertEquals("--", TripComputer.formatDistance(500.0, hasDistanceFix = false, unit = HudSpeedUnit.KMH))
        assertEquals("12.4 km", TripComputer.formatDistance(12_400.0, hasDistanceFix = true, unit = HudSpeedUnit.KMH))
        assertEquals("1.0 mi", TripComputer.formatDistance(1_609.344, hasDistanceFix = true, unit = HudSpeedUnit.MPH))

        assertEquals("--", TripComputer.formatAverageSpeed(15f, hasDistanceFix = false, unit = HudSpeedUnit.KMH))
        assertEquals("54 km/h", TripComputer.formatAverageSpeed(15f, hasDistanceFix = true, unit = HudSpeedUnit.KMH))
        assertEquals("33 mph", TripComputer.formatAverageSpeed(15f, hasDistanceFix = true, unit = HudSpeedUnit.MPH))

        assertEquals("00:42", TripComputer.formatElapsed(42_000L))
        assertEquals("13:42", TripComputer.formatElapsed((13 * 60 + 42) * 1_000L))
        assertEquals("1:05:19", TripComputer.formatElapsed((3600 + 5 * 60 + 19) * 1_000L))
    }

    @Test
    fun subnetCandidatePartitioningPrioritizesLastAndGatewayAndExcludesSelf() {
        val (priority, subnet) = LocalSubnetServerScanner.partitionCandidateHosts(
            lastSavedHost = "192.168.1.44",
            gatewayIps = listOf("192.168.1.1"),
            localIpv4Addresses = listOf("192.168.1.20"),
        )

        // Last saved must be probed first, followed immediately by gateway
        assertEquals("192.168.1.44", priority[0])
        assertEquals("192.168.1.1", priority[1])
        assertTrue(priority.contains("192.168.43.1"))

        // Self IP and priority IPs must never be duplicated in subnet list
        assertFalse(priority.contains("192.168.1.20"))
        assertFalse(subnet.contains("192.168.1.20"))
        assertFalse(subnet.contains("192.168.1.44"))
        assertFalse(subnet.contains("192.168.1.1"))
        assertTrue(subnet.contains("192.168.1.2"))
        assertTrue(subnet.contains("192.168.1.254"))
        assertEquals(subnet.size, subnet.distinct().size)
    }

    @Test
    fun isValidIpv4RejectsMalformedAddresses() {
        assertTrue(LocalSubnetServerScanner.isValidIpv4("192.168.43.1"))
        assertFalse(LocalSubnetServerScanner.isValidIpv4("999.168.1.1"))
        assertFalse(LocalSubnetServerScanner.isValidIpv4("fe80::1"))
        assertFalse(LocalSubnetServerScanner.isValidIpv4("192.168.01.1"))
        assertFalse(LocalSubnetServerScanner.isValidIpv4(""))
    }
}
