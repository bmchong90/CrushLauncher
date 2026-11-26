package com.crushlauncher.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HaloTest {
    private val bands = floatArrayOf(0.9f, 0.2f, 0.5f, 0.1f)

    @Test fun repeatsFiveTimes() {
        assertEquals(0f, stretchPos(0f, 5), 1e-5f)
        assertEquals(0.5f, stretchPos(0.1f, 5), 1e-4f)
        assertEquals(0.5f, stretchPos(0.7f, 5), 1e-4f)
    }

    @Test fun lowToHighAcrossAStretch() {
        assertEquals(0.9f, spectrumLevel(0f, 5, bands), 1e-4f)
        assertEquals(0.2f, spectrumLevel(0.2f / 3f, 5, bands), 1e-4f) // pos 1/3 = band 1
    }

    @Test fun continuousAtSeams() {
        for (s in 1..5) {
            val e = 1e-4f
            val before = spectrumLevel(s / 5f - e, 5, bands)
            val after = spectrumLevel(s / 5f + e, 5, bands)
            assertTrue("seam $s", kotlin.math.abs(before - after) < 0.01f)
        }
    }

    @Test fun reachGrowsWithLevel() {
        assertEquals(4.5f, haloReach(0f), 1e-5f)
        assertEquals(20f, haloReach(1f), 1e-5f)
        assertEquals(20f, haloReach(2f), 1e-5f)
    }
}
