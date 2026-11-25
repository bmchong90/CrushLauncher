package com.crushlauncher.dream

import com.crushlauncher.dream.savers.saverSpot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class SaverSpotTest {
    @Test fun spotsAreInRangeAndCycle() {
        for (i in 0 until 16) {
            val (x, y) = saverSpot(i)
            assertTrue(x in 0f..1f && y in 0f..1f)
        }
        assertEquals(saverSpot(3), saverSpot(11))
        assertEquals(saverSpot(0), saverSpot(-8))
    }

    @Test fun consecutiveSpotsAreFarApart() {
        for (i in 0 until 16) {
            val a = saverSpot(i); val b = saverSpot(i + 1)
            assertNotEquals(a, b)
            assertTrue(hypot(a.first - b.first, a.second - b.second) > 0.4f)
        }
    }
}
