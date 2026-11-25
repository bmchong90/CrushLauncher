package com.crushlauncher.content.tvprovider

import com.crushlauncher.content.ContentItem
import com.crushlauncher.content.ContentRow
import org.junit.Assert.assertEquals
import org.junit.Test

class HighlightsTest {
    private fun item(id: Long, pkg: String, image: String? = "u", table: String = TABLE_PREVIEW) =
        ContentItem("tv:$table:$id", "t$id", imageUrl = image, appPackage = pkg)

    private fun row(vararg items: ContentItem, id: String = "r") = ContentRow(id, id, items.toList())
    private fun ids(l: List<ContentItem>) = l.map { it.id.substringAfterLast(':').toLong() }

    @Test fun newestProgramIdFirst() {
        assertEquals(listOf(9L, 5L, 2L), ids(pickHighlights(listOf(row(item(2, "a"), item(9, "a"), item(5, "a"))), false, emptySet())))
    }

    @Test fun perAppCapAndRoundRobin() {
        val rows = listOf(row(*(1L..8L).map { item(it, "a") }.toTypedArray()), row(item(100, "b"), item(101, "b")))
        val out = pickHighlights(rows, false, emptySet())
        assertEquals(listOf(101L, 8L, 100L, 7L, 6L, 5L, 4L), ids(out)) // b leads (newest), a keeps only 5
    }

    @Test fun overallCap() {
        val rows = (1..4).map { a -> row(*(1L..5L).map { item(a * 10 + it, "app$a") }.toTypedArray()) }
        assertEquals(15, pickHighlights(rows, false, emptySet()).size)
        assertEquals(7, pickHighlights(rows, false, emptySet(), cap = 7).size)
    }

    @Test fun skipsItemsWithoutImageAndDisabledApps() {
        val rows = listOf(row(item(1, "a", image = null), item(2, "a"), item(3, "off")))
        assertEquals(listOf(2L), ids(pickHighlights(rows, false, setOf("off"))))
    }

    @Test fun continueWatchingOnlyWhenOnAndComesFirst() {
        val rows = listOf(row(item(50, "a", table = TABLE_WATCH_NEXT), id = "tv-watch-next"), row(item(1, "a")))
        assertEquals(listOf(1L), ids(pickHighlights(rows, false, emptySet())))
        assertEquals(listOf(50L, 1L), ids(pickHighlights(rows, true, emptySet())))
    }

    @Test fun empty() {
        assertEquals(emptyList<ContentItem>(), pickHighlights(emptyList(), true, emptySet()))
        assertEquals(emptyList<ContentItem>(), pickHighlights(listOf(row()), true, emptySet()))
    }
}
