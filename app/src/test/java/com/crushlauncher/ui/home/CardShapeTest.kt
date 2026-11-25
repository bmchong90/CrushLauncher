package com.crushlauncher.ui.home

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardShapeTest {
    private val wide = 16f / 9
    private val poster = 1f / 1.441f

    @Test fun wideRowsKeepTodaysHeight() {
        assertEquals(81f, rowHeight(listOf(wide, 1.5f), 144.dp).value, 0.01f)
        assertEquals(81f, rowHeight(emptyList(), 144.dp).value, 0.01f)
    }

    @Test fun squareAndPortraitRowsAreTaller() {
        assertEquals(101.25f, rowHeight(listOf(1f, 4f / 3, wide), 144.dp).value, 0.01f)
        assertEquals(129.6f, rowHeight(listOf(poster, 2f / 3, wide), 144.dp).value, 0.01f)
    }

    @Test fun tiesGoToTheWiderShape() {
        assertEquals(1f, rowFactor(listOf(wide, poster)), 0f)
        assertEquals(1.25f, rowFactor(listOf(1f, poster)), 0f)
    }

    @Test fun fitOnlyWhenTheArtIsFarFromTheDeclaredShape() {
        assertFalse(needsFit(0f, wide)) // not loaded
        assertFalse(needsFit(1.5f, wide)) // 3:2 art on a 16:9 card: crop
        assertFalse(needsFit(4f / 3f, wide)) // YouTube thumbnails
        assertTrue(needsFit(1f, wide)) // square art declared 16:9
        assertTrue(needsFit(wide, poster))
    }
}
