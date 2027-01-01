package com.example.audio

import com.example.protocol.AapChannelId
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioAndSettingsTest {

    @Test
    fun audioSinkType_mapsAllThreeChannelsAndAttributes() {
        assertEquals(AudioSinkType.MEDIA, AudioSinkType.fromChannelId(AapChannelId.MEDIA_AUDIO))
        assertEquals(AudioSinkType.NAVIGATION, AudioSinkType.fromChannelId(AapChannelId.GUIDANCE_AUDIO))
        assertEquals(AudioSinkType.VOICE_CALL, AudioSinkType.fromChannelId(AapChannelId.SYSTEM_AUDIO))
        assertEquals(null, AudioSinkType.fromChannelId(AapChannelId.VIDEO))
    }

    @Test
    fun adtsDetector_recognizesValidAacSyncwordAndLength() {
        // 7-byte ADTS header with syncword 0xFFF, layer 00, frame_length = 256 (0x0100)
        // Bits: b3[1:0] = 00, b4 = 0x20 (32<<3 = 256), b5[7:5] = 000
        val adts = byteArrayOf(
            0xFF.toByte(),
            0xF1.toByte(),
            0x50.toByte(),
            0x80.toByte(),
            0x20.toByte(),
            0x1F.toByte(),
            0xFC.toByte(),
        )
        assertTrue(AapAudioFormatDetector.isAdtsAacFrame(adts))
        assertEquals(256, AapAudioFormatDetector.parseAdtsFrameLength(adts))

        val pcm = byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08)
        assertFalse(AapAudioFormatDetector.isAdtsAacFrame(pcm))
        assertEquals(0, AapAudioFormatDetector.parseAdtsFrameLength(pcm))
    }

    @Test
    fun extractAudioPayload_stripsTimestampHeaderWhenMessageIdZero() {
        val raw = byteArrayOf(0, 0, 0, 0, 0, 0, 0, 42, 0x11, 0x22, 0x33)
        assertArrayEquals(
            byteArrayOf(0x11, 0x22, 0x33),
            AapAudioFormatDetector.extractAudioPayload(0x0000, raw),
        )
        assertArrayEquals(
            raw,
            AapAudioFormatDetector.extractAudioPayload(0x0001, raw),
        )
    }

    @Test
    fun audioSinkConfig_defaultsToBluetoothPassThroughForCalls() {
        val defaults = AudioSinkConfig()
        assertTrue(defaults.isEnabled(AudioSinkType.MEDIA))
        assertTrue(defaults.isEnabled(AudioSinkType.NAVIGATION))
        assertFalse(defaults.isEnabled(AudioSinkType.VOICE_CALL))
    }
}
