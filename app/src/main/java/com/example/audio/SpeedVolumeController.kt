package com.example.audio

import kotlin.math.roundToInt

/**
 * Car-friendly sensitivity levels for GPS speed-sensitive volume control (SVC).
 *
 * Because Android's [android.media.AudioTrack.setVolume] caps at `1.0f`, each active level
 * establishes a quiet-cabin baseline gain at city/stop speeds (<= 20 km/h) and smoothly ramps
 * up to `1.0f` at highway speed (>= 110 km/h).
 */
enum class SpeedVolumeLevel(
    val label: String,
    val baseGain: Float,
) {
    OFF(label = "Off", baseGain = 1.00f),
    LOW(label = "Low", baseGain = 0.80f),
    MEDIUM(label = "Medium", baseGain = 0.68f),
    HIGH(label = "High", baseGain = 0.55f),
    ;

    val isEnabled: Boolean get() = this != OFF
}

/**
 * Pure, testable speed-sensitive volume calculator with exponential moving average (EMA)
 * smoothing so GPS jitter does not pump or flutter audio volume while driving.
 */
class SpeedVolumeController(
    private val smoothingAlpha: Float = DEFAULT_SMOOTHING_ALPHA,
) {
    private var smoothedSpeedKmh: Float = 0f
    private var hasSample: Boolean = false

    fun reset() {
        smoothedSpeedKmh = 0f
        hasSample = false
    }

    /**
     * Feeds a raw GPS speed sample (m/s) and returns the smoothed gain in `[baseGain .. 1.0f]`.
     * When [level] is [SpeedVolumeLevel.OFF] or [hasGpsFix] is `false`, returns `1.0f`.
     */
    fun updateAndComputeGain(
        level: SpeedVolumeLevel,
        rawSpeedMetersPerSec: Float,
        hasGpsFix: Boolean,
    ): Float {
        if (!level.isEnabled) {
            return 1.0f
        }
        if (!hasGpsFix) {
            return 1.0f
        }
        val rawKmh = (rawSpeedMetersPerSec.coerceAtLeast(0f) * MS_TO_KMH)
        smoothedSpeedKmh = if (!hasSample) {
            hasSample = true
            rawKmh
        } else {
            smoothedSpeedKmh + smoothingAlpha * (rawKmh - smoothedSpeedKmh)
        }
        return computeTargetGain(level, smoothedSpeedKmh)
    }

    fun currentSmoothedSpeedKmh(): Float = if (hasSample) smoothedSpeedKmh else 0f

    companion object {
        const val MIN_SPEED_KMH = 20f
        const val MAX_SPEED_KMH = 110f
        const val MS_TO_KMH = 3.6f
        const val DEFAULT_SMOOTHING_ALPHA = 0.30f

        /**
         * Linear ramp between [MIN_SPEED_KMH] (`level.baseGain`) and [MAX_SPEED_KMH] (`1.0f`).
         */
        fun computeTargetGain(level: SpeedVolumeLevel, speedKmh: Float): Float {
            if (!level.isEnabled) return 1.0f
            val clamped = speedKmh.coerceIn(MIN_SPEED_KMH, MAX_SPEED_KMH)
            val fraction = (clamped - MIN_SPEED_KMH) / (MAX_SPEED_KMH - MIN_SPEED_KMH)
            return (level.baseGain + (1.0f - level.baseGain) * fraction).coerceIn(level.baseGain, 1.0f)
        }

        /**
         * Safety-first combination: reverse camera ducking (`0.25f`) always overrides SVC gain.
         */
        fun combineWithDucking(speedGain: Float, isDucked: Boolean, duckGain: Float = MultiChannelAudioHandler.DUCK_VOLUME_GAIN): Float {
            val safeSpeed = speedGain.coerceIn(0f, 1f)
            return if (isDucked) minOf(safeSpeed, duckGain.coerceIn(0f, 1f)) else safeSpeed
        }

        fun formatStatusLabel(
            level: SpeedVolumeLevel,
            permissionGranted: Boolean,
            hasGpsFix: Boolean,
            speedKmh: Float,
            gain: Float,
        ): String {
            if (!level.isEnabled) return "Fixed volume (100%)"
            if (!permissionGranted) return "Allow location permission"
            if (!hasGpsFix) return "Waiting for GPS fix"
            val pct = (gain * 100f).roundToInt().coerceIn(0, 100)
            return if (speedKmh < 3f) {
                "Stopped • $pct% volume"
            } else {
                "${speedKmh.roundToInt()} km/h • $pct% volume"
            }
        }
    }
}
