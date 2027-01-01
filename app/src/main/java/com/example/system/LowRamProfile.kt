package com.example.system

import android.app.ActivityManager
import android.content.Context
import com.example.video.VideoDecoderConfig

/**
 * Runtime memory-tuning caps applied automatically on low-RAM Android head units
 * (`ActivityManager.isLowRamDevice` or total physical RAM `<= 2.5 GiB`) without removing features.
 */
data class MemoryProfile(
    val isLowRam: Boolean,
    val totalRamBytes: Long,
    val videoQueueCapacity: Int,
    val videoMaxInputBytes: Int,
    val audioQueueCapacity: Int,
    val tcpSocketBufferBytes: Int,
    val framingIncomingBufferCapacity: Int,
    val subnetMaxConcurrentProbes: Int,
    val maxLogEntries: Int,
    val trimmedLogEntries: Int,
    val defaultVideoFps: Int,
) {
    val label: String
        get() = if (isLowRam) "Low-RAM (≤2.5 GB)" else "Standard"
}

object LowRamProfile {
    /** 2.5 GiB threshold catches typical 2 GB RAM head units (which often report ~1.8–2.1 GB). */
    const val LOW_RAM_THRESHOLD_BYTES: Long = (2.5 * 1024 * 1024 * 1024).toLong()

    val STANDARD = MemoryProfile(
        isLowRam = false,
        totalRamBytes = 0L,
        videoQueueCapacity = 24,
        videoMaxInputBytes = 1_048_576,
        audioQueueCapacity = 64,
        tcpSocketBufferBytes = 256 * 1024,
        framingIncomingBufferCapacity = 64,
        subnetMaxConcurrentProbes = 24,
        maxLogEntries = 120,
        trimmedLogEntries = 40,
        defaultVideoFps = VideoDecoderConfig.FPS_60,
    )

    val LOW_RAM = MemoryProfile(
        isLowRam = true,
        totalRamBytes = 0L,
        videoQueueCapacity = 8,
        videoMaxInputBytes = 512 * 1024,
        audioQueueCapacity = 24,
        tcpSocketBufferBytes = 96 * 1024,
        framingIncomingBufferCapacity = 32,
        subnetMaxConcurrentProbes = 12,
        maxLogEntries = 40,
        trimmedLogEntries = 15,
        defaultVideoFps = VideoDecoderConfig.FPS_30,
    )

    fun fromHardware(isLowRamDevice: Boolean, totalRamBytes: Long): MemoryProfile {
        val useLowRam = isLowRamDevice || (totalRamBytes in 1L..LOW_RAM_THRESHOLD_BYTES)
        val base = if (useLowRam) LOW_RAM else STANDARD
        return base.copy(totalRamBytes = totalRamBytes)
    }

    fun detect(context: Context): MemoryProfile {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return STANDARD
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        return fromHardware(
            isLowRamDevice = am.isLowRamDevice,
            totalRamBytes = memInfo.totalMem,
        )
    }
}
