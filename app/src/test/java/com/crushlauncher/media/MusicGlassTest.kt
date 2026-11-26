package com.crushlauncher.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicGlassTest {
    @Test fun oneTurnInTenSeconds() {
        var d = 0f
        repeat(100) { d = advanceSpin(d, 0.1f, 0f) }
        assertEquals(0f, d, 0.01f) // 360 wraps to 0 (or 360 minus rounding)
    }

    @Test fun levelNudgesSpeedSlightly() {
        val slow = advanceSpin(0f, 0.1f, 0f)
        val fast = advanceSpin(0f, 0.1f, 1f)
        assertTrue(fast > slow && fast < slow * 1.5f)
        assertEquals(slow, advanceSpin(0f, 5f, 0f) , 3.6f) // a long gap is clamped to 0.1 s
    }

    @Test fun arcPeaksAtCentreAndWraps() {
        assertEquals(0.35f, arcAlpha(0f, 0.08f, 0.35f), 1e-4f)
        assertEquals(0.35f, arcAlpha(1f, 0.08f, 0.35f), 1e-4f)
        assertEquals(0.08f, arcAlpha(0.5f, 0.08f, 0.35f), 1e-4f)
        assertEquals(arcAlpha(0.1f, 0f, 1f), arcAlpha(-0.1f, 0f, 1f), 1e-4f)
    }

    @Test fun peekAndShift() {
        assertEquals(20.9f, peekHeight(190f), 0.01f)
        assertEquals(0f, pageShift(0f, 200f), 0f)
        assertEquals(-100f, pageShift(0.5f, 200f), 1e-4f)
        assertEquals(-200f, pageShift(2f, 200f), 0f)
    }

    @Test
    fun rimHighlightPeaksAtTheCornerAndWraps() {
        assertEquals(1f, rimBump(0f), 1e-6f)
        assertEquals(0f, rimBump(0.2f), 0f)
        assertEquals(rimBump(0.05f), rimBump(-0.95f), 1e-5f) // a full turn away is the same place
    }
}
