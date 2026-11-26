package com.crushlauncher.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RowMenuTest {
    @Test fun actionsFitTheRowKind() {
        assertTrue(rowActions(RowKind.Favorites).isEmpty()) // nothing to move or hide: no menu
        assertEquals(listOf(RowAct.MoveUp, RowAct.MoveDown, RowAct.Delete), rowActions(RowKind.Custom))
        assertEquals(listOf(RowAct.MoveUp, RowAct.MoveDown, RowAct.HideRow), rowActions(RowKind.Channel))
        for (k in listOf(RowKind.Recent, RowKind.WatchNext, RowKind.Feed)) assertEquals(listOf(RowAct.HideRow), rowActions(k))
    }

    @Test fun barCentresOnTheRowAndStaysOnScreen() {
        assertEquals(300f, barTop(center = 400f, height = 200f, screen = 1080f, margin = 24f), 0f)
        assertEquals(24f, barTop(center = 50f, height = 200f, screen = 1080f, margin = 24f), 0f) // near the top
        assertEquals(856f, barTop(center = 1000f, height = 200f, screen = 1080f, margin = 24f), 0f) // near the bottom
        assertEquals(24f, barTop(center = 500f, height = 2000f, screen = 1080f, margin = 24f), 0f) // taller than the screen
    }
}
