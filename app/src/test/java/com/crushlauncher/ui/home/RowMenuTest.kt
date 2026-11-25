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

    @Test fun valuesStepAndWrap() {
        assertEquals("small", stepValue(SizeValues, ""))
        assertEquals("", stepValue(SizeValues, "large"))
        assertEquals("cards", stepValue(StyleValues, ""))
        assertEquals("", stepValue(StyleValues, "icons"))
        assertEquals("cards", stepValue(StyleValues, "bogus")) // unknown counts as the default
    }
}
