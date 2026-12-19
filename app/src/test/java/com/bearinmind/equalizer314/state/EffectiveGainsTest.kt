package com.bearinmind.equalizer314.state

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class EffectiveGainsTest {
    private val gains = floatArrayOf(5f, 5f, 4f, -1f, 0f, 0f, 1f, 2f, 2f, 1f)

    @Test fun compareIsFlat() {
        assertArrayEquals(FloatArray(10), EqPreferencesManager.effectiveSimpleGains(gains, true, FloatArray(10) { 3f }), 0f)
    }

    @Test fun noLiftKeepsGains() {
        assertArrayEquals(gains, EqPreferencesManager.effectiveSimpleGains(gains, false, FloatArray(10)), 0f)
    }

    @Test fun liftAddsWithCeiling() {
        val extra = floatArrayOf(6f, 6f, 3.5f, 1f, 0f, 0f, 0f, 0f, 2f, 3f)
        val out = EqPreferencesManager.effectiveSimpleGains(gains, false, extra)
        assertArrayEquals(floatArrayOf(8f, 8f, 7.5f, 0f, 0f, 0f, 1f, 2f, 4f, 4f), out, 0f)
    }
}
