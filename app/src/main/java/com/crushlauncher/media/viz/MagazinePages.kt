package com.crushlauncher.media.viz

// shortcut: only the first pages of an issue are used while this is a proof of concept; raise it (or page through) when it is not.
internal const val MAX_PAGES = 8

internal const val DEFAULT_ISSUE = "https://driftmagarchive.com/drift-tengoku/2006-11/"
private const val SITE = "https://driftmagarchive.com"
private val PAGE = Regex("""/media/issues/([^/"'\s<>]+)/pages/(\d+)\.webp""")

/** Only the archive's own pages are fetched: the setting is free text. */
internal fun isIssueUrl(url: String) = Regex("""^https://(www\.)?driftmagarchive\.com/\S+$""").matches(url.trim())

/**
 * Absolute URLs of the issue's first [max] page images, in page order, or empty when the HTML has no page image.
 * The issue page may list only the cover; the other pages follow the same pattern, so they are derived from it.
 */
internal fun pageUrls(html: String, max: Int = MAX_PAGES): List<String> {
    val found = PAGE.findAll(html).toList()
    val slug = found.firstOrNull()?.groupValues?.get(1) ?: return emptyList()
    val listed = found.filter { it.groupValues[1] == slug }.map { it.groupValues[2].toInt() }.distinct().sorted()
    val numbers = if (listed.size > 1) listed.take(max) else (1..max).toList()
    return numbers.map { "$SITE/media/issues/$slug/pages/${it.toString().padStart(4, '0')}.webp?release=issues-$slug" }
}

/** Page indexes per spread: the cover alone, then facing pairs (a last odd page stands alone). */
internal fun spreads(pages: Int): List<List<Int>> =
    if (pages <= 0) emptyList() else listOf(listOf(0)) + (1 until pages).chunked(2)
