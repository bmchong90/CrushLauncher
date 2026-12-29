package com.crushlauncher.ui.home

import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelIdleTest {
    @Test fun firstOkAndItsRepeatsOnlyWakeThenTheNextPressLaunches() {
        val keys = AppsWakeKey()
        assertTrue(keys.consume(Key.DirectionCenter, down = true, asleep = true))
        assertTrue(keys.consume(Key.DirectionCenter, down = true, asleep = false))
        assertTrue(keys.consume(Key.DirectionCenter, down = false, asleep = false))
        assertFalse(keys.consume(Key.DirectionCenter, down = true, asleep = false))
        assertFalse(keys.consume(Key.Back, down = true, asleep = true))
        assertFalse(keys.consume(Key.MediaPlayPause, down = true, asleep = true))
    }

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
