package com.example.protocol

import android.os.Build
import android.view.KeyEvent
import com.example.audio.AudioCodecFormat
import com.example.audio.AudioSinkConfig
import com.example.audio.AudioSinkType
import com.example.input.ProtoWireWriter
import com.example.video.VideoResolution

/**
 * Shared AV channel message identifiers used by Video (CH2), Audio (CH3–CH5), and Microphone (CH7).
 */
object AapAvMessageId {
    const val MEDIA_WITH_TIMESTAMP = 0x0000
    const val MEDIA_DATA = 0x0001
    const val SETUP_REQUEST = 0x8000
    const val START_INDICATION = 0x8001
    const val STOP_INDICATION = 0x8002
    const val SETUP_RESPONSE = 0x8003
    const val MEDIA_ACK = 0x8004
    const val MICROPHONE_REQUEST = 0x8005
    const val MICROPHONE_RESPONSE = 0x8006
    const val VIDEO_FOCUS_REQUEST = 0x8007
    const val VIDEO_FOCUS_NOTIFICATION = 0x8008
}

/**
 * Driver seat position advertised in `ServiceDiscoveryResponse.driver_position`.
 */
enum class DriverPosition(val wireValue: Int, val label: String, val shortLabel: String) {
    LEFT(0, "Left-hand drive", "LHD"),
    RIGHT(1, "Right-hand drive", "RHD"),
    CENTER(2, "Center drive", "CTR"),
}

/**
 * Night mode preference driving real `NightData` sensor updates on CH1.
 */
enum class NightModePreference(val label: String, val shortLabel: String) {
    AUTO("Auto (Light sensor)", "Auto"),
    DAY("Always Day", "Day"),
    NIGHT("Always Night", "Night"),
}

/**
 * AAP `MediaCodecType` enum values used inside ServiceDiscovery descriptors.
 */
object AapMediaCodecType {
    const val MEDIA_CODEC_AUDIO_PCM = 1
    const val MEDIA_CODEC_AUDIO_AAC_LC = 2
    const val MEDIA_CODEC_VIDEO_H264_BP = 3
    const val MEDIA_CODEC_AUDIO_AAC_LC_ADTS = 4
}

/**
 * AAP `SensorType` enum values advertised on Channel 1.
 */
object AapSensorType {
    const val SENSOR_LOCATION = 1
    const val SENSOR_COMPASS = 2
    const val SENSOR_SPEED = 3
    const val SENSOR_NIGHT_MODE = 10
    const val SENSOR_DRIVING_STATUS = 13
    const val SENSOR_GPS_SATELLITE = 20
}

/**
 * Live receiver capabilities fed directly into `ServiceDiscoveryResponse (0x0006)` so every
 * setting changed by the user accurately reflects what is negotiated with the Android Auto phone.
 */
data class ServiceDiscoveryConfig(
    val headUnitName: String = "OpenHeadunit",
    val make: String = "OpenHeadunit",
    val model: String = Build.MODEL ?: "Android Head Unit",
    val year: String = "2027",
    val softwareVersion: String = "1.0",
    val videoResolution: VideoResolution = VideoResolution.HD_720P,
    val videoDpi: Int = 160,
    val videoFps: Int = 60,
    val audioSinkConfig: AudioSinkConfig = AudioSinkConfig(),
    val microphoneEnabled: Boolean = true,
    val gpsSensorEnabled: Boolean = true,
    val driverPosition: DriverPosition = DriverPosition.LEFT,
) {
    fun enabledChannelIds(): Set<Int> = buildSet {
        add(AapChannelId.CONTROL)
        add(AapChannelId.SENSOR)
        add(AapChannelId.VIDEO)
        if (audioSinkConfig.mediaEnabled) add(AapChannelId.MEDIA_AUDIO)
        if (audioSinkConfig.navigationEnabled) add(AapChannelId.GUIDANCE_AUDIO)
        if (audioSinkConfig.voiceCallEnabled) add(AapChannelId.SYSTEM_AUDIO)
        add(AapChannelId.INPUT)
        if (microphoneEnabled) add(AapChannelId.MICROPHONE)
    }
}

/**
 * Builds Android Auto protocol-compliant protobuf messages for Control Channel responses
 * (`AUTH_COMPLETE`, `SERVICE_DISCOVERY_RESPONSE`, `CHANNEL_OPEN_RESPONSE`, `AUDIO_FOCUS_NOTIFICATION`,
 * `NAV_FOCUS_NOTIFICATION`, `SETUP_RESPONSE`).
 */
