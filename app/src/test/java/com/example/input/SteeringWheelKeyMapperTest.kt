package com.example.input

import android.view.KeyEvent
import com.example.protocol.NightModePreference
import com.example.sensors.VehicleSensorProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SteeringWheelKeyMapperTest {

    @Test
    fun mapsPlayPauseAndHeadsetHookToStandardPlayPause() {
        val mediaPlayPause = SteeringWheelKeyMapper.map(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.ACTION_DOWN)
        assertNotNull(mediaPlayPause)
        assertEquals(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, mediaPlayPause?.wireKeyCode)
        assertEquals(SteeringWheelAction.PLAY_PAUSE, mediaPlayPause?.action)
        assertTrue(mediaPlayPause?.isDown == true)
        assertFalse(mediaPlayPause?.triggerVoiceSession == true)

        val headset = SteeringWheelKeyMapper.map(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN)
        assertNotNull(headset)
        assertEquals(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, headset?.wireKeyCode)
        assertEquals(SteeringWheelAction.PLAY_PAUSE, headset?.action)
    }

    @Test
    fun mapsDedicatedPlayPauseNextAndPreviousKeys() {
        val play = SteeringWheelKeyMapper.map(KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.ACTION_DOWN)
        assertEquals(SteeringWheelAction.PLAY, play?.action)
        assertEquals(KeyEvent.KEYCODE_MEDIA_PLAY, play?.wireKeyCode)

        val pause = SteeringWheelKeyMapper.map(KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.ACTION_DOWN)
        assertEquals(SteeringWheelAction.PAUSE, pause?.action)
        assertEquals(KeyEvent.KEYCODE_MEDIA_PAUSE, pause?.wireKeyCode)

        val next = SteeringWheelKeyMapper.map(KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.ACTION_DOWN)
        assertEquals(SteeringWheelAction.NEXT_TRACK, next?.action)
        assertEquals(KeyEvent.KEYCODE_MEDIA_NEXT, next?.wireKeyCode)

        val prev = SteeringWheelKeyMapper.map(KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.ACTION_UP)
        assertEquals(SteeringWheelAction.PREVIOUS_TRACK, prev?.action)
        assertFalse(prev?.isDown == true)
    }

    @Test
    fun mapsVoiceAssistAndAssistAliasAndTriggersSessionOnDownOnly() {
        val assistDown = SteeringWheelKeyMapper.map(KeyEvent.KEYCODE_ASSIST, KeyEvent.ACTION_DOWN)
        assertNotNull(assistDown)
        assertEquals(KeyEvent.KEYCODE_VOICE_ASSIST, assistDown?.wireKeyCode)
        assertEquals(SteeringWheelAction.VOICE_ASSISTANT, assistDown?.action)
        assertTrue(assistDown?.triggerVoiceSession == true)

        val voiceUp = SteeringWheelKeyMapper.map(KeyEvent.KEYCODE_VOICE_ASSIST, KeyEvent.ACTION_UP)
        assertNotNull(voiceUp)
        assertEquals(SteeringWheelAction.VOICE_ASSISTANT, voiceUp?.action)
        assertFalse(voiceUp?.triggerVoiceSession == true)

        val searchDown = SteeringWheelKeyMapper.map(KeyEvent.KEYCODE_SEARCH, KeyEvent.ACTION_DOWN)
        assertTrue(searchDown?.triggerVoiceSession == true)
    }

    @Test
    fun suppressesRepeatedMediaAndVoicePresses() {
        assertNull(
            SteeringWheelKeyMapper.map(
                keyCode = KeyEvent.KEYCODE_MEDIA_NEXT,
                action = KeyEvent.ACTION_DOWN,
                repeatCount = 1,
            ),
        )
        assertNull(
            SteeringWheelKeyMapper.map(
                keyCode = KeyEvent.KEYCODE_VOICE_ASSIST,
                action = KeyEvent.ACTION_DOWN,
                repeatCount = 2,
            ),
        )
    }

    @Test
    fun leavesVolumeAndUnrelatedKeysUnhandledForSystem() {
        assertNull(SteeringWheelKeyMapper.map(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.ACTION_DOWN))
        assertNull(SteeringWheelKeyMapper.map(KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.ACTION_DOWN))
        assertNull(SteeringWheelKeyMapper.map(KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.ACTION_DOWN))
        assertNull(SteeringWheelKeyMapper.map(KeyEvent.KEYCODE_A, KeyEvent.ACTION_DOWN))
    }

    @Test
    fun nightModeResolutionHonorsManualOverridesAndLuxHysteresis() {
        assertFalse(
            VehicleSensorProvider.resolveNightMode(
                preference = NightModePreference.DAY,
                ambientLux = 0f,
                currentIsNight = true,
                systemIsNight = true,
            ),
        )
        assertTrue(
            VehicleSensorProvider.resolveNightMode(
                preference = NightModePreference.NIGHT,
                ambientLux = 5000f,
                currentIsNight = false,
                systemIsNight = false,
            ),
        )
        // Auto fallback to system night mode when ambient light sensor has no reading
        assertTrue(
            VehicleSensorProvider.resolveNightMode(
                preference = NightModePreference.AUTO,
                ambientLux = null,
                currentIsNight = false,
                systemIsNight = true,
            ),
        )
        // Below 35 lux -> Night
        assertTrue(
            VehicleSensorProvider.resolveNightMode(
                preference = NightModePreference.AUTO,
                ambientLux = 15f,
                currentIsNight = false,
                systemIsNight = false,
            ),
        )
        // Inside hysteresis band (35..65 lux) -> keep previous state to prevent strobing
        assertTrue(
            VehicleSensorProvider.resolveNightMode(
                preference = NightModePreference.AUTO,
                ambientLux = 50f,
                currentIsNight = true,
                systemIsNight = false,
            ),
        )
        assertFalse(
            VehicleSensorProvider.resolveNightMode(
                preference = NightModePreference.AUTO,
                ambientLux = 50f,
                currentIsNight = false,
                systemIsNight = true,
            ),
        )
        // Above 65 lux -> Day
        assertFalse(
            VehicleSensorProvider.resolveNightMode(
                preference = NightModePreference.AUTO,
                ambientLux = 120f,
                currentIsNight = true,
                systemIsNight = true,
            ),
        )
    }
}
