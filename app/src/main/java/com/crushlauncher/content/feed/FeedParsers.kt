package com.crushlauncher.content.feed

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import javax.xml.parsers.DocumentBuilderFactory

private const val MAX_SUMMARY = 300
private const val MAX_ITEMS = 30

private val tagRe = Regex("<[^>]*>")
private val imgTagRe = Regex("""<img\b[^>]*>""", RegexOption.IGNORE_CASE)
private val srcRe = Regex("""(?<![\w-])src\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
private val sizeRe = Regex("""(?<![\w-])(?:width|height)\s*=\s*["']?(\d+)""", RegexOption.IGNORE_CASE)
private val numEntity = Regex("&#(x?)([0-9a-fA-F]+);")
private val metaRe = Regex("""<meta\b[^>]*>""", RegexOption.IGNORE_CASE)
private val metaKeyRe = Regex("""(?:property|name)\s*=\s*["'](?:og:image(?::secure_url)?|twitter:image)["']""", RegexOption.IGNORE_CASE)
private val metaContentRe = Regex("""content\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)

/** Images in an HTML fragment, in order; a width or height under 40 is a tracking pixel or an icon. */
internal fun htmlImages(html: String): List<String> = imgTagRe.findAll(html).mapNotNull { m ->
    val tag = m.value
    if (sizeRe.findAll(tag).any { it.groupValues[1].toInt() < 40 }) return@mapNotNull null
    srcRe.find(tag)?.groupValues?.get(1)?.let { unescape(it).trim() }
}.toList()

/** The page's og:image (or twitter:image), made absolute over https; null when there is none. */
internal fun parseOgImage(html: String): String? = metaRe.findAll(html).firstNotNullOfOrNull { m ->
    if (!metaKeyRe.containsMatchIn(m.value)) return@firstNotNullOfOrNull null
    metaContentRe.find(m.value)?.groupValues?.get(1)?.let { unescape(it).trim() }
        ?.let { if (it.startsWith("//")) "https:$it" else it }?.takeIf { it.startsWith("https://") }
}

/** Drops tags, decodes the common entities, collapses whitespace and trims to [max]. */
internal fun cleanText(html: String, max: Int = MAX_SUMMARY): String {
    val s = unescape(tagRe.replace(html, " ")).replace(Regex("\\s+"), " ").trim()
    return if (s.length > max) s.take(max - 1).trimEnd() + "…" else s
}

/** The common HTML entities; &amp; last so "&amp;lt;" stays "&lt;". */
internal fun unescape(text: String): String = numEntity.replace(text) { m ->
    val cp = m.groupValues[2].toIntOrNull(if (m.groupValues[1].isEmpty()) 10 else 16)
    if (cp != null && cp in 1..0x10FFFF) String(Character.toChars(cp)) else " "
}.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

/**
 * Epoch ms, or 0 (undated: sorts last, shows no age). A date over 15 minutes ahead counts as undated too: feeds that keep
 * re-stamping an evergreen page (AllSides) otherwise pin it to the front as "now" forever. 15 minutes allows for clock skew.
 */
internal fun parseDate(s: String?, now: Long = System.currentTimeMillis()): Long {
    val t = s?.trim().orEmpty()
    if (t.isEmpty()) return 0
    val ms = runCatching { ZonedDateTime.parse(t, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(t).toInstant().toEpochMilli() }.getOrNull()
        ?: return 0
    return if (ms - now > FUTURE_SKEW_MS) 0 else ms
}

private const val FUTURE_SKEW_MS = 15 * 60_000L

private fun Element.kids(name: String): List<Element> =
    (0 until childNodes.length).map { childNodes.item(it) }
        .filter { it.nodeType == Node.ELEMENT_NODE && it.nodeName == name }.map { it as Element }

private fun Element.text(vararg names: String): String? =
    names.firstNotNullOfOrNull { n -> kids(n).firstOrNull()?.textContent?.trim()?.takeIf { it.isNotEmpty() } }

private fun Element.descendants(name: String): List<Element> =
    getElementsByTagName(name).let { l -> (0 until l.length).map { l.item(it) as Element } }

private fun isHttp(u: String?) = u != null && u.startsWith("https://") // cleartext is allowed app-wide only for the LAN hub

/** RSS 2.0 and Atom. Never throws: unreadable input is an empty list. */
fun parseFeed(xml: String, sourceId: String, sourceName: String): List<FeedItem> = try {
    val f = DocumentBuilderFactory.newInstance()
    // Hardening; not every parser knows every feature (Android's does not resolve external entities anyway).
    runCatching { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
    runCatching { f.setFeature("http://xml.org/sax/features/external-general-entities", false) }
    runCatching { f.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
    runCatching { f.isXIncludeAware = false }
    f.isExpandEntityReferences = false
    val doc = f.newDocumentBuilder().parse(InputSource(StringReader(xml.trimStart('﻿', ' ', '\n', '\r', '\t'))))
    val nodes = doc.getElementsByTagName("item").let { if (it.length > 0) it else doc.getElementsByTagName("entry") }
    (0 until nodes.length).mapNotNull { entry(nodes.item(it) as Element, sourceId, sourceName) }.take(MAX_ITEMS)
} catch (e: Exception) {
    emptyList()
}

/** Google News headlines end in " - Outlet": the headline without it, and the outlet (null when there is none). */
internal fun splitOutlet(title: String): Pair<String, String?> {
    val i = title.lastIndexOf(" - ")
    if (i <= 0 || i + 3 >= title.length) return title to null
    return title.substring(0, i).trim() to title.substring(i + 3).trim()
}

private fun entry(e: Element, sourceId: String, sourceName: String): FeedItem? {
    val link = e.kids("link").firstNotNullOfOrNull { l ->
        // Atom: <link href=.. rel="alternate"/>; RSS: <link>text</link>
        if (l.hasAttribute("href")) l.getAttribute("href").takeIf { l.getAttribute("rel").let { r -> r.isEmpty() || r == "alternate" } }
        else l.textContent.trim().takeIf { it.isNotEmpty() }
    } ?: return null
    val rawTitle = cleanText(e.text("title") ?: "", 200)
    val (title, outlet) = if (link.startsWith("https://news.google.com/")) splitOutlet(rawTitle) else rawTitle to null
    if (title.isEmpty() || !isHttp(link)) return null
    val rawBody = e.text("description", "summary", "content", "content:encoded") ?: ""
    val images = buildList {
        e.descendants("media:content").forEach { m ->
            val type = m.getAttribute("type")
            val medium = m.getAttribute("medium")
            if (medium == "image" || type.startsWith("image") || (medium.isEmpty() && type.isEmpty())) add(m.getAttribute("url"))
        }
        e.descendants("media:thumbnail").forEach { add(it.getAttribute("url")) }
        e.kids("enclosure").filter { it.getAttribute("type").startsWith("image") }.forEach { add(it.getAttribute("url")) }
        listOf("content:encoded", "description", "summary", "content").forEach { n ->
            e.kids(n).forEach { b -> addAll(htmlImages(b.textContent)) }
        }
    }
    // hnrss gives a link dump and Google News repeats the headline; neither is a summary.
    val summary = cleanText(rawBody).takeUnless { it.startsWith("Article URL:") || it.startsWith(title.take(20)) } ?: ""
    return FeedItem(
        id = link, title = title, summary = summary, url = link, imageUrl = images.firstOrNull { isHttp(it) },
        sourceId = sourceId, sourceName = outlet ?: sourceName,
        publishedAt = parseDate(e.text("pubDate", "published", "updated", "dc:date")),
    )
}

private val lenient = Json { ignoreUnknownKeys = true }

private fun JsonElement?.str(key: String) =
    (this as? JsonObject)?.get(key)?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }

private fun JsonElement?.obj(key: String) = (this as? JsonObject)?.get(key) as? JsonObject

/** Bluesky AppView `feed[]` of `post` views (getAuthorFeed / getFeed). Never throws. */
fun parseBluesky(body: String, sourceId: String): List<FeedItem> = try {
    val feed = lenient.parseToJsonElement(body).jsonObject["feed"]?.jsonArray ?: JsonArray(emptyList())
    feed.mapNotNull { it.obj("post")?.let { p -> blueskyPost(p, sourceId) } }.take(MAX_ITEMS)
} catch (e: Exception) {
    emptyList()
}

private fun blueskyPost(p: JsonObject, sourceId: String): FeedItem? {
    val author = p.obj("author")
    val handle = author.str("handle") ?: return null
    val rkey = p.str("uri")?.substringAfterLast('/')?.takeIf { it.isNotEmpty() } ?: return null
    val embed = p.obj("embed")
    val ext = embed.obj("external")
    val text = p.obj("record").str("text")?.trim().orEmpty()
    val first = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
    val title = first.ifEmpty { ext.str("title").orEmpty() }.let { if (it.length > 140) it.take(139).trimEnd() + "…" else it }
    if (title.isEmpty()) return null
    val summary = if (text.length > title.length) cleanText(text) else cleanText(ext.str("description").orEmpty())
    val image = (embed?.get("images") as? JsonArray)?.firstOrNull().str("thumb") ?: ext.str("thumb") ?: embed.str("thumbnail")
    val url = "https://bsky.app/profile/$handle/post/$rkey"
    return FeedItem(
        id = url, title = title, summary = summary, url = url, imageUrl = image?.takeIf { isHttp(it) },
        sourceId = sourceId, sourceName = author.str("displayName")?.takeIf { it.isNotBlank() } ?: handle,
        publishedAt = parseDate(p.obj("record").str("createdAt") ?: p.str("indexedAt")),
    )
}
