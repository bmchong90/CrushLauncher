package com.crushlauncher.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
        assertEquals(24f, s.title.value, 0f)
        assertEquals(1.15f, s.textScale, 0f)
        assertEquals(144f, s.card.value, 0f)
        assertEquals(176f, crushSizes(null, null, "large").card.value, 0f)
    }

    @Test fun referenceSizeKeepsTheTunedFractions() {
        val (large, small) = heroFractions(176f, 1f, 540f)
        assertEquals(0.55f, large, 1e-6f)
        assertEquals(0.36f, small, 1e-6f)
    }

    @Test fun smallerCardsGiveTheHeroTheSavedRowHeight() {
        val (large, small) = heroFractions(144f, 1f, 540f)
        val saved = (176f - 144f) * 9f / 16f // dp per row
        assertEquals(0.55f + saved / 540f, large, 1e-6f)
        assertEquals(0.36f + 2 * saved / 540f, small, 1e-6f)
    }

    @Test fun largerTextTakesFromTheHero() {
        assertTrue(heroFractions(176f, 1.15f, 540f).second < 0.36f)
    }
}
