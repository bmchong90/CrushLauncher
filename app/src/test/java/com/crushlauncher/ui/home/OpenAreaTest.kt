package com.crushlauncher.ui.home

import com.crushlauncher.content.feed.FeedItem
import com.crushlauncher.content.feed.FeedSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAreaTest {
    private fun item(src: String, n: Int, at: Long, summary: String = "s") = FeedItem("$src$n", "$src$n", summary, "$src$n", null, src, src, at)
    private fun src(id: String, type: String = "rss") = FeedSource(id, id, type, "v")
    private fun ids(s: List<FeedSource>, m: Map<String, List<FeedItem>>, count: Int = 8) = pickArticles(s, m, count).map { it.id }

    @Test fun mixesSourcesNewestFirstAndCaps() {
        val m = mapOf("a" to listOf(item("a", 1, 100), item("a", 2, 90), item("a", 3, 80)), "b" to listOf(item("b", 1, 95), item("b", 2, 10)), "c" to listOf(item("c", 1, 99)))
        val s = listOf(src("a"), src("b"), src("c"))
        assertEquals(listOf("a1", "c1", "b1", "a2", "b2", "a3"), ids(s, m)) // in turn, never one source in a row
        assertEquals(listOf("a1", "c1"), ids(s, m, 2))
        assertTrue(pickArticles(s, emptyMap()).isEmpty())
    }

    @Test fun rssOnlyUnlessThereIsNone() {
        val m = mapOf("a" to listOf(item("a", 1, 10)), "x" to listOf(item("x", 1, 99)))
        assertEquals(listOf("a1"), ids(listOf(src("a"), src("x", "bluesky")), m))
        assertEquals(listOf("x1"), ids(listOf(src("a"), src("x", "bluesky")), mapOf("x" to m.getValue("x"))))
    }

    @Test fun summaryBeatsNewer() {
        val m = mapOf("a" to listOf(item("a", 1, 100, summary = ""), item("a", 2, 50), item("a", 3, 60)))
        assertEquals(listOf("a3", "a2", "a1"), ids(listOf(src("a")), m))
    }

    @Test fun completeArticlesComeFirstAcrossSources() {
        val m = mapOf("a" to listOf(item("a", 1, 100, summary = "")), "b" to listOf(item("b", 1, 50), item("b", 2, 40)))
        assertEquals(listOf("b1", "b2", "a1"), ids(listOf(src("a"), src("b")), m))
    }

    @Test fun bbcThumbnailsAreRewrittenToLarger() {
        assertEquals("https://ichef.bbci.co.uk/ace/standard/800/cpsprodpb/x.jpg", hiResImage("https://ichef.bbci.co.uk/ace/standard/240/cpsprodpb/x.jpg"))
        assertEquals("https://img.example.com/240/x.jpg", hiResImage("https://img.example.com/240/x.jpg"))
    }
}
