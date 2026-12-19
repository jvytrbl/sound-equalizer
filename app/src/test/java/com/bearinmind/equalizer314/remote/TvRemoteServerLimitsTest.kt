package com.bearinmind.equalizer314.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.io.StringReader

class TvRemoteServerLimitsTest {

    @Test fun readsLinesAndStripsCr() {
        val r = StringReader("{\"cmd\":\"ping\"}\r\nsecond")
        assertEquals("{\"cmd\":\"ping\"}", TvRemoteServer.readBoundedLine(r))
        assertEquals("second", TvRemoteServer.readBoundedLine(r))
        assertNull(TvRemoteServer.readBoundedLine(r))
    }

    @Test(expected = IOException::class)
    fun refusesOverlongLine() {
        TvRemoteServer.readBoundedLine(StringReader("x".repeat(101)), max = 100)
    }

    @Test fun lineAtLimitIsAccepted() {
        assertEquals(100, TvRemoteServer.readBoundedLine(StringReader("y".repeat(100) + "\n"), max = 100)!!.length)
    }

    @Test fun secretCompare() {
        assertTrue(TvRemoteServer.secretEquals("123456", "123456"))
        assertFalse(TvRemoteServer.secretEquals("123456", "123457"))
        assertFalse(TvRemoteServer.secretEquals("", ""))
        assertFalse(TvRemoteServer.secretEquals("12345", "123456"))
    }
}
