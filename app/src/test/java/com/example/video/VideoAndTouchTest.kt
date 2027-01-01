package com.example.video

import com.example.input.NormalizedTouchPointer
import com.example.input.ProjectedTouchEvent
import com.example.input.TouchAction
import com.example.input.TouchEventSerializer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoAndTouchTest {

    @Test
    fun extractNalUnits_parsesAnnexBStartCodesAndTypes() {
        // 4-byte start + SPS (0x67 -> type 7), 3-byte start + PPS (0x68 -> type 8), 4-byte start + IDR (0x65 -> type 5)
        val stream = byteArrayOf(
            0x00, 0x00, 0x00, 0x01, 0x67, 0x42, 0x00, 0x1E,
            0x00, 0x00, 0x01, 0x68, 0xCE.toByte(), 0x3C,
            0x00, 0x00, 0x00, 0x01, 0x65, 0x88.toByte(), 0x84.toByte(),
        )
        val units = H264NalParser.extractNalUnits(stream)
        assertEquals(3, units.size)
        assertTrue(units[0].isSps)
        assertTrue(units[1].isPps)
        assertTrue(units[2].isIdr)
        assertTrue(H264NalParser.containsSps(stream))
        assertTrue(H264NalParser.containsPps(stream))
        assertTrue(H264NalParser.containsIdr(stream))
    }

    @Test
    fun stripMediaTimestampHeader_decodesBigEndianUsAndPayload() {
        val packet = byteArrayOf(
            0x00, 0x00, 0x00, 0x00, 0x00, 0x01, 0x86.toByte(), 0xA0.toByte(), // 100_000 us
            0x00, 0x00, 0x00, 0x01, 0x65, 0xAA.toByte(),
        )
        val (tsUs, h264) = H264NalParser.stripMediaTimestampHeader(packet)
        assertEquals(100_000L, tsUs)
        assertArrayEquals(
            byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x65, 0xAA.toByte()),
            h264,
        )
    }

    @Test
    fun normalizeCoordinate_handlesExactLetterboxAndClamp() {
        // Exact 16:9 mapping
        assertEquals(
            640 to 360,
            TouchEventSerializer.normalizeCoordinate(500f, 281.25f, 1000, 562, 1280, 720),
        )
        // Wide view (2000x720) with 1280x720 centered content -> offsetX = 360
        assertEquals(
            0 to 360,
            TouchEventSerializer.normalizeCoordinate(360f, 360f, 2000, 720, 1280, 720),
        )
        assertEquals(
            1280 to 720,
            TouchEventSerializer.normalizeCoordinate(1999f, 720f, 2000, 720, 1280, 720),
        )
        // Out of bounds clamps cleanly
        assertEquals(
            0 to 0,
            TouchEventSerializer.normalizeCoordinate(-50f, -20f, 1280, 720, 1280, 720),
        )
    }

    @Test
    fun serializeInputEventIndication_matchesExactProtobufWireFormat() {
        val touch = ProjectedTouchEvent(
            timestampUs = 1L,
            action = TouchAction.PRESS,
            actionIndex = 0,
            pointers = listOf(NormalizedTouchPointer(pointerId = 0, x = 100, y = 50)),
        )
        val bytes = TouchEventSerializer.serializeInputEventIndication(touch)
        // Expected proto wire:
        // f1 varint(1):         0x08, 0x01
        // f2 submsg len(12):    0x12, 0x0C
        //   f1 submsg len(6):   0x0A, 0x06
        //     f1 x=100:         0x08, 0x64
        //     f2 y=50:          0x10, 0x32
        //     f3 pointer_id=0:  0x18, 0x00
        //   f2 action_index=0:  0x10, 0x00
        //   f3 action=PRESS(0): 0x18, 0x00
        val expected = byteArrayOf(
            0x08, 0x01,
            0x12, 0x0C,
            0x0A, 0x06,
            0x08, 0x64,
            0x10, 0x32,
            0x18, 0x00,
            0x10, 0x00,
            0x18, 0x00,
        )
        assertArrayEquals(expected, bytes)
    }
}
