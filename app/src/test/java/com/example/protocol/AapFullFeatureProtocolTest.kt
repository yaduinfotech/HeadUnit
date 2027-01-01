package com.example.protocol

import android.view.KeyEvent
import com.example.audio.AudioCodecFormat
import com.example.audio.AudioSinkConfig
import com.example.input.ProtoWireReader
import com.example.input.TouchEventSerializer
import com.example.sensors.SensorEventSerializer
import com.example.video.VideoResolution
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AapFullFeatureProtocolTest {

    @Test
    fun serviceDiscovery_reflectsDisabledAudioSinksAndMicAccurately() {
        val cfg = ServiceDiscoveryConfig(
            videoResolution = VideoResolution.FHD_1080P,
            videoDpi = 240,
            videoFps = 30,
            audioSinkConfig = AudioSinkConfig(
                mediaEnabled = true,
                navigationEnabled = false,
                voiceCallEnabled = false,
                codecFormat = AudioCodecFormat.AAC_ADTS,
            ),
            microphoneEnabled = false,
            gpsSensorEnabled = false,
            driverPosition = DriverPosition.RIGHT,
        )

        val enabled = cfg.enabledChannelIds()
        assertTrue(AapChannelId.CONTROL in enabled)
        assertTrue(AapChannelId.SENSOR in enabled)
        assertTrue(AapChannelId.VIDEO in enabled)
        assertTrue(AapChannelId.MEDIA_AUDIO in enabled)
        assertFalse(AapChannelId.GUIDANCE_AUDIO in enabled)
        assertFalse(AapChannelId.SYSTEM_AUDIO in enabled)
        assertFalse(AapChannelId.MICROPHONE in enabled)

        val bytes = AapServiceDiscoveryBuilder.buildServiceDiscoveryResponse(cfg)
        val parsed = ProtoWireReader.parse(bytes)

        val services = parsed[1].orEmpty()
        val advertisedChannelIds = services.mapNotNull { field ->
            field.asSubmessage().readAllFields().firstOrNull { it.number == 1 }?.asInt()
        }.toSet()

        assertEquals(
            setOf(AapChannelId.SENSOR, AapChannelId.VIDEO, AapChannelId.MEDIA_AUDIO, AapChannelId.INPUT),
            advertisedChannelIds,
        )
        // driver_position field 6 == RIGHT (1)
        assertEquals(DriverPosition.RIGHT.wireValue, parsed[6]?.firstOrNull()?.asInt())
        // head_unit_name field 13 == "OpenHeadunit"
        assertEquals("OpenHeadunit", parsed[13]?.firstOrNull()?.asString())
    }

    @Test
    fun keyEventIndication_roundTripsThroughProtoWireReader() {
        val bytes = TouchEventSerializer.serializeKeyEventIndication(
            timestampUs = 123_456L,
            keyCode = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            isDown = true,
            isLongPress = false,
        )
        val root = ProtoWireReader.parse(bytes)
        assertEquals(123_456L, root[1]?.firstOrNull()?.varintValue)

        val keyEvent = root[3]?.firstOrNull()?.asSubmessage()?.readAllFields()?.groupBy { it.number }
        assertNotNull(keyEvent)
        val key = keyEvent?.get(1)?.firstOrNull()?.asSubmessage()?.readAllFields()?.groupBy { it.number }
        assertEquals(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, key?.get(1)?.firstOrNull()?.asInt())
        assertEquals(true, key?.get(2)?.firstOrNull()?.asBoolean())
        assertEquals(false, key?.get(4)?.firstOrNull()?.asBoolean())
    }

    @Test
    fun sensorEventSerializers_encodeNightDrivingAndSpeedCorrectly() {
        val nightParsed = ProtoWireReader.parse(SensorEventSerializer.serializeNightModeEvent(true))
        val nightFlag = nightParsed[10]?.firstOrNull()?.asSubmessage()?.readAllFields()?.firstOrNull { it.number == 1 }?.asBoolean()
        assertEquals(true, nightFlag)

        val speedParsed = ProtoWireReader.parse(SensorEventSerializer.serializeSpeedEvent(12.5f))
        val speedE3 = speedParsed[3]?.firstOrNull()?.asSubmessage()?.readAllFields()?.firstOrNull { it.number == 1 }?.asInt()
        assertEquals(12_500, speedE3)

        val parkedParsed = ProtoWireReader.parse(SensorEventSerializer.serializeDrivingStatusEvent(false))
        val parkedMask = parkedParsed[13]?.firstOrNull()?.asSubmessage()?.readAllFields()?.firstOrNull { it.number == 1 }?.asInt()
        assertEquals(0, parkedMask)

        val movingParsed = ProtoWireReader.parse(SensorEventSerializer.serializeDrivingStatusEvent(true))
        val movingMask = movingParsed[13]?.firstOrNull()?.asSubmessage()?.readAllFields()?.firstOrNull { it.number == 1 }?.asInt()
        assertTrue((movingMask ?: 0) != 0)
    }

    @Test
    fun avSetupAndControlResponses_encodeExpectedFields() {
        val auth = ProtoWireReader.parse(AapServiceDiscoveryBuilder.buildAuthComplete(0))
        assertEquals(0, auth[1]?.firstOrNull()?.asInt())

        val setup = ProtoWireReader.parse(AapServiceDiscoveryBuilder.buildAvSetupResponse(status = 2, maxUnacked = 10, configIndex = 0))
        assertEquals(2, setup[1]?.firstOrNull()?.asInt())
        assertEquals(10, setup[2]?.firstOrNull()?.asInt())
        assertEquals(0, setup[3]?.firstOrNull()?.asInt())

        val voiceStart = ProtoWireReader.parse(AapServiceDiscoveryBuilder.buildVoiceSessionRequest(true))
        assertEquals(1, voiceStart[1]?.firstOrNull()?.asInt())
    }
}