object AapServiceDiscoveryBuilder {

    val SUPPORTED_HARDWARE_KEYCODES: IntArray = intArrayOf(
        KeyEvent.KEYCODE_HOME,
        KeyEvent.KEYCODE_BACK,
        KeyEvent.KEYCODE_CALL,
        KeyEvent.KEYCODE_ENDCALL,
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_SEARCH,
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        KeyEvent.KEYCODE_MEDIA_NEXT,
        KeyEvent.KEYCODE_MEDIA_PREVIOUS,
        KeyEvent.KEYCODE_MEDIA_PLAY,
        KeyEvent.KEYCODE_MEDIA_PAUSE,
        KeyEvent.KEYCODE_MEDIA_STOP,
        KeyEvent.KEYCODE_VOICE_ASSIST,
    )

    fun buildAuthComplete(status: Int = 0): ByteArray {
        return ProtoWireWriter().apply {
            writeVarintField(1, status)
        }.toByteArray()
    }

    fun buildChannelOpenResponse(status: Int): ByteArray {
        return ProtoWireWriter().apply {
            writeVarintField(1, status)
        }.toByteArray()
    }

    fun buildAudioFocusNotification(focusState: Int, unsolicited: Boolean = false): ByteArray {
        return ProtoWireWriter().apply {
            writeVarintField(1, focusState)
            writeBooleanField(2, unsolicited)
        }.toByteArray()
    }

    fun buildNavFocusNotification(focusType: Int): ByteArray {
        return ProtoWireWriter().apply {
            writeVarintField(1, focusType)
        }.toByteArray()
    }

    fun buildVoiceSessionRequest(start: Boolean): ByteArray {
        return ProtoWireWriter().apply {
            // 1 = VOICE_SESSION_START, 2 = VOICE_SESSION_STOP
            writeVarintField(1, if (start) 1 else 2)
        }.toByteArray()
    }

    fun buildAvSetupResponse(
        status: Int = 2, // ConfigStatus.STATUS_READY = 2 in AAP AV setup response
        maxUnacked: Int = 10,
        configIndex: Int = 0,
    ): ByteArray {
        return ProtoWireWriter().apply {
            writeVarintField(1, status)
            writeVarintField(2, maxUnacked)
            writeVarintField(3, configIndex)
        }.toByteArray()
    }

    fun buildMicrophoneResponse(status: Int = 0, sessionId: Int = 0): ByteArray {
        return ProtoWireWriter().apply {
            writeVarintField(1, status)
            writeVarintField(2, sessionId)
        }.toByteArray()
    }

