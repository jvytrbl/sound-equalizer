package com.bearinmind.equalizer314.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PlainLabelsTest {

    @Test
    fun nearZeroReadsAsNormal() {
        assertEquals("\u2022", PlainLabels.marks(0f))
        assertEquals("\u2022", PlainLabels.marks(0.4f))
        assertEquals("\u2022", PlainLabels.marks(-0.4f))
    }

    @Test
    fun boostsGrowWithGain() {
        assertEquals("+", PlainLabels.marks(1f))
        assertEquals("++", PlainLabels.marks(3f))
        assertEquals("++", PlainLabels.marks(6.9f))
        assertEquals("+++", PlainLabels.marks(7f))
        assertEquals("+++", PlainLabels.marks(12f))
    }

    @Test
    fun cutsMirrorBoosts() {
        assertEquals("\u2212", PlainLabels.marks(-1f))
        assertEquals("\u2212\u2212", PlainLabels.marks(-3f))
        assertEquals("\u2212\u2212\u2212", PlainLabels.marks(-7f))
    }
}
