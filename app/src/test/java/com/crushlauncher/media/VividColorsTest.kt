package com.crushlauncher.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VividColorsTest {
    private fun px(r: Int, g: Int, b: Int, n: Int) = IntArray(n) { (0xFF shl 24) or (r shl 16) or (g shl 8) or b }

    @Test fun greysAndDarksAreIgnored() {
        assertTrue(vividColors(px(128, 128, 128, 50) + px(30, 5, 5, 50) + px(200, 190, 185, 50)).isEmpty())
    }

    @Test fun redHeavyImageYieldsRedFirstAndBoosted() {
        val out = vividColors(px(200, 40, 40, 80) + px(40, 60, 200, 20))
        assertEquals(2, out.size)
        assertTrue(out[0].red > out[0].green && out[0].red > out[0].blue)
        assertTrue(out[1].blue > out[1].red)
        for (c in out) {
            val hi = maxOf(c.red, c.green, c.blue); val lo = minOf(c.red, c.green, c.blue)
            assertTrue(hi >= 0.89f)
            assertTrue((hi - lo) / hi >= 0.64f)
        }
    }
}
