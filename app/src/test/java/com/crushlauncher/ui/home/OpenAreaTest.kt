package com.crushlauncher.ui.home

import com.crushlauncher.content.feed.FeedItem
import com.crushlauncher.content.feed.FeedSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAreaTest {
    private fun item(src: String, n: Int, at: Long, summary: String = "s") = FeedItem("$src$n", "$src$n", summary, "$src$n", null, src, src, at)
    private fun src(id: String, type: String = "rss") = FeedSource(id, id, type, "v")
    private val now = 1_000L // every test item is fresh unless a test says otherwise
    private fun ids(s: List<FeedSource>, m: Map<String, List<FeedItem>>, count: Int = 50) = pickArticles(s, m, count, now).map { it.id }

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

    @Test fun poolHoldsFiftySpreadAcrossSources() {
        val s = listOf("a", "b", "c", "d").map { src(it) }
        val m = s.associate { x -> x.id to (1..20).map { item(x.id, it, 1000L - it * 10 - x.id.first().code) } }
        val picked = pickArticles(s, m, now = now)
        assertEquals(50, picked.size)
        assertEquals(4, picked.map { it.sourceId }.toSet().size)
        assertTrue(picked.groupingBy { it.sourceId }.eachCount().values.all { it in 12..13 }) // round-robin, not one source's run
    }

    @Test fun staleArticlesDropOutUnlessTooFewAreFresh() {
        val day = 24 * 3_600_000L
        val t = 10 * day
        // 12 fresh, plus an old one with a summary and image that used to sit up front for days
        val m = mapOf("a" to (1..12).map { item("a", it, t - it * 60_000L) }, "old" to listOf(item("old", 1, t - 3 * day)))
        val s = listOf(src("a"), src("old"))
        assertTrue("old1" !in pickArticles(s, m, now = t).map { it.id })
        // only 2 fresh: topped up to 10 with the newest stale ones, oldest last to go
        val few = mapOf("a" to (1..2).map { item("a", it, t - it) }, "b" to (1..12).map { item("b", it, t - 2 * day - it) })
        val picked = pickArticles(listOf(src("a"), src("b")), few, now = t).map { it.id }
        assertEquals(10, picked.size)
        assertEquals((1..8).map { "b$it" }.toSet(), picked.filter { it.startsWith("b") }.toSet())
        // undated counts as fresh
        assertEquals(listOf("u0"), pickArticles(listOf(src("u")), mapOf("u" to listOf(item("u", 0, 0))), now = t).map { it.id })
    }

    @Test fun bbcThumbnailsAreRewrittenToLarger() {
        assertEquals("https://ichef.bbci.co.uk/ace/standard/800/cpsprodpb/x.jpg", hiResImage("https://ichef.bbci.co.uk/ace/standard/240/cpsprodpb/x.jpg"))
        assertEquals("https://img.example.com/240/x.jpg", hiResImage("https://img.example.com/240/x.jpg"))
    }
}
