package com.crushlauncher.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaveTest {
    @Test fun crestNeverPassesAThirdAndAHalfOfTheScreen() {
        assertEquals(0.35f, waveCrest(1f, 0, 1f), 1e-5f)
        for (layer in 0..2) for (lvl in listOf(0f, 0.5f, 1f, 5f)) for (shape in listOf(0f, 0.7f, 1f, 3f)) assertTrue(waveCrest(lvl, layer, shape) <= 0.35f + 1e-6f)
        assertTrue(waveCrest(0f, 0, 1f) < 0.05f) // quiet is low
    }

    @Test fun attackIsFasterThanRelease() {
        val up = attackRelease(0f, 1f, 0.033f)
        val down = 1f - attackRelease(1f, 0f, 0.033f)
        assertTrue(up > 3 * down)
        assertEquals(1f, attackRelease(1f, 1f, 0.033f), 0f)
    }

    @Test
    fun glowSensitivityRaisesTheGain() {
        assertEquals(1f, glowGain(null), 0f) // unset: normal
        assertTrue(glowGain("low") < glowGain("normal") && glowGain("normal") < glowGain("high") && glowGain("high") < glowGain("max"))
    }

    @Test
    fun plainColourMixMatchesTheEnds() {
        assertEquals(0x102030, rgbMix(0xFF102030.toInt(), 0xFFF0E0D0.toInt(), 0f))
        assertEquals(0xF0E0D0, rgbMix(0xFF102030.toInt(), 0xFFF0E0D0.toInt(), 1f))
        assertEquals(0x80102030.toInt(), withAlpha(0x102030, 128f / 255f))
    }

    @Test
    fun levelsEaseInAfterPlaybackStarts() {
        val full = AudioLevels(bass = 1f, beat = 1f, bands = listOf(1f, 1f))
        assertEquals(0f, rampLevels(full, 0f).bass, 0f)
        assertTrue(rampLevels(full, 0.5f).bass in 0.4f..0.6f)
        assertEquals(full, rampLevels(full, 1.2f))
    }

    @Test
    fun softKneeNeverClips() {
        assertEquals(0.5f, softKnee(0.5f), 0f)
        assertTrue(softKnee(3f) < 1f && softKnee(3f) > softKnee(1f))
    }
}
