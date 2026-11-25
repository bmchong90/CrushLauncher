package com.crushlauncher.dream

import com.crushlauncher.dream.savers.driftAt
import org.junit.Assert.assertTrue
import org.junit.Test

class DriftTest {
    @Test
    fun staysInBoundsAndMoves() {
        val samples = (0L..86_400_000L step 37_123L).map(::driftAt)
        assertTrue(samples.all { it.x in 0f..1f && it.y in 0f..1f && it.alpha in 0.3f..1f })
        assertTrue(samples.map { it.x }.distinct().size > 100)
        assertTrue(driftAt(0).x != driftAt(30_000).x)
    }
}
