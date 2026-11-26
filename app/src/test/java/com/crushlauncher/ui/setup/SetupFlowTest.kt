package com.crushlauncher.ui.setup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SetupFlowTest {
    private val s = SETUP_STEPS

    @Test fun nextPreviousAndEnds() {
        assertEquals(SetupStep.Stocks, stepAfter(s, SetupStep.Location))
        assertEquals(SetupStep.Location, stepBefore(s, SetupStep.Stocks))
        assertEquals(SetupStep.Stocks, stepBefore(s, SetupStep.Listings))
        assertEquals(SetupStep.Location, stepBefore(s, SetupStep.Location)) // Back on the first step stays
        assertNull(stepAfter(s, s.last())) // past the last step: finished
        assertEquals(6, s.size)
        assertEquals(SetupStep.Extras, stepAfter(s, SetupStep.Music))
        assertEquals(SetupStep.Look, stepAfter(s, SetupStep.Extras))
    }
}
