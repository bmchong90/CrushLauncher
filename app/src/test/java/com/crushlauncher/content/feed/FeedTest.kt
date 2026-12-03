package com.crushlauncher.content.feed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedTest {
    private val rss = """<?xml version="1.0" encoding="UTF-8"?>
<rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/" xmlns:content="http://purl.org/rss/1.0/modules/content/">
<channel><title>T</title>
<item>
  <title><![CDATA[Thumb &amp; story]]></title>
  <description><![CDATA[Leaked <b>data</b> reveal&nbsp;things &amp; more.]]></description>
  <link>https://example.com/a?x=1&amp;y=2</link>
  <pubDate>Wed, 25 Nov 2026 00:56:51 GMT</pubDate>
  <media:thumbnail width="240" height="135" url="https://img.example.com/t.jpg"/>
</item>
<item>
  <title>Enclosure story</title>
  <description>Plain text</description>
  <link>https://example.com/b</link>
  <pubDate>Tue, 24 Nov 2026 16:09:29 -0500</pubDate>
  <enclosure url="https://img.example.com/e.png" type="image/png" length="1"/>
</item>
<item>
  <title>Html image story</title>
  <description>&lt;p&gt;&lt;img src="https://img.example.com/i.jpg"&gt; Body text&lt;/p&gt;</description>
  <link>https://example.com/c</link>
</item>
<item>
  <title>No date no image</title>
  <link>https://example.com/d</link>
</item>
<item><title>No link</title></item>
<item>
  <title>Hn</title>
  <description><![CDATA[<p>Article URL: <a href="https://x.y">https://x.y</a></p>]]></description>
  <link>https://x.y</link>
</item>
</channel></rss>"""

    @Test fun rss() {
        val r = parseFeed(rss, "s", "Src")
        assertEquals(5, r.size) // the item without a link is dropped
        assertEquals("Thumb & story", r[0].title)
        assertEquals("Leaked data reveal things & more.", r[0].summary)
        assertEquals("https://example.com/a?x=1&y=2", r[0].url)
        assertEquals("https://img.example.com/t.jpg", r[0].imageUrl)
        assertEquals(1_795_568_211_000L, r[0].publishedAt)
        assertEquals("Src", r[0].sourceName)
        assertEquals("https://img.example.com/e.png", r[1].imageUrl)
        assertEquals(1_795_554_569_000L, r[1].publishedAt)
        assertEquals("https://img.example.com/i.jpg", r[2].imageUrl)
        assertEquals("Body text", r[2].summary)
        assertEquals(0L, r[2].publishedAt)
        assertNull(r[3].imageUrl)
        assertEquals("", r[3].summary)
        assertEquals("", r[4].summary) // hnrss link dump
    }

    @Test fun summaryThatRepeatsTheHeadlineIsDropped() {
        val xml = "<rss><channel><item><title>Big storm hits the coast - BBC</title><link>https://a.b/c</link><description>&lt;ol&gt;&lt;li&gt;Big storm hits the coast&lt;/li&gt;&lt;/ol&gt;</description></item></channel></rss>"
        assertEquals("", parseFeed(xml, "s", "S")[0].summary)
    }

    @Test fun longSummaryIsTrimmed() {
        val xml = "<rss><channel><item><title>t</title><link>https://a.b/c</link><description>${"word ".repeat(200)}</description></item></channel></rss>"
        val s = parseFeed(xml, "s", "S")[0].summary
        assertTrue(s.length <= 300 && s.endsWith("…"))
    }

    @Test fun atom() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
<feed xmlns="http://www.w3.org/2005/Atom">
<title>r/news</title>
<entry>
  <title>Reddit post</title>
  <link href="https://www.reddit.com/r/news/comments/1/post/"/>
  <updated>2026-11-25T08:00:00+00:00</updated>
  <content type="html">&lt;table&gt;&lt;tr&gt;&lt;td&gt;&lt;a href="x"&gt;&lt;img src="https://i.redd.it/p.jpg" /&gt;&lt;/a&gt;&lt;/td&gt;&lt;td&gt;Some body&lt;/td&gt;&lt;/tr&gt;&lt;/table&gt;</content>
</entry>
<entry>
  <title>Undated</title>
  <link rel="alternate" href="https://example.com/u"/>
  <link rel="replies" href="https://example.com/replies"/>
  <summary>Sum</summary>
</entry>
</feed>"""
        val r = parseFeed(xml, "r", "News")
        assertEquals(2, r.size)
        assertEquals("https://i.redd.it/p.jpg", r[0].imageUrl)
        assertEquals("Some body", r[0].summary)
        assertEquals(1_795_593_600_000L, r[0].publishedAt)
        assertEquals("https://example.com/u", r[1].url)
        assertEquals(0L, r[1].publishedAt)
        assertEquals("Sum", r[1].summary)
    }

    @Test fun badInput() {
        assertTrue(parseFeed("not xml", "s", "S").isEmpty())
        assertTrue(parseFeed("", "s", "S").isEmpty())
        assertTrue(parseFeed("""<?xml version="1.0"?><!DOCTYPE x [<!ENTITY e SYSTEM "file:///etc/passwd">]><rss><channel><item><title>&e;</title><link>https://a.b</link></item></channel></rss>""", "s", "S").isEmpty())
        assertTrue(parseBluesky("{}", "b").isEmpty())
        assertTrue(parseBluesky("garbage", "b").isEmpty())
    }

    @Test fun bluesky() {
        val json = """{"feed":[
          {"post":{"uri":"at://did:plc:abc/app.bsky.feed.post/3kxyz","author":{"handle":"a.bsky.social","displayName":"Ann"},
            "record":{"text":"First line\nmore detail here","createdAt":"2026-11-25T07:20:46.351Z"},
            "embed":{"${'$'}type":"app.bsky.embed.images#view","images":[{"thumb":"https://cdn.bsky.app/img/t.jpg","fullsize":"https://cdn.bsky.app/img/f.jpg"}]},
            "indexedAt":"2026-11-25T07:20:47.043Z"}},
          {"post":{"uri":"at://did:plc:def/app.bsky.feed.post/3kabc","author":{"handle":"b.bsky.social"},
            "record":{"text":"Link post","createdAt":"2026-11-25T05:54:59.140Z"},
            "embed":{"${'$'}type":"app.bsky.embed.external#view","external":{"uri":"https://e.com","title":"T","description":"Ext desc","thumb":"https://cdn.bsky.app/img/x.jpg"}}}},
          {"post":{"uri":"at://did:plc:ghi/app.bsky.feed.post/3kno","author":{"handle":"c.bsky.social"},"record":{"text":""}}},
          {"nonsense":1}
        ]}"""
        val r = parseBluesky(json, "bsky")
        assertEquals(2, r.size)
        assertEquals("First line", r[0].title)
        assertEquals("First line more detail here", r[0].summary)
        assertEquals("Ann", r[0].sourceName)
        assertEquals("https://bsky.app/profile/a.bsky.social/post/3kxyz", r[0].url)
        assertEquals("https://cdn.bsky.app/img/t.jpg", r[0].imageUrl)
        assertEquals(1_795_591_246_351L, r[0].publishedAt)
        assertEquals("b.bsky.social", r[1].sourceName) // no display name: the handle
        assertEquals("Ext desc", r[1].summary)
        assertEquals("https://cdn.bsky.app/img/x.jpg", r[1].imageUrl)
    }

    private val now = 1_800_000_000_000L
    private val h = 3_600_000L
    private fun item(url: String, ageH: Long, src: String = "s", cat: String = "") =
        FeedItem(url, url, "", url, null, src, src, now - ageH * h, cat)

    @Test fun merge() {
        val a = listOf(item("u1", 5), item("u2", 1), item("dup", 9))
        val b = listOf(item("dup", 0, "b"), item("u3", 3, "b"))
        assertEquals(listOf("dup", "u2", "u3", "u1"), mergeItems(listOf(a, b), now = now).map { it.url })
        assertEquals("b", mergeItems(listOf(a, b), now = now).first().sourceId) // the newest copy of a duplicate wins
        val many = listOf((1..60).map { item("m$it", 1) })
        assertEquals(40, mergeItems(many, perSource = 60, now = now).size)
        assertEquals(15, mergeItems(many, now = now).size)
        assertEquals("m1", mergeItems(many, now = now).first().url) // per source = feed order, first 15
    }

    @Test fun oldItemsAreSkippedUnlessTooFewRemain() {
        val fresh = (1..10).map { item("f$it", 2L) }
        val old = (1..5).map { item("o$it", 40L + it) }
        assertEquals(10, mergeItems(listOf(fresh, old).mapIndexed { i, l -> l.map { it.copy(sourceId = "s$i") } }, now = now).size)
        val few = listOf(fresh.take(4).map { it.copy(sourceId = "a") }, old.map { it.copy(sourceId = "b") })
        val r = mergeItems(few, now = now).map { it.url }
        assertEquals(9, r.size) // 4 fresh topped up with the 5 newest old ones, all that exist
        assertEquals(setOf("o1", "o2", "o3", "o4", "o5"), r.filter { it.startsWith("o") }.toSet())
        assertEquals(3, mergeItems(listOf(listOf(item("x", 50), item("y", 60), item("z", 70))), now = now).size)
    }

    @Test fun noSourceThreeInARow() {
        val a = (1..5).map { item("a$it", it.toLong(), "a") }
        val b = (1..3).map { item("b$it", 10L + it, "b") }
        val ids = mergeItems(listOf(a, b), now = now).map { it.sourceId }
        assertEquals(8, ids.size)
        assertTrue(ids.windowed(3).none { w -> w.all { it == w[0] } })
        // nothing else to interleave: the rule yields rather than dropping items
        assertEquals(5, mergeItems(listOf(a), now = now).size)
    }

    @Test fun canadaItemWithinTheFirstThree() {
        val world = (1..6).flatMap { n -> listOf("w", "x").map { s -> item("$s$n", n.toLong(), s, "World") } }
        val ca = listOf(item("c1", 20, "c", CANADA), item("c2", 21, "c", CANADA))
        val top = mergeItems(listOf(world.filter { it.sourceId == "w" }, world.filter { it.sourceId == "x" }, ca), now = now).take(3)
        assertTrue(top.any { it.category == CANADA })
        assertEquals(0, mergeItems(listOf(world), now = now).count { it.category == CANADA })
    }

    @Test fun age() {
        val now = 10_000_000_000L
        assertEquals("", relativeAge(0, now))
        assertEquals("now", relativeAge(now - 30_000, now))
        assertEquals("now", relativeAge(now + 5_000, now))
        assertEquals("5m", relativeAge(now - 5 * 60_000, now))
        assertEquals("2h", relativeAge(now - 150 * 60_000, now))
        assertEquals("3d", relativeAge(now - 3 * 24 * 3_600_000L, now))
        assertEquals("2mo", relativeAge(now - 65 * 24 * 3_600_000L, now))
    }

    @Test fun futureDatesCountAsUndated() {
        val now = java.time.OffsetDateTime.parse("2026-12-03T05:00:00Z").toInstant().toEpochMilli()
        // AllSides re-stamps an evergreen page an hour or so ahead
        assertEquals(0L, parseDate("Wed, 02 Dec 2026 22:20:18 -0800", now))
        assertEquals(now + 10 * 60_000, parseDate("2026-12-03T05:10:00Z", now)) // small clock skew is kept
        assertEquals(now - 3_600_000, parseDate("Wed, 02 Dec 2026 23:00:00 -0500", now))
        assertEquals(0L, parseDate("not a date", now))
    }

    @Test fun sourcesRoundTrip() {
        val list = listOf(FeedSource("1", "Mine", "reddit", "worldnews"), FeedSource("2", "Feed", "rss", "https://a.b/rss"))
        assertEquals(list, parseSources(encodeSources(list)))
        assertEquals(DEFAULT_FEED_SOURCES, parseSources(DEFAULT_SOURCES_JSON))
        assertEquals(emptyList<FeedSource>(), parseSources("[]"))
        assertEquals(DEFAULT_FEED_SOURCES, parseSources("{corrupt"))
        val disabled = list.map { it.copy(enabled = false) }
        assertEquals(emptyList<FeedSource>(), parseSources(encodeSources(disabled)))
        assertEquals(disabled, parseSources(encodeSources(disabled), all = true))
        assertEquals(DEFAULT_FEED_SOURCES, parseSources(""))
        assertEquals(list.take(1), parseSources("""[{"id":"1","name":"Mine","type":"reddit","value":"worldnews"},{"id":"2","name":"x","type":"twitter","value":"y"}]"""))
    }

    @Test
    fun googleNewsOutletMovesFromHeadlineToSource() {
        assertEquals("Big story here" to "The Outlet", splitOutlet("Big story here - The Outlet"))
        assertEquals("A - B story" to "Outlet", splitOutlet("A - B story - Outlet"))
        assertEquals("No outlet" to null, splitOutlet("No outlet"))
        val xml = """<rss><channel><item><title>Big story - The Outlet</title><link>https://news.google.com/rss/articles/x</link></item>
            <item><title>Kept - as is</title><link>https://example.com/y</link></item></channel></rss>"""
        val items = parseFeed(xml, "g", "Google News")
        assertEquals("Big story", items[0].title)
        assertEquals("The Outlet", items[0].sourceName)
        assertEquals("Kept - as is", items[1].title)
        assertEquals("Google News", items[1].sourceName)
    }

    @Test fun oldDefaultsMigrateAndKnownFeedsGetACategory() {
        val old = listOf(
            FeedSource("gnews", "Google News", "rss", "https://news.google.com/rss?hl=en-US&gl=US&ceid=US:en"),
            FeedSource("bbc", "BBC World", "rss", "https://feeds.bbci.co.uk/news/world/rss.xml"),
            FeedSource("npr", "NPR News", "rss", "https://feeds.npr.org/1001/rss.xml"),
            FeedSource("hn", "Hacker News", "rss", "https://hnrss.org/frontpage"),
            FeedSource("bsky-hot", "Bluesky What's Hot", "bluesky", "whats-hot"),
        )
        assertEquals(DEFAULT_FEED_SOURCES, parseSources(encodeSources(old)))
        assertTrue(DEFAULT_FEED_SOURCES.none { it.id == "gnews" })
        // an edited list stays, with categories filled in where the feed is a known default
        val mine = old.drop(1) + FeedSource("mine", "Mine", "rss", "https://a.b/rss")
        val r = parseSources(encodeSources(mine))
        assertEquals(mine.map { it.id }, r.map { it.id })
        assertEquals(listOf("World", "World", "Tech", "Social", ""), r.map { it.category })
        // old JSON without the new fields still loads
        assertEquals("", parseSources("""[{"id":"1","name":"M","type":"reddit","value":"x"}]""")[0].category)
    }

    @Test fun imagesInHtmlSkipPixelsAndDecodeEntities() {
        val html = """<p><img src="https://t.example/p.gif" width="1" height="1"><img data-src="https://x/lazy.jpg" src="https://i.example/a.jpg?x=1&amp;y=2" width="620"></p>"""
        assertEquals(listOf("https://i.example/a.jpg?x=1&y=2"), htmlImages(html))
        val xml = "<rss><channel><item><title>t</title><link>https://a.b/c</link><description>&lt;img src=&quot;https://i.example/p.gif&quot; width=&quot;1&quot;&gt;&lt;img src=&quot;https://i.example/ok.jpg&quot;&gt;Hi</description></item></channel></rss>"
        val i = parseFeed(xml, "s", "S")[0]
        assertEquals("https://i.example/ok.jpg", i.imageUrl)
        assertEquals("Hi", i.summary)
    }

    @Test fun ogImage() {
        val page = """<html><head><meta property="og:title" content="T"><meta content="https://img.example/o.jpg?a=1&amp;b=2" property="og:image"></head>"""
        assertEquals("https://img.example/o.jpg?a=1&b=2", parseOgImage(page))
        assertEquals("https://img.example/t.jpg", parseOgImage("""<meta name="twitter:image" content="//img.example/t.jpg">"""))
        assertNull(parseOgImage("""<meta property="og:image" content="http://insecure/o.jpg">"""))
        assertNull(parseOgImage("<html></html>"))
    }

    @Test
    fun ogLookupFailureIsNotCached() {
        rememberOg("https://t/err", null)
        rememberOg("https://t/none", "")
        assertTrue(!ogCache.containsKey("https://t/err"))
        assertEquals("", ogCache["https://t/none"])
    }
}