    /**
     * Serializes a complete `ServiceDiscoveryResponse (0x0006)` strictly reflecting the active
     * receiver settings and permissions. Disabled audio sinks and disabled microphone are omitted
     * so the Android Auto phone handles Bluetooth pass-through natively.
     */
    fun buildServiceDiscoveryResponse(config: ServiceDiscoveryConfig): ByteArray {
        val videoResEnum = when (config.videoResolution) {
            VideoResolution.HD_720P -> 2   // VideoCodecResolutionType._720p
            VideoResolution.FHD_1080P -> 3 // VideoCodecResolutionType._1080p
        }
        val fpsEnum = if (config.videoFps <= 30) 2 else 1 // 1 = 60fps, 2 = 30fps

        return ProtoWireWriter().apply {
            // Service 1: Sensor Source (CH1)
            writeSubmessage(1) {
                writeVarintField(1, AapChannelId.SENSOR)
                writeSubmessage(2) {
                    writeSensorDescriptor(AapSensorType.SENSOR_DRIVING_STATUS)
                    writeSensorDescriptor(AapSensorType.SENSOR_NIGHT_MODE)
                    if (config.gpsSensorEnabled) {
                        writeSensorDescriptor(AapSensorType.SENSOR_LOCATION)
                        writeSensorDescriptor(AapSensorType.SENSOR_SPEED)
                        writeSensorDescriptor(AapSensorType.SENSOR_COMPASS)
                    }
                }
            }

            // Service 2: Video Sink (CH2)
            writeSubmessage(1) {
                writeVarintField(1, AapChannelId.VIDEO)
                writeSubmessage(3) {
                    writeVarintField(1, AapMediaCodecType.MEDIA_CODEC_VIDEO_H264_BP)
                    writeSubmessage(2) {
                        writeVarintField(1, videoResEnum)
                        writeVarintField(2, fpsEnum)
                        writeVarintField(3, 0) // margin_width
                        writeVarintField(4, 0) // margin_height
                        writeVarintField(5, config.videoDpi)
                    }
                    writeVarintField(3, 1) // audio_type unused / display_index=0
                }
            }

            // Services 3–5: Audio Sinks (only advertise sinks enabled on head unit!)
            if (config.audioSinkConfig.mediaEnabled) {
                writeAudioSinkService(
                    sinkType = AudioSinkType.MEDIA,
                    audioStreamType = 3, // AUDIO_STREAM_MEDIA
                    codecFormat = config.audioSinkConfig.codecFormat,
                )
            }
            if (config.audioSinkConfig.navigationEnabled) {
                writeAudioSinkService(
                    sinkType = AudioSinkType.NAVIGATION,
                    audioStreamType = 1, // AUDIO_STREAM_GUIDANCE
                    codecFormat = config.audioSinkConfig.codecFormat,
                )
            }
            if (config.audioSinkConfig.voiceCallEnabled) {
                writeAudioSinkService(
                    sinkType = AudioSinkType.VOICE_CALL,
                    audioStreamType = 2, // AUDIO_STREAM_SYSTEM_AUDIO
                    codecFormat = config.audioSinkConfig.codecFormat,
                )
            }

            // Service 6: Input Source (CH6) — touchscreen + hardware steering keys
            writeSubmessage(1) {
                writeVarintField(1, AapChannelId.INPUT)
                writeSubmessage(4) {
                    for (code in SUPPORTED_HARDWARE_KEYCODES) {
                        writeVarintField(1, code)
                    }
                    writeSubmessage(2) {
                        writeVarintField(1, config.videoResolution.width)
                        writeVarintField(2, config.videoResolution.height)
                        writeVarintField(3, 1) // TouchScreenType.CAPACITIVE = 1
                    }
                }
            }

            // Service 7: Microphone Source (CH7) — only advertised when enabled & permitted
            if (config.microphoneEnabled) {
                writeSubmessage(1) {
                    writeVarintField(1, AapChannelId.MICROPHONE)
                    writeSubmessage(7) {
                        writeVarintField(1, AapMediaCodecType.MEDIA_CODEC_AUDIO_PCM)
                        writeSubmessage(2) {
                            writeVarintField(1, 16_000)
                            writeVarintField(2, 16)
                            writeVarintField(3, 1) // Mono
                        }
                    }
                }
            }

            // Head unit identity metadata (ServiceDiscoveryResponse fields 2..13)
            writeStringField(2, config.make)
            writeStringField(3, config.model)
            writeStringField(4, config.year)
            writeStringField(5, "OHU-0001")
            writeVarintField(6, config.driverPosition.wireValue)
            writeStringField(7, config.make)
            writeStringField(8, config.model)
            writeStringField(9, config.softwareVersion)
            writeStringField(10, "2027-01-01")
            writeBooleanField(11, true)  // can_play_native_media_during_vr
            writeBooleanField(12, false) // hide_clock
            writeStringField(13, config.headUnitName)
        }.toByteArray()
    }

    private fun ProtoWireWriter.writeSensorDescriptor(sensorType: Int) {
        writeSubmessage(1) {
            writeVarintField(1, sensorType)
        }
    }

    private fun ProtoWireWriter.writeAudioSinkService(
        sinkType: AudioSinkType,
        audioStreamType: Int,
        codecFormat: AudioCodecFormat,
    ) {
        val advertisedCodecs = when (codecFormat) {
            AudioCodecFormat.PCM_16BIT -> listOf(AapMediaCodecType.MEDIA_CODEC_AUDIO_PCM)
            AudioCodecFormat.AAC_ADTS -> listOf(AapMediaCodecType.MEDIA_CODEC_AUDIO_AAC_LC_ADTS)
            AudioCodecFormat.AUTO -> listOf(
                AapMediaCodecType.MEDIA_CODEC_AUDIO_PCM,
                AapMediaCodecType.MEDIA_CODEC_AUDIO_AAC_LC_ADTS,
            )
        }

        writeSubmessage(1) {
            writeVarintField(1, sinkType.channelId)
            writeSubmessage(3) {
                writeVarintField(1, advertisedCodecs.first())
                writeVarintField(2, audioStreamType)
                for (codec in advertisedCodecs) {
                    writeSubmessage(3) {
                        writeVarintField(1, sinkType.defaultSampleRateHz)
                        writeVarintField(2, 16) // 16-bit samples
                        writeVarintField(3, sinkType.defaultChannelCount)
                    }
                }
            }
        }
    }
}
