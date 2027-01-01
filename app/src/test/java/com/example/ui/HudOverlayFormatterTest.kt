package com.example.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HudOverlayFormatterTest {

    @Test
    fun formatSpeedHandlesNoFixAndUnitConversions() {
        assertEquals("--", HudOverlayFormatter.formatSpeed(15f, hasGpsFix = false, unit = HudSpeedUnit.KMH))
        assertEquals("--", HudOverlayFormatter.formatSpeed(15f, hasGpsFix = false, unit = HudSpeedUnit.MPH))

        // 0 m/s
        assertEquals("0", HudOverlayFormatter.formatSpeed(0f, hasGpsFix = true, unit = HudSpeedUnit.KMH))
        assertEquals("0", HudOverlayFormatter.formatSpeed(-2f, hasGpsFix = true, unit = HudSpeedUnit.MPH))

        // 25 m/s = 90 km/h = ~56 mph
        assertEquals("90", HudOverlayFormatter.formatSpeed(25f, hasGpsFix = true, unit = HudSpeedUnit.KMH))
        assertEquals("56", HudOverlayFormatter.formatSpeed(25f, hasGpsFix = true, unit = HudSpeedUnit.MPH))
    }

    @Test
    fun bearingNormalizationAndCardinalDirectionsCoverAllOctants() {
        assertNull(HudOverlayFormatter.normalizeBearing(null))
        assertNull(HudOverlayFormatter.normalizeBearing(Float.NaN))
        assertNull(HudOverlayFormatter.normalizeBearing(Float.POSITIVE_INFINITY))

        assertEquals("—", HudOverlayFormatter.bearingToCardinal(null))
        assertEquals("—°", HudOverlayFormatter.formatBearingDegrees(null))

        assertEquals("N", HudOverlayFormatter.bearingToCardinal(0f))
        assertEquals("N", HudOverlayFormatter.bearingToCardinal(359f))
        assertEquals("N", HudOverlayFormatter.bearingToCardinal(720f))
        assertEquals("NE", HudOverlayFormatter.bearingToCardinal(45f))
        assertEquals("E", HudOverlayFormatter.bearingToCardinal(90f))
        assertEquals("SE", HudOverlayFormatter.bearingToCardinal(135f))
        assertEquals("S", HudOverlayFormatter.bearingToCardinal(180f))
        assertEquals("SW", HudOverlayFormatter.bearingToCardinal(225f))
        assertEquals("W", HudOverlayFormatter.bearingToCardinal(270f))
        assertEquals("NW", HudOverlayFormatter.bearingToCardinal(315f))
        assertEquals("NW", HudOverlayFormatter.bearingToCardinal(-45f))

        assertEquals("000°", HudOverlayFormatter.formatBearingDegrees(359.8f))
        assertEquals("045°", HudOverlayFormatter.formatBearingDegrees(45f))
        assertEquals("270°", HudOverlayFormatter.formatBearingDegrees(-90f))
    }

    @Test
    fun hudSpeedUnitCyclesBetweenKmhAndMph() {
        assertEquals(HudSpeedUnit.MPH, HudSpeedUnit.KMH.next())
        assertEquals(HudSpeedUnit.KMH, HudSpeedUnit.MPH.next())
    }
}
