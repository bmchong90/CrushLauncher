package com.crushlauncher.ui.home

import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelIdleTest {
    @Test fun fadesOnlyWithFocusAfterTheQuietTime() {
        assertFalse(shouldFade(true, IDLE_FADE_MS - 1))
        assertTrue(shouldFade(true, IDLE_FADE_MS))
        assertFalse(shouldFade(false, IDLE_FADE_MS * 2))
    }

    @Test fun dpadAndOkOnlyWake_backAndMediaActAtOnce() {
        assertTrue(wakeSwallows(Key.DirectionLeft))
        assertTrue(wakeSwallows(Key.DirectionCenter))
        assertTrue(wakeSwallows(Key.Enter))
        assertFalse(wakeSwallows(Key.Back))
        assertFalse(wakeSwallows(Key.MediaPlayPause))
        assertFalse(wakeSwallows(Key.MediaNext))
    }
}
