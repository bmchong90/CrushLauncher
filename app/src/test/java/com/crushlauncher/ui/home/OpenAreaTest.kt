package com.crushlauncher.ui.home

import com.crushlauncher.content.feed.FeedItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAreaTest {
    private fun item(src: String, n: Int, at: Long) = FeedItem("$src$n", "$src$n", "", "$src$n", null, src, src, at)

    @Test fun pageMixesSourcesNewestFirstAndWraps() {
        val a = listOf(item("a", 1, 100), item("a", 2, 90), item("a", 3, 80))
        val b = listOf(item("b", 1, 95), item("b", 2, 10))
        val c = listOf(item("c", 1, 99))
        // pool in turn: a1 c1 b1 a2 b2 a3 ... never three from one source on the first page
        assertEquals(listOf("a1", "c1", "b1"), pickHeadlines(listOf(a, b, c), 0).map { it.id })
        assertEquals(listOf("a2", "a3", "b2"), pickHeadlines(listOf(a, b, c), 1).map { it.id }.sorted())
        assertEquals(pickHeadlines(listOf(a, b, c), 0), pickHeadlines(listOf(a, b, c), 2)) // 6 items: page 2 wraps to page 0
        assertTrue(pickHeadlines(emptyList(), 0).isEmpty())
        assertEquals(1, pickHeadlines(listOf(c), 5).size)
    }
}
