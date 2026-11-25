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
)

/** [type] is "rss" (value = feed URL), "bluesky" (value = handle or "whats-hot") or "reddit" (value = subreddit). */
@Serializable
data class FeedSource(val id: String, val name: String, val type: String, val value: String)

val FEED_TYPES = listOf("rss", "bluesky", "reddit")

val DEFAULT_FEED_SOURCES = listOf(
    FeedSource("gnews", "Google News", "rss", "https://news.google.com/rss?hl=en-US&gl=US&ceid=US:en"),
    FeedSource("bbc", "BBC World", "rss", "https://feeds.bbci.co.uk/news/world/rss.xml"),
    FeedSource("npr", "NPR News", "rss", "https://feeds.npr.org/1001/rss.xml"),
    FeedSource("hn", "Hacker News", "rss", "https://hnrss.org/frontpage"),
    FeedSource("bsky-hot", "Bluesky What's Hot", "bluesky", "whats-hot"),
)

private val json = Json { ignoreUnknownKeys = true }

fun encodeSources(list: List<FeedSource>): String = json.encodeToString(list)

val DEFAULT_SOURCES_JSON = encodeSources(DEFAULT_FEED_SOURCES)

/** A corrupt blob falls back to the defaults; an empty list is a valid choice (the user removed everything). */
fun parseSources(blob: String): List<FeedSource> =
    runCatching { json.decodeFromString<List<FeedSource>>(blob) }.getOrNull()
        ?.filter { it.id.isNotBlank() && it.type in FEED_TYPES && it.value.isNotBlank() }
        ?: DEFAULT_FEED_SOURCES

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

/** Newest first, one entry per URL, [perSource] from each list so a chatty source cannot crowd out the rest, then [cap]. */
fun mergeItems(lists: List<List<FeedItem>>, perSource: Int = 15, cap: Int = 40): List<FeedItem> =
    lists.flatMap { it.take(perSource) }.sortedByDescending { it.publishedAt }.distinctBy { it.url }.take(cap)
