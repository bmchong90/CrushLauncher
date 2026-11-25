package com.crushlauncher.content.tvprovider

import android.content.Intent
import androidx.tvprovider.media.tv.TvContractCompat
import com.crushlauncher.content.ContentItem
import com.crushlauncher.content.DEFAULT_RATIO
import com.crushlauncher.content.ContentRow

const val GOOGLE_PROMO_PACKAGE = "com.google.android.tvrecommendations"
const val TABLE_PREVIEW = "preview_program"
const val TABLE_WATCH_NEXT = "watch_next_program"
const val HIDDEN_CAP = 200

data class TvChannel(val id: Long, val pkg: String, val name: String, val browsable: Boolean)

data class TvProgram(
    val table: String,
    val id: Long,
    val channelId: Long = -1,
    val pkg: String,
    val title: String,
    val description: String? = null,
    val poster: String? = null,
    val thumb: String? = null,
    val intentUri: String? = null,
    val weight: Int = 0,
    val lastEngagement: Long = 0,
    val position: Long = 0,
    val duration: Long = 0,
    val season: String? = null,
    val episode: String? = null,
    val episodeTitle: String? = null,
    /** false = the user or system removed it from the home screen. */
    val browsable: Boolean = true,
    /** Width / height of the art in use (poster, else thumbnail), as the app declared it. */
    val ratio: Float = DEFAULT_RATIO,
) {
    val itemId get() = "tv:$table:$id"
}

data class ChannelPrefs(
    val disabled: Set<Long> = emptySet(),
    val enabled: Set<Long> = emptySet(),
    val order: List<Long> = emptyList(),
    val hiddenItems: Set<String> = emptySet(),
    /** Packages switched off entirely: no rows, and nothing in Continue watching. */
    val disabledApps: Set<String> = emptySet(),
    val watchNext: Boolean = true,
)

/** User override wins; otherwise browsable, or the app's only channel. Google promos never. */
fun isChannelEnabled(ch: TvChannel, siblings: Int, s: ChannelPrefs): Boolean = when {
    ch.pkg == GOOGLE_PROMO_PACKAGE -> false
    ch.id in s.disabled -> false
    ch.id in s.enabled -> true
    else -> ch.browsable || siblings == 1
}

/** A TV provider ASPECT_RATIO_* code as width / height; unset or unknown is 16:9. */
fun ratioOf(code: Long): Float = when (code.toInt()) {
    TvContractCompat.PreviewProgramColumns.ASPECT_RATIO_3_2 -> 3f / 2
    TvContractCompat.PreviewProgramColumns.ASPECT_RATIO_4_3 -> 4f / 3
    TvContractCompat.PreviewProgramColumns.ASPECT_RATIO_1_1 -> 1f
    TvContractCompat.PreviewProgramColumns.ASPECT_RATIO_2_3 -> 2f / 3
    TvContractCompat.PreviewProgramColumns.ASPECT_RATIO_MOVIE_POSTER -> 1f / 1.441f
    else -> DEFAULT_RATIO
}

fun progressOf(position: Long, duration: Long): Float? =
    if (position > 0 && duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else null

fun subtitleOf(p: TvProgram, appLabel: String): String {
    val se = listOfNotNull(p.season?.takeIf { it.isNotBlank() }?.let { "S$it" }, p.episode?.takeIf { it.isNotBlank() }?.let { "E$it" })
        .joinToString(" ")
    return listOf(se, p.episodeTitle.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ").ifEmpty { appLabel }
}

private fun minutesText(min: Long) = if (min < 60) "$min min" else "${min / 60} h" + if (min % 60 > 0) " ${min % 60} min" else ""

/** "32 min left" once started, "1 h 48 min" for the length of something not started; null when the length is unknown or used up. */
fun timeLabel(position: Long, duration: Long): String? {
    if (duration <= 0 || position >= duration) return null
    if (position <= 0) return minutesText(maxOf(1L, (duration + 30_000) / 60_000))
    return minutesText(maxOf(1L, (duration - position + 59_999) / 60_000)) + " left"
}

/** The details line under a card: what it is, then the time. The app name is dropped when the row title already says it. */
fun metaLine(subtitle: String?, time: String?, rowTitle: String): String? =
    listOfNotNull(subtitle?.takeIf { it != rowTitle && !rowTitle.startsWith("$it · ") }, time).joinToString(" · ").ifEmpty { null }

fun rowTitle(label: String, channelName: String, enabledChannelsInApp: Int): String =
    if (enabledChannelsInApp > 1 && channelName.isNotBlank()) "$label · $channelName" else label

/** Channels (enabled or not) in the order shown in settings: saved order first, then app label, then name. */
fun sortChannels(channels: List<TvChannel>, labels: Map<String, String>, order: List<Long>): List<TvChannel> =
    channels.filter { it.pkg != GOOGLE_PROMO_PACKAGE }.sortedWith(
        compareBy<TvChannel>({ order.indexOf(it.id).let { i -> if (i < 0) Int.MAX_VALUE else i } },
            { (labels[it.pkg] ?: it.pkg).lowercase() }, { it.name.lowercase() }),
    )

fun buildRows(
    channels: List<TvChannel>,
    programs: List<TvProgram>,
    labels: Map<String, String>,
    s: ChannelPrefs,
    intentOf: (TvProgram) -> Intent?,
): List<ContentRow> {
    fun label(pkg: String) = labels[pkg] ?: pkg
    fun item(p: TvProgram) = ContentItem(
        id = p.itemId,
        title = p.title,
        subtitle = subtitleOf(p, label(p.pkg)),
        description = p.description,
        imageUrl = p.poster ?: p.thumb,
        progress = progressOf(p.position, p.duration),
        time = timeLabel(p.position, p.duration),
        intent = intentOf(p),
        appPackage = p.pkg,
        ratio = p.ratio,
    )

    val visible = programs.filter { it.browsable && it.itemId !in s.hiddenItems && it.pkg != GOOGLE_PROMO_PACKAGE && it.pkg !in s.disabledApps && it.title.isNotBlank() }
    val rows = mutableListOf<ContentRow>()

    val watchNext = visible.filter { it.table == TABLE_WATCH_NEXT }.sortedByDescending { it.lastEngagement }
    if (s.watchNext && watchNext.isNotEmpty()) rows += ContentRow("tv-watch-next", "Continue watching", watchNext.map(::item))

    val perApp = channels.groupBy { it.pkg }
    val enabled = perApp.mapValues { (_, list) -> list.filter { isChannelEnabled(it, list.size, s) } }
    for (ch in sortChannels(channels, labels, s.order)) {
        val appEnabled = enabled[ch.pkg].orEmpty()
        if (ch !in appEnabled) continue
        val items = visible.filter { it.table == TABLE_PREVIEW && it.channelId == ch.id }.sortedByDescending { it.weight }
        if (items.isEmpty()) continue
        rows += ContentRow("tv-channel-${ch.id}", rowTitle(label(ch.pkg), ch.name, appEnabled.size), items.map(::item))
    }
    return rows
}

fun capHidden(ids: List<String>): List<String> = ids.takeLast(HIDDEN_CAP)
