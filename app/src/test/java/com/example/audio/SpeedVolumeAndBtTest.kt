package com.example.audio

import android.bluetooth.BluetoothProfile
import com.example.bluetooth.BluetoothHfpTriggerPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedVolumeAndBtTest {

    @Test
    fun offLevelAlwaysReturnsFullGainRegardlessOfSpeed() {
        assertEquals(1.0f, SpeedVolumeController.computeTargetGain(SpeedVolumeLevel.OFF, 0f), 0.001f)
        assertEquals(1.0f, SpeedVolumeController.computeTargetGain(SpeedVolumeLevel.OFF, 65f), 0.001f)
        assertEquals(1.0f, SpeedVolumeController.computeTargetGain(SpeedVolumeLevel.OFF, 140f), 0.001f)
    }

    @Test
    fun activeLevelsClampBelowMinSpeedRampAtMidpointAndClampAboveMaxSpeed() {
        // Low: 0.80 -> 1.00
        assertEquals(0.80f, SpeedVolumeController.computeTargetGain(SpeedVolumeLevel.LOW, 0f), 0.001f)
        assertEquals(0.80f, SpeedVolumeController.computeTargetGain(SpeedVolumeLevel.LOW, 20f), 0.001f)
        assertEquals(0.90f, SpeedVolumeController.computeTargetGain(SpeedVolumeLevel.LOW, 65f), 0.001f)
        assertEquals(1.00f, SpeedVolumeController.computeTargetGain(SpeedVolumeLevel.LOW, 110f), 0.001f)
        assertEquals(1.00f, SpeedVolumeController.computeTargetGain(SpeedVolumeLevel.LOW, 150f), 0.001f)

        // Medium: 0.68 -> 1.00
        assertEquals(0.68f, SpeedVolumeController.computeTargetGain(SpeedVolumeLevel.MEDIUM, 10f), 0.001f)
        assertEquals(0.84f, SpeedVolumeController.computeTargetGain(SpeedVolumeLevel.MEDIUM, 65f), 0.001f)
        assertEquals(1.00f, SpeedVolumeController.computeTargetGain(SpeedVolumeLevel.MEDIUM, 120f), 0.001f)

        // High: 0.55 -> 1.00
        assertEquals(0.55f, SpeedVolumeController.computeTargetGain(SpeedVolumeLevel.HIGH, 0f), 0.001f)
        assertEquals(0.775f, SpeedVolumeController.computeTargetGain(SpeedVolumeLevel.HIGH, 65f), 0.001f)
        assertEquals(1.00f, SpeedVolumeController.computeTargetGain(SpeedVolumeLevel.HIGH, 110f), 0.001f)
    }

    @Test
    fun controllerSmoothsSpeedChangesAndFallsBackWithoutGpsFix() {
        val controller = SpeedVolumeController(smoothingAlpha = 0.5f)
        assertEquals(1.0f, controller.updateAndComputeGain(SpeedVolumeLevel.HIGH, 20f, hasGpsFix = false), 0.001f)

        // First real sample initializes EMA at 0 km/h
        val g1 = controller.updateAndComputeGain(SpeedVolumeLevel.HIGH, 0f, hasGpsFix = true)
        assertEquals(0.55f, g1, 0.001f)

        // Jump to 30.56 m/s (~110 km/h): EMA midpoint should be ~55 km/h (between 0.55 and 1.00)
        val g2 = controller.updateAndComputeGain(SpeedVolumeLevel.HIGH, 110f / 3.6f, hasGpsFix = true)
        assertTrue("Expected smoothed gain between 0.65 and 0.80, got $g2", g2 in 0.65f..0.80f)

        // Reset clears smoothing
        controller.reset()
        assertEquals(0f, controller.currentSmoothedSpeedKmh(), 0.001f)
    }

    @Test
    fun reverseDuckingAlwaysOverridesSpeedVolumeGain() {
        assertEquals(0.25f, SpeedVolumeController.combineWithDucking(speedGain = 0.92f, isDucked = true), 0.001f)
        assertEquals(0.25f, SpeedVolumeController.combineWithDucking(speedGain = 0.68f, isDucked = true), 0.001f)
        assertEquals(0.92f, SpeedVolumeController.combineWithDucking(speedGain = 0.92f, isDucked = false), 0.001f)
        assertEquals(0.15f, SpeedVolumeController.combineWithDucking(speedGain = 0.15f, isDucked = true), 0.001f)
    }

    @Test
    fun formatStatusLabelCoversHonestStates() {
        assertEquals(
            "Fixed volume (100%)",
            SpeedVolumeController.formatStatusLabel(SpeedVolumeLevel.OFF, false, false, 0f, 1f),
        )
        assertEquals(
            "Allow location permission",
            SpeedVolumeController.formatStatusLabel(SpeedVolumeLevel.MEDIUM, false, false, 0f, 1f),
        )
        assertEquals(
            "Waiting for GPS fix",
            SpeedVolumeController.formatStatusLabel(SpeedVolumeLevel.MEDIUM, true, false, 0f, 1f),
        )
        assertEquals(
            "Stopped • 68% volume",
            SpeedVolumeController.formatStatusLabel(SpeedVolumeLevel.MEDIUM, true, true, 0f, 0.68f),
        )
        assertEquals(
            "90 km/h • 93% volume",
            SpeedVolumeController.formatStatusLabel(SpeedVolumeLevel.MEDIUM, true, true, 90f, 0.93f),
        )
    }

    @Test
    fun bluetoothHfpTriggerPolicyEnforcesTransitionsCooldownAndBusyGuard() {
        val t0 = 100_000L
        assertTrue(
            BluetoothHfpTriggerPolicy.shouldTriggerAutoWifi(
                newState = BluetoothProfile.STATE_CONNECTED,
                previousState = BluetoothProfile.STATE_DISCONNECTED,
                nowMs = t0,
                lastTriggerMs = 0L,
                isSessionAlreadyActiveOrConnecting = false,
            ),
        )
        // Duplicate STATE_CONNECTED should not re-trigger
        assertFalse(
            BluetoothHfpTriggerPolicy.shouldTriggerAutoWifi(
                newState = BluetoothProfile.STATE_CONNECTED,
                previousState = BluetoothProfile.STATE_CONNECTED,
                nowMs = t0 + 30_000L,
                lastTriggerMs = 0L,
                isSessionAlreadyActiveOrConnecting = false,
            ),
        )
        // Disconnected ignored
        assertFalse(
            BluetoothHfpTriggerPolicy.shouldTriggerAutoWifi(
                newState = BluetoothProfile.STATE_DISCONNECTED,
                previousState = BluetoothProfile.STATE_CONNECTED,
                nowMs = t0 + 30_000L,
                lastTriggerMs = 0L,
                isSessionAlreadyActiveOrConnecting = false,
            ),
        )
        // Active projection skipped
        assertFalse(
            BluetoothHfpTriggerPolicy.shouldTriggerAutoWifi(
                newState = BluetoothProfile.STATE_CONNECTED,
                previousState = BluetoothProfile.STATE_DISCONNECTED,
                nowMs = t0 + 30_000L,
                lastTriggerMs = 0L,
                isSessionAlreadyActiveOrConnecting = true,
            ),
        )
        // Within cooldown window skipped
        assertFalse(
            BluetoothHfpTriggerPolicy.shouldTriggerAutoWifi(
                newState = BluetoothProfile.STATE_CONNECTED,
                previousState = BluetoothProfile.STATE_DISCONNECTED,
                nowMs = t0 + 5_000L,
                lastTriggerMs = t0,
                isSessionAlreadyActiveOrConnecting = false,
            ),
        )
        // After cooldown triggers again
        assertTrue(
            BluetoothHfpTriggerPolicy.shouldTriggerAutoWifi(
                newState = BluetoothProfile.STATE_CONNECTED,
                previousState = BluetoothProfile.STATE_DISCONNECTED,
                nowMs = t0 + BluetoothHfpTriggerPolicy.COOLDOWN_MS + 1L,
                lastTriggerMs = t0,
                isSessionAlreadyActiveOrConnecting = false,
            ),
        )
    }
}
