package com.crushlauncher.content.feed

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class FeedItem(
    val id: String,
    val title: String,
    val summary: String,
    val url: String,
    val imageUrl: String?,
    val sourceId: String,
    val sourceName: String,
    val publishedAt: Long, // epoch millis, 0 when the feed gave no date
    val category: String = "", // the source's category, set when fetched
)

/**
 * [type] is "rss" (value = feed URL), "bluesky" (value = handle or "whats-hot") or "reddit" (value = subreddit).
 * [enabled] is the per-category switch in settings; parseSources drops disabled sources so nothing else has to know.
 */
@Serializable
data class FeedSource(
    val id: String, val name: String, val type: String, val value: String,
    val category: String = "", val enabled: Boolean = true,
)

val FEED_TYPES = listOf("rss", "bluesky", "reddit")

const val CANADA = "Canada"
const val OTHER = "Other"
val FEED_CATEGORIES = listOf(CANADA, "World", "Tech", "AI & Design", "Balanced", "Social")

private fun rss(id: String, name: String, url: String, cat: String) = FeedSource(id, name, "rss", url, cat)

val DEFAULT_FEED_SOURCES = listOf(
    rss("cbc", "CBC Top Stories", "https://www.cbc.ca/webfeed/rss/rss-topstories", CANADA),
    rss("cbc-tor", "CBC Toronto", "https://www.cbc.ca/webfeed/rss/rss-canada-toronto", CANADA),
    rss("globe", "Globe and Mail", "https://www.theglobeandmail.com/arc/outboundfeeds/rss/category/canada/", CANADA),
    rss("star", "Toronto Star", "https://www.thestar.com/search/?f=rss&t=article&c=news*&l=50&s=start_time&sd=desc", CANADA),
    rss("global", "Global News", "https://globalnews.ca/feed/", CANADA),
    rss("guardian", "The Guardian", "https://www.theguardian.com/world/rss", "World"),
    rss("bbc", "BBC World", "https://feeds.bbci.co.uk/news/world/rss.xml", "World"),
    rss("nyt", "NYT World", "https://rss.nytimes.com/services/xml/rss/nyt/World.xml", "World"),
    rss("aljazeera", "Al Jazeera", "https://www.aljazeera.com/xml/rss/all.xml", "World"),
    rss("npr", "NPR News", "https://feeds.npr.org/1001/rss.xml", "World"),
    rss("verge", "The Verge", "https://www.theverge.com/rss/index.xml", "Tech"),
    rss("ars", "Ars Technica", "https://feeds.arstechnica.com/arstechnica/index", "Tech"),
    rss("hn", "Hacker News", "https://hnrss.org/frontpage", "Tech"),
    rss("simon", "Simon Willison", "https://simonwillison.net/atom/everything/", "AI & Design"),
    rss("latent", "Latent Space", "https://www.latent.space/feed", "AI & Design"),
    rss("pragmatic", "The Pragmatic Engineer", "https://newsletter.pragmaticengineer.com/feed", "AI & Design"),
    rss("smashing", "Smashing Magazine", "https://www.smashingmagazine.com/feed/", "AI & Design"),
    rss("verge-ai", "The Verge AI", "https://www.theverge.com/rss/ai-artificial-intelligence/index.xml", "AI & Design"),
    rss("hf", "Hugging Face", "https://huggingface.co/blog/feed.xml", "AI & Design"),
    rss("allsides", "AllSides", "https://www.allsides.com/rss/news", "Balanced"),
    FeedSource("bsky-hot", "Bluesky What's Hot", "bluesky", "whats-hot", "Social"),
)

/** The list shipped before categories existed; a saved list with exactly these ids was never edited. */
private val OLD_DEFAULT_IDS = setOf("gnews", "bbc", "npr", "hn", "bsky-hot")

private val json = Json { ignoreUnknownKeys = true }

fun encodeSources(list: List<FeedSource>): String = json.encodeToString(list)

val DEFAULT_SOURCES_JSON = encodeSources(DEFAULT_FEED_SOURCES)

/**
 * A corrupt blob falls back to the defaults; an empty list is a valid choice (the user removed everything). An untouched old
 * default list becomes the new defaults; any other list keeps its sources and learns the category of known feeds.
 * Disabled sources are left out unless [all] (the settings screen shows them).
 */
fun parseSources(blob: String, all: Boolean = false): List<FeedSource> {
    val list = runCatching { json.decodeFromString<List<FeedSource>>(blob) }.getOrNull()
        ?.filter { it.id.isNotBlank() && it.type in FEED_TYPES && it.value.isNotBlank() }
        ?: return DEFAULT_FEED_SOURCES
    if (list.map { it.id }.toSet() == OLD_DEFAULT_IDS) return DEFAULT_FEED_SOURCES
    val known = DEFAULT_FEED_SOURCES.associate { it.value to it.category }
    return list.map { if (it.category.isEmpty()) it.copy(category = known[it.value].orEmpty()) else it }.filter { all || it.enabled }
}

/** "now", "5m", "2h", "3d", "2mo"; blank when the date is unknown. */
fun relativeAge(publishedAt: Long, now: Long): String {
    if (publishedAt <= 0) return ""
    val min = (now - publishedAt) / 60_000
    return when {
        min < 1 -> "now"
        min < 60 -> "${min}m"
        min < 24 * 60 -> "${min / 60}h"
        min < 30 * 24 * 60 -> "${min / (24 * 60)}d"
        else -> "${min / (30 * 24 * 60)}mo"
    }
}

internal const val FRESH_MS = 36 * 3_600_000L
internal const val MIN_FRESH = 10

/**
 * Newest first, one entry per URL, [perSource] from each list so a chatty source cannot crowd out the rest, then [cap].
 * Items over 36 hours old are skipped (topped up with the newest older ones when fewer than 10 are fresh), no source
 * appears three times in a row, and a Canada item is among the first three when there is one.
 */
fun mergeItems(lists: List<List<FeedItem>>, perSource: Int = 15, cap: Int = 40, now: Long = System.currentTimeMillis()): List<FeedItem> {
    val all = lists.flatMap { it.take(perSource) }.sortedByDescending { it.publishedAt }.distinctBy { it.url }
    // An undated item (0) cannot be judged, so it counts as fresh; it sorts last anyway.
    val (fresh, old) = all.partition { it.publishedAt == 0L || now - it.publishedAt <= FRESH_MS }
    val pool = (fresh + old.take((MIN_FRESH - fresh.size).coerceAtLeast(0))).toMutableList()
    val out = ArrayList<FeedItem>()
    while (pool.isNotEmpty() && out.size < cap) {
        val needCanada = out.size == 2 && out.none { it.category == CANADA } && pool.any { it.category == CANADA }
        fun wanted(i: FeedItem) = !needCanada || i.category == CANADA
        fun run3(i: FeedItem) = out.size >= 2 && out[out.size - 1].sourceId == i.sourceId && out[out.size - 2].sourceId == i.sourceId
        // shortcut: greedy by recency, so a long tail of one source can still end in a run; fine for a headline rotation.
        // When only one source is left the run rule cannot hold; take it anyway.
        pool.remove((pool.firstOrNull { wanted(it) && !run3(it) } ?: pool.firstOrNull { wanted(it) } ?: pool.first()).also { out += it })
    }
    return out
}
