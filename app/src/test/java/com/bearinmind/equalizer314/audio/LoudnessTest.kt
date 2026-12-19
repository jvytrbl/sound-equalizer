package com.bearinmind.equalizer314.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoudnessTest {

    @Test fun noLiftAtOrAboveStart() {
        assertEquals(0f, Loudness.amountDb(1f), 0f)
        assertEquals(0f, Loudness.amountDb(Loudness.START_FRACTION), 0f)
        assertTrue(Loudness.extraFor(0.8f).all { it == 0f })
    }

    @Test fun fullLiftAtBottomAndHalfwayInBetween() {
        assertEquals(Loudness.MAX_DB, Loudness.amountDb(0f), 0.001f)
        assertEquals(Loudness.MAX_DB / 2, Loudness.amountDb(Loudness.START_FRACTION / 2), 0.001f)
    }

    @Test fun badInputIsSafe() {
        assertEquals(0f, Loudness.amountDb(Float.NaN), 0f)
        assertEquals(Loudness.MAX_DB, Loudness.amountDb(-3f), 0.001f)
        assertEquals(0f, Loudness.amountDb(7f), 0f)
    }

    @Test fun liftIsBassAndTrebleOnlyAndRoundedToHalfDb() {
        val e = Loudness.extraFor(0f)
        assertEquals(10, e.size)
        assertEquals(6f, e[0], 0f); assertEquals(6f, e[1], 0f)
        for (i in 4..7) assertEquals(0f, e[i], 0f) // mids untouched
        assertTrue(e[9] > 0f && e[9] < e[0])     // treble smaller than bass
        for (v in e) assertEquals(0f, (v * 2) % 1f, 0f)
    }

    @Test fun combineRespectsCeiling() {
        assertEquals(3f, Loudness.combine(0f, 3f), 0f)
        assertEquals(Loudness.CEILING_DB, Loudness.combine(5f, 6f), 0f)
        assertEquals(10f, Loudness.combine(10f, 6f), 0f) // a louder preset is left as is
        assertEquals(-4f, Loudness.combine(-4f, 0f), 0f)
    }

    @Test fun fractionOfVolumeRange() {
        assertEquals(0.5f, Loudness.fraction(8, 0, 16), 0.0001f)
        assertEquals(1f, Loudness.fraction(3, 5, 5), 0f)
        assertFalse(Loudness.fraction(-2, 0, 10) < 0f)
    }
}
