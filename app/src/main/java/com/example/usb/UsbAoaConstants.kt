package com.example.usb

import android.hardware.usb.UsbConstants

/**
 * Android Open Accessory (AOA 1.0 / 2.0) protocol identifiers, vendor control transfer requests,
 * and accessory identity metadata used to initiate Android Auto projection over USB.
 */
object UsbAoaConstants {

    // Google Vendor ID assigned after AOA mode re-enumeration.
    const val GOOGLE_VENDOR_ID = 0x18D1

    // Standard AOA 1.0 / 2.0 Product IDs.
    const val PID_ACCESSORY = 0x2D00
    const val PID_ACCESSORY_ADB = 0x2D01
    const val PID_AUDIO = 0x2D02
    const val PID_AUDIO_ADB = 0x2D03
    const val PID_ACCESSORY_AUDIO = 0x2D04
    const val PID_ACCESSORY_AUDIO_ADB = 0x2D05

    val AOA_PRODUCT_IDS: Set<Int> = setOf(
        PID_ACCESSORY,
        PID_ACCESSORY_ADB,
        PID_AUDIO,
        PID_AUDIO_ADB,
        PID_ACCESSORY_AUDIO,
        PID_ACCESSORY_AUDIO_ADB,
    )

    // Vendor-specific USB control request codes (Endpoint 0).
    const val REQ_GET_PROTOCOL = 51       // 0x33: Returns 16-bit LE protocol version (1 or 2)
    const val REQ_SEND_STRING = 52        // 0x34: Sends null-terminated UTF-8 metadata string
    const val REQ_ACCESSORY_START = 53    // 0x35: Switches phone into Google AOA mode
    const val REQ_SET_AUDIO_MODE = 58     // 0x3A: AOA 2.0 optional 2-ch 16-bit PCM audio mode

    // Request type bitmasks.
    const val REQ_TYPE_IN_VENDOR = UsbConstants.USB_DIR_IN or UsbConstants.USB_TYPE_VENDOR
    const val REQ_TYPE_OUT_VENDOR = UsbConstants.USB_DIR_OUT or UsbConstants.USB_TYPE_VENDOR

    // ACCESSORY_SEND_STRING (Request 52) wIndex values.
    const val STRING_INDEX_MANUFACTURER = 0
    const val STRING_INDEX_MODEL = 1
    const val STRING_INDEX_DESCRIPTION = 2
    const val STRING_INDEX_VERSION = 3
    const val STRING_INDEX_URI = 4
    const val STRING_INDEX_SERIAL = 5

    // AOA 2.0 audio mode wValue for Request 58.
    const val AUDIO_MODE_DISABLED = 0
    const val AUDIO_MODE_PCM_44100_STEREO_16BIT = 1

    // Timeouts & transfer defaults.
    const val CONTROL_TRANSFER_TIMEOUT_MS = 1_500
    const val REENUMERATION_TIMEOUT_MS = 12_000L
    const val BULK_BUFFER_SIZE_BYTES = 16_384

    // Known Android Auto accessory metadata required for Android Auto projection trigger.
    val DEFAULT_ACCESSORY_IDENTITY = AoaAccessoryIdentity(
        manufacturer = "Android",
        model = "Android Auto",
        description = "OpenHeadunit Car Receiver",
        version = "2.0.1",
        uri = "https://source.android.com/docs/automotive",
        serial = "OHU-AOA2-0001",
    )

    // Common USB vendor names for clear head-unit diagnostics.
    private val KNOWN_VENDOR_NAMES: Map<Int, String> = mapOf(
        0x18D1 to "Google",
        0x04E8 to "Samsung",
        0x2A70 to "OnePlus",
        0x22D9 to "OPPO / Realme",
        0x2717 to "Xiaomi",
        0x22B8 to "Motorola",
        0x0FCE to "Sony",
        0x1004 to "LG Electronics",
        0x0BB4 to "HTC",
        0x12D1 to "Huawei / Honor",
        0x0B05 to "ASUS",
        0x2D95 to "Vivo",
        0x0E8D to "MediaTek",
        0x05C6 to "Qualcomm",
        0x17EF to "Lenovo",
    )

    fun isAoaDevice(vendorId: Int, productId: Int): Boolean {
        return vendorId == GOOGLE_VENDOR_ID && productId in AOA_PRODUCT_IDS
    }

    fun supportsAdb(vendorId: Int, productId: Int): Boolean {
        return vendorId == GOOGLE_VENDOR_ID && (
            productId == PID_ACCESSORY_ADB ||
                productId == PID_AUDIO_ADB ||
                productId == PID_ACCESSORY_AUDIO_ADB
            )
    }

    fun supportsAccessoryAudio(vendorId: Int, productId: Int): Boolean {
        return vendorId == GOOGLE_VENDOR_ID && (
            productId == PID_AUDIO ||
                productId == PID_AUDIO_ADB ||
                productId == PID_ACCESSORY_AUDIO ||
                productId == PID_ACCESSORY_AUDIO_ADB
            )
    }

    fun resolveVendorName(vendorId: Int, descriptorManufacturer: String?): String {
        if (!descriptorManufacturer.isNullOrBlank()) return descriptorManufacturer
        return KNOWN_VENDOR_NAMES[vendorId] ?: "Vendor 0x${vendorId.toHex16()}"
    }

    /**
     * Parses the 2-byte little-endian response returned by [REQ_GET_PROTOCOL].
     *
     * @return Protocol version (e.g. `1` or `2`), or `0` if buffer is shorter than 2 bytes.
     */
    fun parseProtocolVersion(buffer: ByteArray): Int {
        if (buffer.size < 2) return 0
        val low = buffer[0].toInt() and 0xFF
        val high = buffer[1].toInt() and 0xFF
        return low or (high shl 8)
    }

    /**
     * Encodes an AOA metadata string as null-terminated UTF-8 bytes per AOA spec.
     */
    fun encodeNullTerminatedUtf8(value: String): ByteArray {
        return (value + '\u0000').toByteArray(Charsets.UTF_8)
    }

    fun Int.toHex16(): String = "%04X".format(this and 0xFFFF)

    fun Int.toHex8(): String = "%02X".format(this and 0xFF)
}

data class AoaAccessoryIdentity(
    val manufacturer: String,
    val model: String,
    val description: String,
    val version: String,
    val uri: String,
    val serial: String,
) {
    fun asIndexedStrings(): List<Pair<Int, String>> = listOf(
        UsbAoaConstants.STRING_INDEX_MANUFACTURER to manufacturer,
        UsbAoaConstants.STRING_INDEX_MODEL to model,
        UsbAoaConstants.STRING_INDEX_DESCRIPTION to description,
        UsbAoaConstants.STRING_INDEX_VERSION to version,
        UsbAoaConstants.STRING_INDEX_URI to uri,
        UsbAoaConstants.STRING_INDEX_SERIAL to serial,
    )
}
