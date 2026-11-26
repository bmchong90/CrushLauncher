package com.crushlauncher.apps

import com.crushlauncher.data.AppRow
import org.junit.Assert.assertEquals
import org.junit.Test

class AppOrderingTest {
    private val rows = listOf(AppRow("1", "A", listOf("x")), AppRow("2", "B", emptyList()), AppRow("3", "C", emptyList()))

    @Test fun toggleAddsAndRemoves() {
        assertEquals(listOf("a", "b"), toggleFavorite(listOf("a"), "b"))
        assertEquals(listOf("a"), toggleFavorite(listOf("a", "b"), "b"))
    }

    @Test fun moveAmongShownClampsAtEnds() {
        val l = listOf("a", "b", "c")
        val all = l.toSet()
        assertEquals(listOf("b", "a", "c"), moveAmong(l, all, "b", -1))
        assertEquals(l, moveAmong(l, all, "a", -1))
        assertEquals(listOf("a", "c", "b"), moveAmong(l, all, "b", 1))
        assertEquals(l, moveAmong(l, all, "c", 1))
        assertEquals(l, moveAmong(l, all, "zzz", 1))
    }

    @Test fun moveAmongStepsOverHidden() {
        val l = listOf("a", "x", "b", "c") // x is hidden
        val shown = setOf("a", "b", "c")
        assertEquals(listOf("b", "a", "x", "c"), moveAmong(l, shown, "b", -1)) // one visible place: before a
        assertEquals(listOf("x", "b", "a", "c"), moveAmong(l, shown, "a", 1)) // after b
    }

    @Test fun recentsDedupeOrderAndCap() {
        assertEquals(listOf("c", "a", "b"), recordRecent(listOf("a", "b", "c"), "c"))
        assertEquals(listOf("n", "a"), recordRecent(listOf("a", "b", "c"), "n", cap = 2))
        assertEquals(12, recordRecent((1..20).map { "p$it" }, "new").size)
    }

    @Test fun rowEdits() {
        assertEquals(listOf("x", "y"), toggleInRow(rows, "1", "y")[0].packages)
        assertEquals(emptyList<String>(), toggleInRow(rows, "1", "x")[0].packages)
        assertEquals("Z", renameRow(rows, "2", "Z")[1].name)
        assertEquals(listOf("1", "3"), deleteRow(rows, "2").map { it.id })
        assertEquals(listOf("2", "1", "3"), moveRow(rows, "1", 1).map { it.id })
        assertEquals(listOf("1", "2", "3"), moveRow(rows, "1", -1).map { it.id })
        assertEquals(rows, moveRow(rows, "nope", 1))
    }
}
