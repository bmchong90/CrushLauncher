package com.crushlauncher.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RowMenuTest {
    @Test fun actionsFitTheRowKind() {
        assertTrue(RowAct.Style in rowActions(RowKind.Favorites) && RowAct.Details !in rowActions(RowKind.Favorites))
        assertTrue(RowAct.Rename in rowActions(RowKind.Custom) && RowAct.Rename !in rowActions(RowKind.Recent))
        assertTrue(RowAct.TurnOffApp in rowActions(RowKind.Channel) && RowAct.TurnOffApp !in rowActions(RowKind.WatchNext))
        assertFalse(RowAct.MoveUp in rowActions(RowKind.Feed))
        RowKind.values().forEach { assertEquals(RowAct.Size, rowActions(it).first()) }
    }

    @Test fun hideAndTurnOffComeAfterMoveAndSettingsIsLast() {
        val tail = listOf(RowAct.HideRow, RowAct.TurnOffApp, RowAct.Delete, RowAct.Settings)
        RowKind.values().forEach { k ->
            val a = rowActions(k)
            val firstTail = a.indexOfFirst { it in tail }.takeIf { it >= 0 } ?: a.size
            assertTrue(a.indexOf(RowAct.MoveUp) < firstTail && a.indexOf(RowAct.MoveDown) < firstTail)
            if (RowAct.Settings in a) assertEquals(RowAct.Settings, a.last())
        }
    }

    @Test fun barCentresOnTheRowAndStaysOnScreen() {
        assertEquals(300f, barTop(center = 400f, height = 200f, screen = 1080f, margin = 24f), 0f)
        assertEquals(24f, barTop(center = 50f, height = 200f, screen = 1080f, margin = 24f), 0f) // near the top
        assertEquals(856f, barTop(center = 1000f, height = 200f, screen = 1080f, margin = 24f), 0f) // near the bottom
        assertEquals(24f, barTop(center = 500f, height = 2000f, screen = 1080f, margin = 24f), 0f) // taller than the screen
    }

    @Test fun valuesStepAndWrap() {
        assertEquals("small", stepValue(SizeValues, ""))
        assertEquals("", stepValue(SizeValues, "large"))
        assertEquals("cards", stepValue(StyleValues, ""))
        assertEquals("", stepValue(StyleValues, "icons"))
        assertEquals("cards", stepValue(StyleValues, "bogus")) // unknown counts as the default
    }
}
