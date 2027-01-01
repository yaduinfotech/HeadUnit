package com.example.audio

import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Car-friendly 5-band equalizer presets applied directly to the Android Auto Media [android.media.AudioTrack]
 * via Android's platform [android.media.audiofx.Equalizer] effect.
 *
 * Each curve stores normalized gains in `[-1f .. +1f]` anchored at `[60 Hz, 230 Hz, 910 Hz, 3.6 kHz, 14 kHz]`.
 */
enum class EqPreset(
    val label: String,
    val subtitle: String,
    val normalizedCurve: FloatArray,
) {
    FLAT(
        label = "Flat",
        subtitle = "Neutral",
        normalizedCurve = floatArrayOf(0f, 0f, 0f, 0f, 0f),
    ),
    POP(
        label = "Pop",
        subtitle = "Warm & crisp",
        normalizedCurve = floatArrayOf(0.28f, 0.45f, 0.08f, 0.32f, 0.48f),
    ),
    ROCK(
        label = "Rock",
        subtitle = "Punchy bass",
        normalizedCurve = floatArrayOf(0.72f, 0.38f, -0.22f, 0.45f, 0.68f),
    ),
    TALK(
        label = "Talk",
        subtitle = "Clear voice",
        normalizedCurve = floatArrayOf(-0.45f, -0.15f, 0.62f, 0.72f, 0.15f),
    ),
    ;

    companion object {
        val ANCHOR_FREQUENCIES_HZ = floatArrayOf(60f, 230f, 910f, 3_600f, 14_000f)

        /**
         * Maps a preset's normalized 5-point contour onto an arbitrary hardware/software
         * `Equalizer` center-frequency list (log-frequency interpolation) and clamps to `[minMb, maxMb]`.
         */
        fun computeBandLevelsMb(
            preset: EqPreset,
            bandCenterFreqHz: IntArray,
            minMb: Short,
            maxMb: Short,
        ): ShortArray {
            if (bandCenterFreqHz.isEmpty()) return ShortArray(0)
            val minLevel = minMb.toInt()
            val maxLevel = maxMb.toInt()
            val maxPos = maxLevel.coerceAtLeast(0)
            val maxNeg = (-minLevel).coerceAtLeast(0)

            return ShortArray(bandCenterFreqHz.size) { index ->
                val freq = bandCenterFreqHz[index].toFloat().coerceAtLeast(20f)
                val normalized = interpolateCurve(freq, preset.normalizedCurve)
                val rawMb = if (normalized >= 0f) {
                    (normalized * maxPos).roundToInt()
                } else {
                    (normalized * maxNeg).roundToInt()
                }
                rawMb.coerceIn(minLevel, maxLevel).toShort()
            }
        }

        private fun interpolateCurve(freqHz: Float, curve: FloatArray): Float {
            if (freqHz <= ANCHOR_FREQUENCIES_HZ.first()) return curve.first()
            if (freqHz >= ANCHOR_FREQUENCIES_HZ.last()) return curve.last()

            val logFreq = ln(freqHz)
            for (i in 0 until ANCHOR_FREQUENCIES_HZ.lastIndex) {
                val f0 = ANCHOR_FREQUENCIES_HZ[i]
                val f1 = ANCHOR_FREQUENCIES_HZ[i + 1]
                if (freqHz in f0..f1) {
                    val t = (logFreq - ln(f0)) / (ln(f1) - ln(f0))
                    return curve[i] + (curve[i + 1] - curve[i]) * t
                }
            }
            return 0f
        }
    }
}
