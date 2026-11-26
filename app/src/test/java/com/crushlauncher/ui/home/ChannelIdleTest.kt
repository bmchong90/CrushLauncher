package com.crushlauncher.ui.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelIdleTest {
    @Test fun fadesOnlyWithFocusAfterTheQuietTime() {
        assertFalse(shouldFade(true, IDLE_FADE_MS - 1))
        assertTrue(shouldFade(true, IDLE_FADE_MS))
        assertFalse(shouldFade(false, IDLE_FADE_MS * 2))
    }

    @Test fun firstKeyWhileFadedOnlyWakes() {
        assertTrue(wakeConsumesKey(true))
        assertFalse(wakeConsumesKey(false))
    }
}
