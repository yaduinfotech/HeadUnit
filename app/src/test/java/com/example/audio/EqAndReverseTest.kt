package com.example.audio

import android.content.Intent
import com.example.camera.ReverseGearIntentParser
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EqAndReverseTest {

    @Test
    fun flatPresetProducesAllZeroBandLevels() {
        val centers = intArrayOf(60, 230, 910, 3_600, 14_000)
        val levels = EqPreset.computeBandLevelsMb(
            preset = EqPreset.FLAT,
            bandCenterFreqHz = centers,
            minMb = -1500,
            maxMb = 1500,
        )
        assertArrayEquals(shortArrayOf(0, 0, 0, 0, 0), levels)
    }

    @Test
    fun rockPresetBoostsBassAndTrebleAndDipsMidrange() {
        val centers = intArrayOf(60, 230, 910, 3_600, 14_000)
        val levels = EqPreset.computeBandLevelsMb(
            preset = EqPreset.ROCK,
            bandCenterFreqHz = centers,
            minMb = -1500,
            maxMb = 1500,
        )
        assertTrue("Expected positive bass boost", levels[0] > 900)
        assertTrue("Expected negative midrange dip", levels[2] < 0)
        assertTrue("Expected positive treble boost", levels[4] > 900)
    }

    @Test
    fun talkPresetEmphasizesVoiceFrequenciesAndCutsSubBass() {
        val centers = intArrayOf(60, 230, 910, 3_600, 14_000)
        val levels = EqPreset.computeBandLevelsMb(
            preset = EqPreset.TALK,
            bandCenterFreqHz = centers,
            minMb = -1200,
            maxMb = 1200,
        )
        assertTrue("Expected sub-bass cut", levels[0] < 0)
        assertTrue("Expected vocal presence boost", levels[2] > 600 && levels[3] > 700)
    }

    @Test
    fun eqInterpolationHandlesArbitraryBandCountsAndClampsToRange() {
        val empty = EqPreset.computeBandLevelsMb(EqPreset.POP, IntArray(0), -1000, 1000)
        assertEquals(0, empty.size)

        val tenBands = intArrayOf(31, 63, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000)
        val levels = EqPreset.computeBandLevelsMb(EqPreset.ROCK, tenBands, -1000, 1000)
        assertEquals(10, levels.size)
        levels.forEach { level ->
            assertTrue("Level $level out of [-1000, 1000]", level in -1000..1000)
        }
        // Below 60Hz clamps to first anchor, above 14kHz clamps to last anchor
        assertEquals(720.toShort(), levels[0])
        assertEquals(680.toShort(), levels[9])
    }

    @Test
    fun reverseGearParserHandlesSupportedActionsAndBooleanExtras() {
        assertNull(ReverseGearIntentParser.parseReverseState(null))
        assertNull(ReverseGearIntentParser.parseReverseState(Intent("com.example.OTHER")))

        val bareOpenHeadunit = Intent(ReverseGearIntentParser.ACTION_OPENHEADUNIT_REVERSE)
        assertEquals(true, ReverseGearIntentParser.parseReverseState(bareOpenHeadunit))

        val bareGeneric = Intent(ReverseGearIntentParser.ACTION_GENERIC_REVERSE)
        assertEquals(true, ReverseGearIntentParser.parseReverseState(bareGeneric))

        val boolTrue = Intent(ReverseGearIntentParser.ACTION_OPENHEADUNIT_REVERSE).apply {
            putExtra("reverse", true)
        }
        assertEquals(true, ReverseGearIntentParser.parseReverseState(boolTrue))

        val boolFalse = Intent(ReverseGearIntentParser.ACTION_GENERIC_REVERSE).apply {
            putExtra("engaged", false)
        }
        assertEquals(false, ReverseGearIntentParser.parseReverseState(boolFalse))
    }

    @Test
    fun reverseGearParserHandlesStringAndIntGearExtras() {
        val gearR = Intent(ReverseGearIntentParser.ACTION_OPENHEADUNIT_REVERSE).apply {
            putExtra("gear", "r")
        }
        assertTrue(ReverseGearIntentParser.parseReverseState(gearR) == true)

        val gearD = Intent(ReverseGearIntentParser.ACTION_OPENHEADUNIT_REVERSE).apply {
            putExtra("gear", "D")
        }
        assertFalse(ReverseGearIntentParser.parseReverseState(gearD) == true)

        val stateOff = Intent(ReverseGearIntentParser.ACTION_GENERIC_REVERSE).apply {
            putExtra("state", "off")
        }
        assertEquals(false, ReverseGearIntentParser.parseReverseState(stateOff))

        val intGearReverse = Intent(ReverseGearIntentParser.ACTION_OPENHEADUNIT_REVERSE).apply {
            putExtra("gear", -1)
        }
        assertEquals(true, ReverseGearIntentParser.parseReverseState(intGearReverse))

        val intGearDrive = Intent(ReverseGearIntentParser.ACTION_OPENHEADUNIT_REVERSE).apply {
            putExtra("gear", 1)
        }
        assertEquals(false, ReverseGearIntentParser.parseReverseState(intGearDrive))

        val intStateEngaged = Intent(ReverseGearIntentParser.ACTION_GENERIC_REVERSE).apply {
            putExtra("state", 1)
        }
        assertEquals(true, ReverseGearIntentParser.parseReverseState(intStateEngaged))

        val intStateCleared = Intent(ReverseGearIntentParser.ACTION_GENERIC_REVERSE).apply {
            putExtra("state", 0)
        }
        assertEquals(false, ReverseGearIntentParser.parseReverseState(intStateCleared))
    }
}
