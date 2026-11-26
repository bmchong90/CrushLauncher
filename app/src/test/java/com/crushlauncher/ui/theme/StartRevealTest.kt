package com.crushlauncher.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartRevealTest {
    @Test fun placeholderStaysUnseenUntilARealValue() {
        assertFalse(seenReal(false, Color.White, Color.White))
        assertTrue(seenReal(false, Color.Red, Color.White))
    }

    @Test fun onceSeenItStaysSeen() {
        assertTrue(seenReal(true, Color.White, Color.White))
    }
}
