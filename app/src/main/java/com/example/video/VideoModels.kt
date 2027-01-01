package com.example.video

/**
 * Android Auto Video Channel (Channel 2) message identifiers.
 */
object AapVideoMessageId {
    const val MEDIA_WITH_TIMESTAMP = 0x0000
    const val MEDIA_DATA = 0x0001
    const val MEDIA_ACK = 0x8004
    const val VIDEO_FOCUS_REQUEST = 0x8007
    const val VIDEO_FOCUS_NOTIFICATION = 0x8008
}

enum class VideoResolution(
    val label: String,
    val shortLabel: String,
    val width: Int,
    val height: Int,
) {
    HD_720P(
        label = "1280 × 720 (720p)",
        shortLabel = "720p",
        width = 1280,
        height = 720,
    ),
    FHD_1080P(
        label = "1920 × 1080 (1080p)",
        shortLabel = "1080p",
        width = 1920,
        height = 1080,
    ),
    ;

    val aspectRatio: Float get() = width.toFloat() / height.toFloat()
}

data class VideoDecoderConfig(
    val resolution: VideoResolution = VideoResolution.HD_720P,
    val dpi: Int = DEFAULT_DPI,
    val targetFps: Int = DEFAULT_FPS,
    val useHardwareDecoder: Boolean = true,
) {
    companion object {
        const val MIN_DPI = 120
        const val MAX_DPI = 320
        const val DEFAULT_DPI = 160
        const val DPI_STEP = 20
        const val FPS_30 = 30
        const val FPS_60 = 60
        const val DEFAULT_FPS = FPS_60
    }
}

sealed interface VideoDecoderState {
    data object WaitingForSurface : VideoDecoderState

    data class Ready(
        val codecName: String,
        val isHardwareAccelerated: Boolean,
        val width: Int,
        val height: Int,
    ) : VideoDecoderState

    data class Decoding(
        val codecName: String,
        val isHardwareAccelerated: Boolean,
        val width: Int,
        val height: Int,
    ) : VideoDecoderState

    data class Error(
        val message: String,
    ) : VideoDecoderState
}

data class VideoTelemetry(
    val codecName: String? = null,
    val isHardwareAccelerated: Boolean = true,
    val spsDetected: Boolean = false,
    val ppsDetected: Boolean = false,
    val keyframeCount: Long = 0L,
    val framesQueued: Long = 0L,
    val framesRendered: Long = 0L,
    val droppedPackets: Long = 0L,
    val bytesReceived: Long = 0L,
    val lastPresentationTimeUs: Long = 0L,
)
