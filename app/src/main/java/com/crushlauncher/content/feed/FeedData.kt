package com.crushlauncher.content.feed

import android.util.Log
import com.crushlauncher.ui.widgets.httpGet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "FeedData"
private const val EVERY_MS = 15 * 60_000L
private const val RETRY_MS = 2 * 60_000L // after a failure: the TV often boots before the network is up
const val FEED_ALL = "all"
private const val UA = "CrushLauncher/1.0 (Android TV launcher; reads public feeds)"
private const val BSKY = "https://public.api.bsky.app/xrpc/app.bsky.feed."
private const val HOT = "at://did:plc:z72i7hdynmk6r22z27h6tvur/app.bsky.feed.generator/whats-hot"

/** Process-level cache so the feed shows its last items the moment it reappears. */
object FeedData {
    /** Items for one source, newest request's result; an empty list means "asked, got nothing". */
    private val _items = MutableStateFlow<Map<String, List<FeedItem>>>(emptyMap())
    val items: StateFlow<Map<String, List<FeedItem>>> = _items

    /** Selected chip, kept here so it survives the section leaving composition. */
    val selected = MutableStateFlow(FEED_ALL)

    // When each source may be asked again.
    // The key includes the value, so editing a source's feed URL means a fresh fetch.
    private val nextAt = ConcurrentHashMap<String, Long>()

    /** Counts manual reloads; the Home carousel goes back to its first article on each. */
    val reloads = MutableStateFlow(0)

    /** Settings' "Load new articles": asks every source now, past the throttle. */
    suspend fun reload(sources: List<FeedSource>) {
        sources.forEach { nextAt.remove("${it.id}|${it.value}") }
        refresh(sources)
        reloads.value++
    }

    suspend fun refresh(sources: List<FeedSource>) {
        val now = System.currentTimeMillis()
        val due = sources.filter { now >= (nextAt["${it.id}|${it.value}"] ?: 0L) }
        if (due.isEmpty()) return fillImages(sources) // keeps working through the imageless ones between fetches
        due.forEach { nextAt["${it.id}|${it.value}"] = now + RETRY_MS }
        val fresh = try {
            coroutineScope { due.map { s -> async { s.id to fetch(s) } }.awaitAll() }
        } catch (e: CancellationException) {
            due.forEach { nextAt.remove("${it.id}|${it.value}") } // no answer yet: do not let the throttle hide the retry
            throw e
        }
        due.zip(fresh).forEach { (s, r) -> if (r.second.isNotEmpty()) nextAt["${s.id}|${s.value}"] = now + EVERY_MS }
        // A failed fetch keeps what we had.
        _items.value = _items.value + fresh.filter { (id, list) -> list.isNotEmpty() || id !in _items.value }
        fillImages(sources)
    }

    /**
     * Gives imageless articles the page's og:image: cached ones at once, and up to [OG_PER_REFRESH] new lookups per call, taken
     * from each source's first few imageless items in round-robin so the headlines about to be shown get theirs first.
     */
    private suspend fun fillImages(sources: List<FeedSource>) {
        val rssIds = sources.filter { it.type == "rss" }.map { it.id }.toSet()
        val held = _items.value
        val ranked = held.filterKeys { it in rssIds }.values.map { l ->
            l.filter { it.imageUrl == null && it.url.startsWith("https://") && !ogCache.containsKey(it.url) }
                .sortedWith(compareBy({ it.summary.isBlank() }, { -it.publishedAt })).take(OG_PER_SOURCE)
        }
        val todo = (0 until OG_PER_SOURCE).flatMap { n -> ranked.mapNotNull { it.getOrNull(n) } }.take(OG_PER_REFRESH)
        if (todo.isNotEmpty()) withContext(Dispatchers.IO) { todo.map { i -> async { rememberOg(i.url, fetchOgImage(i.url)) } }.awaitAll() }
        patchImages()
    }

    /** The article about to be shown: its og:image looked up now, if it has no image and was never looked up. */
    suspend fun ensureImage(i: FeedItem) {
        if (i.imageUrl != null || !i.url.startsWith("https://") || ogCache.containsKey(i.url)) return
        rememberOg(i.url, withContext(Dispatchers.IO) { fetchOgImage(i.url) })
        patchImages()
    }

    private fun withCache(i: FeedItem) = if (i.imageUrl == null) ogCache[i.url]?.takeIf { it.isNotEmpty() }?.let { i.copy(imageUrl = it) } ?: i else i

    private fun patchImages() = _items.update { m -> m.mapValues { (_, l) -> l.map(::withCache) }.takeIf { it != m } ?: m }

    /** What the chip [selected] shows; null while nothing has been fetched for it yet. */
    fun itemsFor(selected: String, sources: List<FeedSource>, all: Map<String, List<FeedItem>>): List<FeedItem>? =
        if (selected == FEED_ALL) {
            sources.mapNotNull { all[it.id] }.takeIf { it.isNotEmpty() || sources.isEmpty() }?.let { mergeItems(it) }
        } else all[selected]?.let { mergeItems(listOf(it), perSource = 40) }
}

private const val OG_PER_REFRESH = 10
private const val OG_PER_SOURCE = 3
private const val OG_MAX_BYTES = 200_000

/** article url to og:image; "" means looked up, none found. In memory only. */
internal val ogCache = ConcurrentHashMap<String, String>()

/** Caches only a real answer ("" = page fetched, no tag); null (error/non-2xx) stays uncached so it retries. Cleared past 500 to stay bounded. */
internal fun rememberOg(url: String, result: String?) {
    if (result == null) return
    if (ogCache.size > 500) ogCache.clear()
    ogCache[url] = result
}

/** The article page's og:image, "" if fetched with none, null on failure. Short timeouts, https only, and only the first 200 kB (the meta tags are in the head). */
internal fun fetchOgImage(url: String): String? = try {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 4_000
        c.readTimeout = 4_000
        c.setRequestProperty("User-Agent", UA)
        if (c.responseCode !in 200..299) null
        else c.inputStream.use { input ->
            val buf = ByteArray(OG_MAX_BYTES)
            var n = 0
            while (n < buf.size) { val r = input.read(buf, n, buf.size - n); if (r < 0) break; n += r }
            parseOgImage(String(buf, 0, n, Charsets.UTF_8)).orEmpty()
        }
    } finally {
        c.disconnect()
    }
} catch (e: Exception) {
    null
}

/** One source's items. Any failure (offline, 403/429, bad body) is an empty list. */
internal suspend fun fetch(s: FeedSource): List<FeedItem> = withContext(Dispatchers.IO) {
    try {
        val v = s.value.trim()
        when (s.type) {
            "rss" -> parseFeed(httpGet(v, UA), s.id, s.name)
            "reddit" -> parseFeed(httpGet("https://www.reddit.com/r/${v.removePrefix("r/")}/.rss", UA), s.id, s.name)
            "bluesky" -> {
                val url = if (v == "whats-hot") "${BSKY}getFeed?feed=$HOT&limit=20"
                else "${BSKY}getAuthorFeed?actor=${URLEncoder.encode(v.removePrefix("@"), "UTF-8")}&limit=20"
                parseBluesky(httpGet(url, UA), s.id)
            }
            else -> emptyList()
        }.map { it.copy(category = s.category) }
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Log.w(TAG, "${s.name} failed: ${e.message}")
        emptyList()
    }
}
