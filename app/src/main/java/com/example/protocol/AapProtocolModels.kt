package com.example.protocol

/**
 * Logical channel identifiers multiplexed inside the Android Auto projection (GAL / AAP) protocol.
 */
object AapChannelId {
    const val CONTROL = 0
    const val SENSOR = 1
    const val VIDEO = 2
    const val MEDIA_AUDIO = 3
    const val GUIDANCE_AUDIO = 4
    const val SYSTEM_AUDIO = 5
    const val INPUT = 6
    const val MICROPHONE = 7
    const val BLUETOOTH = 8

    fun displayName(channelId: Int): String = when (channelId) {
        CONTROL -> "CONTROL"
        SENSOR -> "SENSOR"
        VIDEO -> "VIDEO"
        MEDIA_AUDIO -> "AUDIO_MEDIA"
        GUIDANCE_AUDIO -> "AUDIO_NAV"
        SYSTEM_AUDIO -> "AUDIO_SYS"
        INPUT -> "INPUT"
        MICROPHONE -> "MIC"
        BLUETOOTH -> "BT"
        else -> "CH_$channelId"
    }
}

/**
 * Bitmask flags carried in Byte 1 of every AAP frame header.
 */
object AapFrameFlags {
    const val FIRST = 0x01
    const val LAST = 0x02
    const val BULK = FIRST or LAST       // 0x03 — complete single-frame message
    const val CONTROL_MESSAGE = 0x04     // 0x04 — channel control vs. channel-specific message
    const val ENCRYPTED = 0x08           // 0x08 — payload wrapped inside active TLS 1.2 session
}

/**
 * Control Channel (Channel 0) 16-bit big-endian message identifiers.
 */
object AapControlMessageId {
    const val VERSION_REQUEST = 0x0001
    const val VERSION_RESPONSE = 0x0002
    const val SSL_HANDSHAKE = 0x0003
    const val AUTH_COMPLETE = 0x0004
    const val SERVICE_DISCOVERY_REQUEST = 0x0005
    const val SERVICE_DISCOVERY_RESPONSE = 0x0006
    const val CHANNEL_OPEN_REQUEST = 0x0007
    const val CHANNEL_OPEN_RESPONSE = 0x0008
    const val PING_REQUEST = 0x000B
    const val PING_RESPONSE = 0x000C
    const val NAV_FOCUS_REQUEST = 0x000D
    const val NAV_FOCUS_NOTIFICATION = 0x000E
    const val BYEBYE_REQUEST = 0x000F
    const val BYEBYE_RESPONSE = 0x0010
    const val VOICE_SESSION_REQUEST = 0x0011
    const val AUDIO_FOCUS_REQUEST = 0x0012
    const val AUDIO_FOCUS_NOTIFICATION = 0x0013

    fun displayName(messageId: Int): String = when (messageId) {
        VERSION_REQUEST -> "VERSION_REQ"
        VERSION_RESPONSE -> "VERSION_RESP"
        SSL_HANDSHAKE -> "SSL_HANDSHAKE"
        AUTH_COMPLETE -> "AUTH_COMPLETE"
        SERVICE_DISCOVERY_REQUEST -> "SVC_DISC_REQ"
        SERVICE_DISCOVERY_RESPONSE -> "SVC_DISC_RESP"
        CHANNEL_OPEN_REQUEST -> "CH_OPEN_REQ"
        CHANNEL_OPEN_RESPONSE -> "CH_OPEN_RESP"
        PING_REQUEST -> "PING_REQ"
        PING_RESPONSE -> "PING_RESP"
        NAV_FOCUS_REQUEST -> "NAV_FOCUS_REQ"
        NAV_FOCUS_NOTIFICATION -> "NAV_FOCUS_NTF"
        BYEBYE_REQUEST -> "BYEBYE_REQ"
        BYEBYE_RESPONSE -> "BYEBYE_RESP"
        VOICE_SESSION_REQUEST -> "VOICE_REQ"
        AUDIO_FOCUS_REQUEST -> "AUDIO_FOCUS_REQ"
        AUDIO_FOCUS_NOTIFICATION -> "AUDIO_FOCUS_NTF"
        else -> "MSG_0x%04X".format(messageId and 0xFFFF)
    }
}

data class AapFrameHeader(
    val channelId: Int,
    val flags: Int,
    val payloadLength: Int,
    val totalMessageLength: Int? = null,
) {
    val isFirst: Boolean get() = (flags and AapFrameFlags.FIRST) != 0
    val isLast: Boolean get() = (flags and AapFrameFlags.LAST) != 0
    val isFragmentedFirst: Boolean get() = isFirst && !isLast
    val isControlMessage: Boolean get() = (flags and AapFrameFlags.CONTROL_MESSAGE) != 0
    val isEncrypted: Boolean get() = (flags and AapFrameFlags.ENCRYPTED) != 0

    val headerSizeBytes: Int
        get() = if (isFragmentedFirst) EXTENDED_HEADER_SIZE_BYTES else BASE_HEADER_SIZE_BYTES

    companion object {
        const val BASE_HEADER_SIZE_BYTES = 4
        const val EXTENDED_HEADER_SIZE_BYTES = 8
        const val MAX_FRAME_PAYLOAD_SIZE = 16_384
    }
}

data class AapRawFrame(
    val header: AapFrameHeader,
    val payload: ByteArray,
)

data class AapMessage(
    val channelId: Int,
    val isControl: Boolean,
    val isEncrypted: Boolean,
    val messageId: Int,
    val payload: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AapMessage) return false
        return channelId == other.channelId &&
            isControl == other.isControl &&
            isEncrypted == other.isEncrypted &&
            messageId == other.messageId &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = channelId
        result = 31 * result + isControl.hashCode()
        result = 31 * result + isEncrypted.hashCode()
        result = 31 * result + messageId
        result = 31 * result + payload.contentHashCode()
        return result
    }
}

data class AapProtocolVersion(
    val major: Int,
    val minor: Int,
    val status: Int = 0,
) {
    override fun toString(): String = "$major.$minor (status=$status)"
}

data class ChannelTelemetry(
    val channelId: Int,
    val txFrames: Long = 0L,
    val rxFrames: Long = 0L,
    val txBytes: Long = 0L,
    val rxBytes: Long = 0L,
)

sealed interface FramingSessionState {
    data object Idle : FramingSessionState

    data class NegotiatingVersion(
        val transportName: String,
    ) : FramingSessionState

    data class TlsHandshake(
        val transportName: String,
        val protocolVersion: AapProtocolVersion,
    ) : FramingSessionState

    data class Active(
        val transportName: String,
        val protocolVersion: AapProtocolVersion,
        val cipherSuite: String,
        val tlsProtocol: String,
    ) : FramingSessionState

    data object Closed : FramingSessionState

    data class Error(
        val message: String,
    ) : FramingSessionState
}
