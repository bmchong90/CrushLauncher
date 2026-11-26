package com.crushlauncher.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class PickerIndexTest {
    @Test fun movesAndStopsAtTheEnds() {
        assertEquals(1, pickerIndex(0, 1, 5))
        assertEquals(0, pickerIndex(0, -1, 5))
        assertEquals(4, pickerIndex(4, 1, 5))
        assertEquals(2, pickerIndex(3, -1, 5))
    }

    @Test fun emptyAndSingleListsStayAtZero() {
        assertEquals(0, pickerIndex(3, 1, 0))
        assertEquals(0, pickerIndex(0, 1, 1))
    }
}
