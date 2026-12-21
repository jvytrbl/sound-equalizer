package com.bearinmind.equalizer314.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionPlayingTest {
    private val tiktok = "com.ss.android.ugc.trill"
    private val app = setOf(42969, 43169, 43185, 43193)
    private val playing = setOf(tiktok, "com.spotify.music")

    @Test fun onlyTheStartedPlayerCounts() {
        val started = setOf(43193)
        assertTrue(SessionPlaying.isPlaying(43193, tiktok, playing, started, app))
        assertFalse(SessionPlaying.isPlaying(42969, tiktok, playing, started, app))
        assertFalse(SessionPlaying.isPlaying(43169, tiktok, playing, started, app))
    }

    @Test fun appNotPlayingMeansNoSessionPlays() {
        assertFalse(SessionPlaying.isPlaying(43193, tiktok, setOf("com.spotify.music"), setOf(43193), app))
    }

    @Test fun unknownStatesFallBackToTheApp() {
        assertTrue(SessionPlaying.isPlaying(42969, tiktok, playing, null, app))
        // The dump has states, but none for this app's sessions: can't tell, keep the app rule.
        assertTrue(SessionPlaying.isPlaying(42969, tiktok, playing, setOf(43201), app))
    }

    @Test fun siblingTakesOver() {
        val playingSet = setOf(43193)
        assertTrue(SessionPlaying.replacedBySibling(42969, app) { it in playingSet })
        assertFalse(SessionPlaying.replacedBySibling(43193, app) { it in playingSet })
        assertFalse(SessionPlaying.replacedBySibling(42969, app) { false }) // nobody playing: normal grace applies
    }
}
