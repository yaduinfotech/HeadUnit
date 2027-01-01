package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import com.example.protocol.AapChannelId

enum class AudioSinkType(
    val channelId: Int,
    val label: String,
    val shortLabel: String,
    val description: String,
    val defaultSampleRateHz: Int,
    val defaultChannelCount: Int,
    val audioUsage: Int,
    val contentType: Int,
) {
    MEDIA(
        channelId = AapChannelId.MEDIA_AUDIO,
        label = "Media Audio",
        shortLabel = "MEDIA",
        description = "Music & media stream (USAGE_MEDIA). Disable for Bluetooth A2DP.",
        defaultSampleRateHz = 48_000,
        defaultChannelCount = 2,
        audioUsage = AudioAttributes.USAGE_MEDIA,
        contentType = AudioAttributes.CONTENT_TYPE_MUSIC,
    ),
    NAVIGATION(
        channelId = AapChannelId.GUIDANCE_AUDIO,
        label = "Navigation / TTS",
        shortLabel = "NAV",
        description = "Turn-by-turn voice prompts (USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).",
        defaultSampleRateHz = 16_000,
        defaultChannelCount = 1,
        audioUsage = AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE,
        contentType = AudioAttributes.CONTENT_TYPE_SPEECH,
    ),
    VOICE_CALL(
        channelId = AapChannelId.SYSTEM_AUDIO,
        label = "Phone Call / System",
        shortLabel = "CALL",
        description = "Call & system alerts (USAGE_VOICE_COMMUNICATION). Disable for BT HFP.",
        defaultSampleRateHz = 16_000,
        defaultChannelCount = 1,
        audioUsage = AudioAttributes.USAGE_VOICE_COMMUNICATION,
        contentType = AudioAttributes.CONTENT_TYPE_SPEECH,
    ),
    ;

    val channelMask: Int
        get() = if (defaultChannelCount >= 2) {
            AudioFormat.CHANNEL_OUT_STEREO
        } else {
            AudioFormat.CHANNEL_OUT_MONO
        }

    companion object {
        fun fromChannelId(channelId: Int): AudioSinkType? =
            entries.firstOrNull { it.channelId == channelId }
    }
}

enum class AudioCodecFormat(val label: String) {
    AUTO("Auto (PCM / AAC)"),
    PCM_16BIT("PCM 16-bit LE"),
    AAC_ADTS("AAC (MediaCodec)"),
}

data class AudioSinkConfig(
    val mediaEnabled: Boolean = true,
    val navigationEnabled: Boolean = true,
    val voiceCallEnabled: Boolean = false,
    val codecFormat: AudioCodecFormat = AudioCodecFormat.AUTO,
) {
    fun isEnabled(type: AudioSinkType): Boolean = when (type) {
        AudioSinkType.MEDIA -> mediaEnabled
        AudioSinkType.NAVIGATION -> navigationEnabled
        AudioSinkType.VOICE_CALL -> voiceCallEnabled
    }
}

data class AudioChannelTelemetry(
    val sinkType: AudioSinkType,
    val enabled: Boolean = true,
    val activeCodec: String = "STANDBY",
    val sampleRateHz: Int = sinkType.defaultSampleRateHz,
    val channelCount: Int = sinkType.defaultChannelCount,
    val packetsReceived: Long = 0L,
    val bytesPlayed: Long = 0L,
    val underrunCount: Int = 0,
    val isTrackInitialized: Boolean = false,
)

object AapAudioFormatDetector {
    /**
     * Checks whether a raw audio payload begins with a valid 12-bit AAC ADTS syncword (`0xFFF`).
     */
    fun isAdtsAacFrame(data: ByteArray): Boolean {
        if (data.size < 7) return false
        val b0 = data[0].toInt() and 0xFF
        val b1 = data[1].toInt() and 0xFF
        val hasSyncword = b0 == 0xFF && (b1 and 0xF0) == 0xF0
        val layerIsZero = (b1 and 0x06) == 0x00
        return hasSyncword && layerIsZero
    }

    /**
     * Extracts the 7-byte ADTS frame length or returns 0 if header is invalid.
     */
    fun parseAdtsFrameLength(data: ByteArray): Int {
        if (!isAdtsAacFrame(data)) return 0
        val b3 = data[3].toInt() and 0xFF
        val b4 = data[4].toInt() and 0xFF
        val b5 = data[5].toInt() and 0xFF
        return ((b3 and 0x03) shl 11) or (b4 shl 3) or ((b5 and 0xE0) ushr 5)
    }

    /**
     * Strips optional 8-byte big-endian presentation timestamp prefix used by
     * `MEDIA_WITH_TIMESTAMP (0x0000)`.
     */
    fun extractAudioPayload(messageId: Int, payload: ByteArray): ByteArray {
        return if (messageId == 0x0000) {
            if (payload.size <= 8) ByteArray(0) else payload.copyOfRange(8, payload.size)
        } else {
            payload
        }
    }
}
