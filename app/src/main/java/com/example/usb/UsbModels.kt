package com.example.usb

import com.example.usb.UsbAoaConstants.toHex16
import com.example.usb.UsbAoaConstants.toHex8

enum class HandshakeStage(val label: String) {
    OPENING_DEVICE("Opening USB Control Pipe"),
    GET_PROTOCOL("Req 51 • ACCESSORY_GET_PROTOCOL"),
    SEND_STRINGS("Req 52 • ACCESSORY_SEND_STRING"),
    SET_AUDIO_MODE("Req 58 • SET_AUDIO_MODE"),
    ACCESSORY_START("Req 53 • ACCESSORY_START"),
    CLAIMING_INTERFACE("Claiming AOA Bulk Interface"),
}

enum class LogSeverity {
    INFO,
    SUCCESS,
    WARN,
    ERROR,
}

data class UsbDeviceSnapshot(
    val deviceId: Int,
    val deviceName: String,
    val vendorId: Int,
    val productId: Int,
    val vendorLabel: String,
    val productLabel: String,
    val isAoaMode: Boolean,
    val hasAdb: Boolean,
    val hasAccessoryAudio: Boolean,
    val hasPermission: Boolean,
    val interfaceCount: Int,
) {
    val vidPidFormatted: String
        get() = "0x${vendorId.toHex16()}:0x${productId.toHex16()}"
}

data class EndpointDescriptor(
    val address: Int,
    val isInbound: Boolean,
    val maxPacketSize: Int,
    val endpointNumber: Int,
) {
    val addressHex: String
        get() = "0x${address.toHex8()}"

    val directionLabel: String
        get() = if (isInbound) "IN" else "OUT"
}

data class UsbEventLogEntry(
    val id: Long,
    val timestampLabel: String,
    val severity: LogSeverity,
    val tag: String,
    val message: String,
)

sealed interface UsbConnectionState {
    data object Idle : UsbConnectionState

    data class PermissionRequired(
        val device: UsbDeviceSnapshot,
    ) : UsbConnectionState

    data class Handshaking(
        val device: UsbDeviceSnapshot,
        val stage: HandshakeStage,
        val protocolVersion: Int? = null,
    ) : UsbConnectionState

    data class WaitingForReenumeration(
        val previousDevice: UsbDeviceSnapshot,
        val protocolVersion: Int,
    ) : UsbConnectionState

    data class Connected(
        val device: UsbDeviceSnapshot,
        val aoaProtocolVersion: Int?,
        val interfaceId: Int,
        val interfaceClass: Int,
        val bulkIn: EndpointDescriptor,
        val bulkOut: EndpointDescriptor,
    ) : UsbConnectionState

    data class Error(
        val message: String,
        val device: UsbDeviceSnapshot? = null,
    ) : UsbConnectionState
}
