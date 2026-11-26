package com.crushlauncher.media.viz

/** The setting's untouched value; it means "play the default list". */
internal const val DEFAULT_ISSUE = "https://driftmagarchive.com/drift-tengoku/2006-11/"
internal val DEFAULT_ISSUES = listOf(
    DEFAULT_ISSUE,
    "https://driftmagarchive.com/drift-tengoku/2004-09/",
    "https://driftmagarchive.com/drift-tengoku/2003-10/",
    "https://driftmagarchive.com/drift-tengoku/1999-02/",
    "https://driftmagarchive.com/drift-tengoku/1997-05/",
    "https://driftmagarchive.com/drift-tengoku/2013-10/",
    "https://driftmagarchive.com/option/1999-12/",
    "https://driftmagarchive.com/d-car/2003-11/",
    "https://driftmagarchive.com/d-car/2004-07/",
    "https://driftmagarchive.com/battle-magazine/1997-03/",
    "https://driftmagarchive.com/young-version/1998-04/",
    "https://driftmagarchive.com/young-version/1999-08/",
    "https://driftmagarchive.com/rev-speed/2007-03/",
    "https://driftmagarchive.com/hyper-rev/2007-05-vol120-skyline-gtr-no6/",
    "https://driftmagarchive.com/cartop/1999-05-evo-mark-ii-chaser-cresta/",
)
private const val SITE = "https://driftmagarchive.com"
// The issue folder may be nested (newer issues: /media/issues/<magazine>/<issue>/pages/...); the release query is reused as given.
private val PAGE = Regex("""/media/issues/([^"'\s<>?]+?)/pages/(\d+)\.webp(?:\?release=([^"'\s<>&]+))?""")
private val PAGE_LINK = Regex("""/page-(\d+)/""")

/** Issues to play, in order and looping: the default five, or just the one the user set. */
internal fun issuePlaylist(setting: String) = if (setting.isBlank() || setting == DEFAULT_ISSUE) DEFAULT_ISSUES else listOf(setting)

/** Left and right page of spread [index] when read right to left: the cover alone on the left, then the earlier page on the right and the next on the left. */
internal fun sides(spread: List<Int>, index: Int): Pair<Int?, Int?> =
    if (index == 0) spread.firstOrNull() to null else spread.getOrNull(1) to spread.firstOrNull()

/** Only the archive's own pages are fetched: the setting is free text. */
internal fun isIssueUrl(url: String) = Regex("""^https://(www\.)?driftmagarchive\.com/\S+$""").matches(url.trim())

/**
 * Absolute URLs of every page image of the issue, in page order, or empty when the HTML has no page image.
 * The page count is the highest N of the `/<mag>/<yyyy-mm>/page-N/` links; the images follow one numbering pattern.
 */
internal fun pageUrls(html: String): List<String> {
    val found = PAGE.findAll(html).toList()
    val slug = found.firstOrNull()?.groupValues?.get(1) ?: return emptyList()
    val count = (PAGE_LINK.findAll(html).map { it.groupValues[1] } + found.filter { it.groupValues[1] == slug }.map { it.groupValues[2] })
        .mapNotNull { it.toIntOrNull() }.maxOrNull()?.coerceAtMost(MAX_PAGES) ?: return emptyList()
    val release = found.first().groupValues[3].ifEmpty { "issues-" + slug.replace('/', '-') }
    return (1..count).map { "$SITE/media/issues/$slug/pages/${it.toString().padStart(4, '0')}.webp?release=$release" }
}

/** Page indexes per spread: the cover alone, then facing pairs (a last odd page stands alone). */
internal fun spreads(pages: Int): List<List<Int>> =
    if (pages <= 0) emptyList() else listOf(listOf(0)) + (1 until pages).chunked(2)

/** Wait before retry number [failures] (1-based) of a load that failed: 5 s, doubling, at most 5 min. */
internal fun retryDelayMs(failures: Int): Long = (5_000L shl (failures - 1).coerceIn(0, 6)).coerceAtMost(300_000L)

internal const val MAX_PAGES = 500 // a malformed page link must not make a million URLs
internal const val SPREAD_MS = 30_000L
internal const val COVER_MS = 5_000L
internal const val SHEET_SCALE = 1.08f // the spread is a little larger than the screen: room to drift

/** Drift direction of spread [n], cycling down, right, up, left: the sheet moves by this sign along each axis. */
internal fun driftX(n: Int) = when (Math.floorMod(n, 4)) { 1 -> 1; 3 -> -1; else -> 0 }
internal fun driftY(n: Int) = when (Math.floorMod(n, 4)) { 0 -> 1; 2 -> -1; else -> 0 }

