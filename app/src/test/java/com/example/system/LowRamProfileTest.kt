package com.example.system

import com.example.data.HeadunitSettingsRepository
import com.example.video.VideoDecoderConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LowRamProfileTest {

    @Test
    fun lowRamFlag_alwaysSelectsLowRamProfile() {
        val profile = LowRamProfile.fromHardware(
            isLowRamDevice = true,
            totalRamBytes = 8L * 1024 * 1024 * 1024,
        )
        assertTrue(profile.isLowRam)
        assertEquals(VideoDecoderConfig.FPS_30, profile.defaultVideoFps)
    }

    @Test
    fun twoAndTwoPointFiveGb_selectLowRamProfile() {
        val twoGb = LowRamProfile.fromHardware(
            isLowRamDevice = false,
            totalRamBytes = 2L * 1024 * 1024 * 1024,
        )
        val threshold = LowRamProfile.fromHardware(
            isLowRamDevice = false,
            totalRamBytes = LowRamProfile.LOW_RAM_THRESHOLD_BYTES,
        )
        assertTrue(twoGb.isLowRam)
        assertTrue(threshold.isLowRam)
    }

    @Test
    fun fourAndEightGb_selectStandardProfile() {
        val fourGb = LowRamProfile.fromHardware(
            isLowRamDevice = false,
            totalRamBytes = 4L * 1024 * 1024 * 1024,
        )
        val eightGb = LowRamProfile.fromHardware(
            isLowRamDevice = false,
            totalRamBytes = 8L * 1024 * 1024 * 1024,
        )
        assertFalse(fourGb.isLowRam)
        assertFalse(eightGb.isLowRam)
        assertEquals(VideoDecoderConfig.FPS_60, fourGb.defaultVideoFps)
    }

    @Test
    fun lowRamCaps_areStrictlySmallerThanStandardCaps() {
        val low = LowRamProfile.LOW_RAM
        val std = LowRamProfile.STANDARD
        assertTrue(low.videoQueueCapacity < std.videoQueueCapacity)
        assertTrue(low.videoMaxInputBytes < std.videoMaxInputBytes)
        assertTrue(low.audioQueueCapacity < std.audioQueueCapacity)
        assertTrue(low.tcpSocketBufferBytes < std.tcpSocketBufferBytes)
        assertTrue(low.framingIncomingBufferCapacity < std.framingIncomingBufferCapacity)
        assertTrue(low.subnetMaxConcurrentProbes < std.subnetMaxConcurrentProbes)
        assertTrue(low.maxLogEntries < std.maxLogEntries)
        assertTrue(low.trimmedLogEntries < std.trimmedLogEntries)
    }

    @Test
    fun resolveVideoFps_defaultsTo30OnLowRam_andPreservesSaved60() {
        assertEquals(
            VideoDecoderConfig.FPS_30,
            HeadunitSettingsRepository.resolveVideoFps(savedFps = null, defaultFps = VideoDecoderConfig.FPS_30),
        )
        assertEquals(
            VideoDecoderConfig.FPS_60,
            HeadunitSettingsRepository.resolveVideoFps(savedFps = 60, defaultFps = VideoDecoderConfig.FPS_30),
        )
        assertEquals(
            VideoDecoderConfig.FPS_60,
            HeadunitSettingsRepository.resolveVideoFps(savedFps = null, defaultFps = VideoDecoderConfig.FPS_60),
        )
        assertEquals(
            VideoDecoderConfig.FPS_30,
            HeadunitSettingsRepository.resolveVideoFps(savedFps = 30, defaultFps = VideoDecoderConfig.FPS_60),
        )
    }
}
