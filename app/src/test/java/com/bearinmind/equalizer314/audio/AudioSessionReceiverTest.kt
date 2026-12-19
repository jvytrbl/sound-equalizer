package com.bearinmind.equalizer314.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioSessionReceiverTest {
    @Test fun packageNames() {
        assertTrue(AudioSessionReceiver.isValidPackageName("com.spotify.music"))
        assertTrue(AudioSessionReceiver.isValidPackageName("com.maxmpz.audioplayer"))
        assertFalse(AudioSessionReceiver.isValidPackageName(""))
        assertFalse(AudioSessionReceiver.isValidPackageName("nodots"))
        assertFalse(AudioSessionReceiver.isValidPackageName("com.evil/../x"))
        assertFalse(AudioSessionReceiver.isValidPackageName("com.a\nb"))
        assertFalse(AudioSessionReceiver.isValidPackageName("com." + "a".repeat(300)))
    }
}