/** 0..1 over the spread's time [p] (0..1): linear, with a soft ease-in only over the first [ease] of it. */
internal fun driftPos(p: Float, ease: Float = 0.08f): Float {
    val x = p.coerceIn(0f, 1f)
    return (if (x < ease) x * x / (2 * ease) else x - ease / 2) / (1f - ease / 2)
}

/** Sheet offset on one axis for spread [n] at progress [p]: from -travel/2 at the start to +travel/2 at the end, one way only. */
internal fun driftOffsetX(n: Int, p: Float, travel: Float) = driftX(n) * (driftPos(p) - 0.5f) * travel
internal fun driftOffsetY(n: Int, p: Float, travel: Float) = driftY(n) * (driftPos(p) - 0.5f) * travel

/**
 * Pose of the whole sheet in a [w] x [h] container, written to [out] as scale, translationX, translationY (about the container's
 * centre): the drift of spread [shown] at progress [p], gliding to the start of [turnTo] while a turn ([turn] 0..1) runs, [bass] swelling it.
 * The sharp view and the top bar's blurred copy both use this, so they cannot drift apart.
 */
/** X shift (px) that puts a page shown alone in the middle of the screen: a lone left page moves right, a lone right page left. */
internal fun singleShift(left: Int?, right: Int?, w: Float): Float = when {
    left != null && right == null -> w * SHEET_SCALE / 4f
    left == null && right != null -> -w * SHEET_SCALE / 4f
    else -> 0f
}

/** [shift] and [nextShift]: [singleShift] of the shown and the target spread, blended across a turn like the drift. */
internal fun sheetPose(out: FloatArray, shown: Int, turnTo: Int, turn: Float, p: Float, w: Float, h: Float, shift: Float = 0f, nextShift: Float = 0f) {
    val travelX = w * (SHEET_SCALE - 1f) * 0.9f
    val travelY = kotlin.math.max(0f, w / ASPECT * SHEET_SCALE - h) * 0.9f
    val b = if (turnTo >= 0) turn * turn * (3f - 2f * turn) else 0f
    out[0] = SHEET_SCALE
    out[1] = (driftOffsetX(shown, p, travelX) + shift) * (1f - b) + (if (b > 0f) (driftOffsetX(turnTo, 0f, travelX) + nextShift) * b else 0f)
    out[2] = driftOffsetY(shown, p, travelY) * (1f - b) + (if (b > 0f) driftOffsetY(turnTo, 0f, travelY) * b else 0f)
}

/** Name and edition of the issue as the page says it, and its publish date (yyyy-mm-dd) when the page has one. */
internal data class IssueInfo(val title: String, val published: String?)

private fun clean(s: String) = s.replace(Regex("<[^>]*>"), " ").replace("&amp;", "&").replace("&#39;", "'").replace("&quot;", "\"").replace("&middot;", "·")
    .replace(Regex("\\s+"), " ").trim()

private val H1 = Regex("""<h1[^>]*>(.*?)</h1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val OG = Regex("""<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']*)["']""", RegexOption.IGNORE_CASE)
private val TITLE = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val DATE = Regex("""(?:published_time|datePublished)[^0-9]{1,20}(\d{4}-\d{2}-\d{2})|<time[^>]*datetime=["'](\d{4}-\d{2}-\d{2})""", RegexOption.IGNORE_CASE)

/** Title from the first h1, else og:title, else the page title (cut at a " | " site suffix); else built from the URL: .../drift-tengoku/2006-11/ gives "Drift Tengoku · 2006-11". */
internal fun issueInfo(html: String, url: String): IssueInfo {
    val found = listOfNotNull(H1, OG, TITLE).mapNotNull { it.find(html)?.groupValues?.get(1) }
        .map { clean(it).substringBefore(" | ").trim() }.firstOrNull { it.isNotEmpty() }
    val slugs = url.substringAfter("//").substringBefore('?').split('/').drop(1).filter { it.isNotEmpty() }
    val fromUrl = slugs.takeLast(2).let { s ->
        val name = s.first().split('-').joinToString(" ") { w -> w.replaceFirstChar(Char::uppercase) }
        if (s.size > 1) "$name · ${s[1]}" else name
    }
    val m = DATE.find(html)
    return IssueInfo(found ?: if (slugs.isEmpty()) "Magazine" else fromUrl, m?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } })
}
