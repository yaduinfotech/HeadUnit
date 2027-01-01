package com.example.trip

import com.example.ui.HudSpeedUnit
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class TripSnapshot(
    val isActive: Boolean = false,
    val distanceMeters: Double = 0.0,
    val elapsedMillis: Long = 0L,
    val averageSpeedMetersPerSec: Float = 0f,
    val hasDistanceFix: Boolean = false,
)

/**
 * Pure, testable per-session GPS trip computer tracking journey distance,
 * average driving speed, and elapsed drive time.
 *
 * Uses Haversine great-circle distance between real GPS fixes with anti-jitter
 * filtering (rejecting poor accuracy, tiny stationary drift, and impossible spikes).
 */
class TripComputer(
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private var sessionStartMs: Long = 0L
    private var isActive: Boolean = false
    private var distanceMeters: Double = 0.0
    private var elapsedMillis: Long = 0L
    private var hasDistanceFix: Boolean = false

    private var lastLatDeg: Double? = null
    private var lastLonDeg: Double? = null
    private var lastFixTimeMs: Long = 0L

    fun startNewSession(): TripSnapshot {
        sessionStartMs = clockMs()
        isActive = true
        distanceMeters = 0.0
        elapsedMillis = 0L
        hasDistanceFix = false
        lastLatDeg = null
        lastLonDeg = null
        lastFixTimeMs = 0L
        return snapshot()
    }

    fun stopSession(): TripSnapshot {
        if (isActive) {
            elapsedMillis = (clockMs() - sessionStartMs).coerceAtLeast(0L)
            isActive = false
        }
        return snapshot()
    }

    fun tick(): TripSnapshot {
        if (isActive) {
            elapsedMillis = (clockMs() - sessionStartMs).coerceAtLeast(0L)
        }
        return snapshot()
    }

    fun recordLocation(
        latitudeDeg: Double?,
        longitudeDeg: Double?,
        accuracyMeters: Float?,
        timestampMs: Long = clockMs(),
    ): TripSnapshot {
        if (!isActive || latitudeDeg == null || longitudeDeg == null) {
            return tick()
        }
        elapsedMillis = (clockMs() - sessionStartMs).coerceAtLeast(0L)
        if (accuracyMeters != null && accuracyMeters > MAX_ACCURACY_METERS) {
            return snapshot()
        }

        val prevLat = lastLatDeg
        val prevLon = lastLonDeg
        if (prevLat == null || prevLon == null) {
            lastLatDeg = latitudeDeg
            lastLonDeg = longitudeDeg
            lastFixTimeMs = timestampMs
            hasDistanceFix = true
            return snapshot()
        }

        val deltaMeters = haversineMeters(prevLat, prevLon, latitudeDeg, longitudeDeg)
        if (deltaMeters < MIN_MOVE_METERS) {
            // Ignore stationary GPS drift without updating anchor so slow creeps still accumulate.
            return snapshot()
        }

        val dtSec = ((timestampMs - lastFixTimeMs).coerceAtLeast(1L)) / 1_000.0
        val impliedSpeedMs = deltaMeters / dtSec
        if (impliedSpeedMs > MAX_REASONABLE_SPEED_MS) {
            // Reject unrealistic GPS multipath spike.
            return snapshot()
        }

        distanceMeters += deltaMeters
        hasDistanceFix = true
        lastLatDeg = latitudeDeg
        lastLonDeg = longitudeDeg
        lastFixTimeMs = timestampMs
        return snapshot()
    }

    fun snapshot(): TripSnapshot {
        val avgSpeedMs = if (elapsedMillis >= 1_000L && hasDistanceFix) {
            (distanceMeters / (elapsedMillis / 1_000.0)).toFloat().coerceAtLeast(0f)
        } else {
            0f
        }
        return TripSnapshot(
            isActive = isActive,
            distanceMeters = distanceMeters,
            elapsedMillis = elapsedMillis,
            averageSpeedMetersPerSec = avgSpeedMs,
            hasDistanceFix = hasDistanceFix,
        )
    }

    companion object {
        const val MIN_MOVE_METERS = 3.0
        const val MAX_ACCURACY_METERS = 50f
        const val MAX_REASONABLE_SPEED_MS = 80.0 // ~288 km/h
        private const val EARTH_RADIUS_METERS = 6_371_000.0
        private const val METERS_PER_MILE = 1_609.344

        fun haversineMeters(
            lat1Deg: Double,
            lon1Deg: Double,
            lat2Deg: Double,
            lon2Deg: Double,
        ): Double {
            val dLat = Math.toRadians(lat2Deg - lat1Deg)
            val dLon = Math.toRadians(lon2Deg - lon1Deg)
            val rLat1 = Math.toRadians(lat1Deg)
            val rLat2 = Math.toRadians(lat2Deg)
            val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(rLat1) * cos(rLat2) * sin(dLon / 2) * sin(dLon / 2)
            val c = 2 * atan2(sqrt(a), sqrt(1 - a))
            return EARTH_RADIUS_METERS * c
        }

        fun formatDistance(
            distanceMeters: Double,
            hasDistanceFix: Boolean,
            unit: HudSpeedUnit,
        ): String {
            if (!hasDistanceFix) return "--"
            return when (unit) {
                HudSpeedUnit.KMH -> "%.1f km".format(distanceMeters / 1_000.0)
                HudSpeedUnit.MPH -> "%.1f mi".format(distanceMeters / METERS_PER_MILE)
            }
        }

        fun formatAverageSpeed(
            avgSpeedMetersPerSec: Float,
            hasDistanceFix: Boolean,
            unit: HudSpeedUnit,
        ): String {
            if (!hasDistanceFix) return "--"
            val converted = (avgSpeedMetersPerSec.coerceAtLeast(0f) * unit.factorFromMs).toInt()
            return "$converted ${unit.label}"
        }

        fun formatElapsed(elapsedMillis: Long): String {
            val totalSec = (elapsedMillis.coerceAtLeast(0L)) / 1_000L
            val hours = totalSec / 3_600L
            val minutes = (totalSec % 3_600L) / 60L
            val seconds = totalSec % 60L
            return if (hours > 0L) {
                "%d:%02d:%02d".format(hours, minutes, seconds)
            } else {
                "%02d:%02d".format(minutes, seconds)
            }
        }
    }
}
