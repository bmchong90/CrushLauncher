package com.crushlauncher.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TileColorTest {
    @Test fun emptyOrTransparentGivesDefault() {
        assertEquals(0xFF1B1B22.toInt(), tileColor(IntArray(0)))
        assertEquals(0xFF1B1B22.toInt(), tileColor(intArrayOf(0x00FFFFFF)))
    }

    @Test fun darkColourIsKept() {
        assertEquals(0xFF102030.toInt(), tileColor(intArrayOf(0xFF102030.toInt(), 0xFF102030.toInt())))
    }

    @Test fun brightColourIsDarkenedKeepingHue() {
        val c = tileColor(intArrayOf(0xFFFFFF00.toInt()))
        val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
        assertTrue(r < 0xFF && r == g && b == 0)
        assertEquals(0xFF, c ushr 24)
    }

    @Test fun averagesPixels() {
        val c = tileColor(intArrayOf(0xFF000000.toInt(), 0xFF402000.toInt()))
        assertEquals(0xFF201000.toInt(), c)
    }
}
