package com.crushlauncher.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlowTest {
    @Test fun vividPixelsWinAndAreBrightened() {
        val c = glowColor(IntArray(100) { if (it < 80) 0xFF808080.toInt() else 0xFF600000.toInt() })
        assertEquals(235, (c shr 16) and 0xFF)
        assertTrue(((c shr 8) and 0xFF) < 40 && (c and 0xFF) < 40)
    }

    @Test fun greyBlackAndEmptyPicturesGlowSoftWhite() {
        val white = 0xFFDCDCE0.toInt()
        assertEquals(white, glowColor(IntArray(0)))
        assertEquals(white, glowColor(IntArray(9) { 0xFF000000.toInt() }))
        assertEquals(white, glowColor(IntArray(9) { 0xFF909090.toInt() }))
        assertEquals(white, glowColor(IntArray(9) { 0x00FF0000 })) // see-through
    }
}
