package com.example.usb

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbAoaProtocolTest {

    @Test
    fun isAoaDevice_detectsAllGoogleAoaPids() {
        val aoaPids = listOf(0x2D00, 0x2D01, 0x2D02, 0x2D03, 0x2D04, 0x2D05)
        for (pid in aoaPids) {
            assertTrue(
                "Expected 0x18D1:0x${pid.toString(16)} to be recognized as AOA",
                UsbAoaConstants.isAoaDevice(0x18D1, pid),
            )
        }
        assertFalse(UsbAoaConstants.isAoaDevice(0x18D1, 0x4EE7)) // Normal Pixel MTP/ADB
        assertFalse(UsbAoaConstants.isAoaDevice(0x04E8, 0x2D01)) // Non-Google VID
    }

    @Test
    fun supportsAdbAndAudio_flagsMatchAoaSpec() {
        assertFalse(UsbAoaConstants.supportsAdb(0x18D1, 0x2D00))
        assertTrue(UsbAoaConstants.supportsAdb(0x18D1, 0x2D01))
        assertTrue(UsbAoaConstants.supportsAdb(0x18D1, 0x2D05))

        assertFalse(UsbAoaConstants.supportsAccessoryAudio(0x18D1, 0x2D00))
        assertTrue(UsbAoaConstants.supportsAccessoryAudio(0x18D1, 0x2D04))
        assertTrue(UsbAoaConstants.supportsAccessoryAudio(0x18D1, 0x2D05))
    }

    @Test
    fun parseProtocolVersion_decodesLittleEndianUint16() {
        assertEquals(1, UsbAoaConstants.parseProtocolVersion(byteArrayOf(0x01, 0x00)))
        assertEquals(2, UsbAoaConstants.parseProtocolVersion(byteArrayOf(0x02, 0x00)))
        assertEquals(258, UsbAoaConstants.parseProtocolVersion(byteArrayOf(0x02, 0x01)))
        assertEquals(0, UsbAoaConstants.parseProtocolVersion(byteArrayOf(0x02)))
        assertEquals(0, UsbAoaConstants.parseProtocolVersion(byteArrayOf()))
    }

    @Test
    fun encodeNullTerminatedUtf8_appendsZeroByte() {
        val expected = byteArrayOf(
            'A'.code.toByte(),
            'n'.code.toByte(),
            'd'.code.toByte(),
            0x00,
        )
        assertArrayEquals(expected, UsbAoaConstants.encodeNullTerminatedUtf8("And"))
    }

    @Test
    fun defaultIdentity_usesAndroidAutoStringsAndOrderedIndices() {
        val entries = UsbAoaConstants.DEFAULT_ACCESSORY_IDENTITY.asIndexedStrings()
        assertEquals(6, entries.size)
        assertEquals(0 to "Android", entries[0])
        assertEquals(1 to "Android Auto", entries[1])
        assertEquals(5, entries[5].first)
    }
}
