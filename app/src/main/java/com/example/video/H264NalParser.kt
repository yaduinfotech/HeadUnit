package com.example.video

/**
 * Parses H.264 Annex-B byte streams (`0x000001` and `0x00000001` start codes) into individual
 * NAL units to identify SPS/PPS codec configuration data and IDR keyframes before feeding
 * [android.media.MediaCodec].
 */
object H264NalParser {

    const val NAL_TYPE_NON_IDR_SLICE = 1
    const val NAL_TYPE_IDR_SLICE = 5
    const val NAL_TYPE_SEI = 6
    const val NAL_TYPE_SPS = 7
    const val NAL_TYPE_PPS = 8
    const val NAL_TYPE_AUD = 9

    data class NalUnit(
        val type: Int,
        val startOffset: Int,
        val endOffset: Int,
        val bytes: ByteArray,
    ) {
        val isSps: Boolean get() = type == NAL_TYPE_SPS
        val isPps: Boolean get() = type == NAL_TYPE_PPS
        val isIdr: Boolean get() = type == NAL_TYPE_IDR_SLICE
        val isConfig: Boolean get() = isSps || isPps
    }

    /**
     * Splits an Annex-B H.264 buffer into NAL units (each retaining its leading start code so it
     * can be passed directly as `csd-0`/`csd-1` or `MediaCodec` input data).
     */
    fun extractNalUnits(data: ByteArray): List<NalUnit> {
        if (data.size < 4) return emptyList()

        val starts = mutableListOf<Pair<Int, Int>>() // (startCodeOffset, startCodeLength)
        var i = 0
        while (i <= data.size - 3) {
            if (data[i] == 0.toByte() && data[i + 1] == 0.toByte()) {
                when {
                    i + 3 < data.size && data[i + 2] == 0.toByte() && data[i + 3] == 1.toByte() -> {
                        starts.add(i to 4)
                        i += 4
                        continue
                    }

                    data[i + 2] == 1.toByte() -> {
                        starts.add(i to 3)
                        i += 3
                        continue
                    }
                }
            }
            i++
        }

        if (starts.isEmpty()) return emptyList()

        val units = mutableListOf<NalUnit>()
        for (idx in starts.indices) {
            val (startOffset, startLen) = starts[idx]
            val endOffset = if (idx + 1 < starts.size) starts[idx + 1].first else data.size
            val nalHeaderOffset = startOffset + startLen
            if (nalHeaderOffset >= endOffset) continue
            val nalType = data[nalHeaderOffset].toInt() and 0x1F
            units.add(
                NalUnit(
                    type = nalType,
                    startOffset = startOffset,
                    endOffset = endOffset,
                    bytes = data.copyOfRange(startOffset, endOffset),
                ),
            )
        }
        return units
    }

    fun containsSps(data: ByteArray): Boolean = extractNalUnits(data).any { it.isSps }

    fun containsPps(data: ByteArray): Boolean = extractNalUnits(data).any { it.isPps }

    fun containsIdr(data: ByteArray): Boolean = extractNalUnits(data).any { it.isIdr }

    /**
     * Parses the 8-byte big-endian presentation timestamp prefix used by AAP
     * `MEDIA_WITH_TIMESTAMP (0x0000)` packets and returns `(timestampUs, h264Payload)`.
     */
    fun stripMediaTimestampHeader(payload: ByteArray): Pair<Long, ByteArray> {
        if (payload.size <= 8) return 0L to ByteArray(0)
        var ts = 0L
        for (i in 0 until 8) {
            ts = (ts shl 8) or (payload[i].toLong() and 0xFFL)
        }
        return ts to payload.copyOfRange(8, payload.size)
    }
}
