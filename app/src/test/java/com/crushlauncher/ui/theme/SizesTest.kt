package com.crushlauncher.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class SizesTest {
    @Test fun unknownOrMissingIsMedium() {
        assertEquals(1, sizeIndex(null))
        assertEquals(1, sizeIndex(""))
        assertEquals(1, sizeIndex("huge"))
        assertEquals(0, sizeIndex("small"))
        assertEquals(2, sizeIndex("large"))
    }

    @Test fun sizesMapToTheirValues() {
        val s = crushSizes("small", "large", "x")
        assertEquals(18f, s.title.value, 0f)
        assertEquals(1.28f, s.textScale, 0f)
        assertEquals(23f, crushSizes(null, null, null).title.value, 0f)
        assertEquals(1.12f, crushSizes(null, null, null).textScale, 0f)
        assertEquals(144f, s.card.value, 0f)
        assertEquals(176f, crushSizes(null, null, "large").card.value, 0f)
    }

    @Test fun overallDefaultsToEightyPercent() {
        assertEquals(0.8f, crushSizes(null, null, null).overall, 0f)
        assertEquals(0.8f, crushSizes(null, null, null, "huge").overall, 0f)
        assertEquals(0.7f, crushSizes(null, null, null, "70").overall, 0f)
        assertEquals(0.9f, crushSizes(null, null, null, "90").overall, 0f)
        assertEquals(1f, crushSizes(null, null, null, "100").overall, 0f)
    }
}
