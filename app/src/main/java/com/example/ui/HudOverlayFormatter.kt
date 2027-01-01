package com.example.ui

import kotlin.math.roundToInt

enum class HudSpeedUnit(
    val label: String,
    val factorFromMs: Float,
) {
    KMH(label = "km/h", factorFromMs = 3.6f),
    MPH(label = "mph", factorFromMs = 2.2369363f),
    ;

    fun next(): HudSpeedUnit = when (this) {
        KMH -> MPH
        MPH -> KMH
    }
}

/**
 * Pure formatting and compass-math helpers for the transparent floating HUD overlay.
 */
object HudOverlayFormatter {

    private val CARDINALS = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")

    fun normalizeBearing(bearingDeg: Float?): Float? {
        if (bearingDeg == null || bearingDeg.isNaN() || bearingDeg.isInfinite()) return null
        return ((bearingDeg % 360f) + 360f) % 360f
    }

    fun bearingToCardinal(bearingDeg: Float?): String {
        val normalized = normalizeBearing(bearingDeg) ?: return "—"
        val index = (((normalized + 22.5f) % 360f) / 45f).toInt().coerceIn(0, CARDINALS.lastIndex)
        return CARDINALS[index]
    }

    fun formatBearingDegrees(bearingDeg: Float?): String {
        val normalized = normalizeBearing(bearingDeg) ?: return "—°"
        val deg = normalized.roundToInt() % 360
        return "%03d°".format(deg)
    }

    fun formatSpeed(
        speedMetersPerSec: Float,
        hasGpsFix: Boolean,
        unit: HudSpeedUnit,
    ): String {
        if (!hasGpsFix) return "--"
        val converted = (speedMetersPerSec.coerceAtLeast(0f) * unit.factorFromMs).roundToInt()
        return converted.toString()
    }
}
