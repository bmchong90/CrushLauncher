package com.crushlauncher.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StrongHitTest {
    @Test fun steadyMusicStaysCalm() {
        var h = 0f
        repeat(300) { h = strongHit(h, 0.5f, 0.35f, 0.48f, 0.033f) }
        assertEquals(0f, h, 0f)
    }

    @Test fun beatEnvelopeTriggers() = assertEquals(1f, strongHit(0f, 0.4f, 0.95f, 0.4f, 0.033f), 0f)

    @Test fun bassJumpOverItsAverageTriggers() = assertTrue(strongHit(0f, 0.8f, 0.2f, 0.4f, 0.033f) > 0.9f)

    @Test fun relaxesInAboutASecond() {
        var h = 1f
        var t = 0f
        while (h > 0f && t < 3f) { h = strongHit(h, 0.3f, 0.1f, 0.3f, 0.033f); t += 0.033f }
        assertTrue(t in 0.6f..1.0f)
    }
}
