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
        assertEquals(1.5f, glowGain(null), 0f) // unset: normal
        assertTrue(glowGain("low") < glowGain("normal") && glowGain("normal") < glowGain("high") && glowGain("high") < glowGain("max"))
    }
}
