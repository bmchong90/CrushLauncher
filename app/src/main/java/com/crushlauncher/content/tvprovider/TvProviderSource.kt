package com.crushlauncher.content.tvprovider

import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.tvprovider.media.tv.TvContractCompat
import com.crushlauncher.content.ContentRow
import com.crushlauncher.content.ContentSource
import com.crushlauncher.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.channels.awaitClose
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

const val READ_TV_LISTINGS = "android.permission.READ_TV_LISTINGS"
internal const val KEY_DISABLED = "channels.disabled"
internal const val KEY_ENABLED = "channels.enabled"
internal const val KEY_ORDER = "channels.order"
internal const val KEY_HIDDEN = "channels.hiddenItems"
internal const val KEY_DISABLED_APPS = "channels.disabledApps"
internal const val KEY_WATCH_NEXT = "channels.watchNext"
internal const val KEY_ASKED = "channels.asked"

fun hasTvListings(context: Context) =
    ContextCompat.checkSelfPermission(context, READ_TV_LISTINGS) == android.content.pm.PackageManager.PERMISSION_GRANTED

private val longs = ListSerializer(Long.serializer())
private val strings = ListSerializer(String.serializer())

private fun <T> decode(s: String, ser: kotlinx.serialization.KSerializer<List<T>>): List<T> =
    runCatching { Json.decodeFromString(ser, s) }.getOrDefault(emptyList())

internal fun settingsFlow(prefs: Prefs): Flow<ChannelPrefs> = combine(
    prefs.string(KEY_DISABLED, "[]"), prefs.string(KEY_ENABLED, "[]"),
    prefs.string(KEY_ORDER, "[]"), prefs.string(KEY_HIDDEN, "[]"),
    prefs.string(KEY_DISABLED_APPS, "[]"), prefs.string(KEY_WATCH_NEXT, "true"),
) { (d, e, o, h, a, w) ->
    ChannelPrefs(
        decode(d, longs).toSet(), decode(e, longs).toSet(), decode(o, longs), decode(h, strings).toSet(),
        decode(a, strings).toSet(), w == "true",
    )
}

private operator fun <T> Array<T>.component6() = this[5]

internal suspend fun saveAppEnabled(prefs: Prefs, pkg: String, on: Boolean) {
    val off = settingsFlow(prefs).first().disabledApps
    prefs.setString(KEY_DISABLED_APPS, Json.encodeToString(strings, (if (on) off - pkg else off + pkg).toList()))
}

internal suspend fun saveChannelOverride(prefs: Prefs, channelId: Long, on: Boolean) {
    val s = settingsFlow(prefs).first()
    prefs.setString(KEY_DISABLED, Json.encodeToString(longs, (if (on) s.disabled - channelId else s.disabled + channelId).toList()))
    prefs.setString(KEY_ENABLED, Json.encodeToString(longs, (if (on) s.enabled + channelId else s.enabled - channelId).toList()))
}

internal suspend fun saveOrder(prefs: Prefs, order: List<Long>) =
    prefs.setString(KEY_ORDER, Json.encodeToString(longs, order))

/** Channels and app labels as the settings screen needs them. Empty without the permission. */
internal fun readChannels(context: Context): List<TvChannel> {
    if (!hasTvListings(context)) return emptyList()
    return query(context, TvContractCompat.Channels.CONTENT_URI) { c ->
        if (c.str("type") != TvContractCompat.Channels.TYPE_PREVIEW) return@query null
        TvChannel(c.long("_id"), c.str("package_name").orEmpty(), c.str("display_name").orEmpty(), c.long("browsable") == 1L)
    }
}

/** Every app that publishes something: channels, or entries in Continue watching. */
internal fun readPublishers(context: Context, channels: List<TvChannel>): Set<String> {
    if (!hasTvListings(context)) return emptySet()
    val watching = query(context, TvContractCompat.WatchNextPrograms.CONTENT_URI) { it.str("package_name") }
    return (channels.map { it.pkg } + watching).toSet() - GOOGLE_PROMO_PACKAGE
}

internal fun appLabels(context: Context, pkgs: Collection<String>): Map<String, String> {
    val pm = context.packageManager
    return pkgs.associateWith { p ->
        runCatching { pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString() }.getOrDefault(p)
    }
}

// Null selection/sort on purpose: non-privileged callers get SecurityException otherwise.
private fun <T : Any> query(context: Context, uri: Uri, map: (Cursor) -> T?): List<T> =
    runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            buildList { while (c.moveToNext()) map(c)?.let(::add) }
        }
    }.getOrNull().orEmpty()

private fun Cursor.col(n: String) = getColumnIndex(n)
private fun Cursor.str(n: String): String? = col(n).let { if (it < 0 || isNull(it)) null else getString(it) }
private fun Cursor.long(n: String): Long = col(n).let { if (it < 0 || isNull(it)) 0L else getLong(it) }

private fun Cursor.program(table: String) = TvProgram(
    table = table,
    id = long("_id"),
    channelId = if (table == TABLE_PREVIEW) long("channel_id") else -1,
    pkg = str("package_name").orEmpty(),
    title = str("title").orEmpty(),
    description = str("short_description"),
    poster = str("poster_art_uri"),
    thumb = str("thumbnail_uri"),
    intentUri = str("intent_uri"),
    weight = long("weight").toInt(),
    lastEngagement = long("last_engagement_time_utc_millis"),
    position = long("last_playback_position_millis"),
    duration = long("duration_millis"),
    season = str("season_display_number"),
    episode = str("episode_display_number"),
    episodeTitle = str("episode_title"),
    browsable = str("browsable") != "0",
    ratio = ratioOf(long(if (str("poster_art_uri") != null) "poster_art_aspect_ratio" else "thumbnail_aspect_ratio")),
)

class TvProviderSource(context: Context) : ContentSource {
    private val app = context.applicationContext
    private val prefs = Prefs(app)
    private val tick = MutableStateFlow(0)

    fun refresh() = tick.update { it + 1 }

    suspend fun hideItem(itemId: String) {
        val cur = decode(prefs.string(KEY_HIDDEN, "[]").first(), strings)
        if (itemId in cur) return
        prefs.setString(KEY_HIDDEN, Json.encodeToString(strings, capHidden(cur + itemId)))
    }

    private fun changes(): Flow<Unit> = callbackFlow {
        val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { trySend(Unit) }
        }
        listOf(TvContractCompat.Channels.CONTENT_URI, TvContractCompat.PreviewPrograms.CONTENT_URI, TvContractCompat.WatchNextPrograms.CONTENT_URI)
            .forEach { runCatching { app.contentResolver.registerContentObserver(it, true, obs) } }
        awaitClose { app.contentResolver.unregisterContentObserver(obs) }
    }.let { @OptIn(FlowPreview::class) it.debounce(500) }

    override fun rows(): Flow<List<ContentRow>> =
        combine(merge(tick.map { }, changes()), settingsFlow(prefs)) { _, s -> s }
            .mapLatest { s -> runCatching { load(s) }.getOrDefault(emptyList()) }
            .distinctUntilChanged { a, b -> stable(a) == stable(b) }
            .flowOn(Dispatchers.IO)

    // ContentItem holds an Intent (no equals), so compare everything else.
    private fun stable(rows: List<ContentRow>) = rows.map { r -> r.copy(items = r.items.map { it.copy(intent = null) }) }

    private fun load(s: ChannelPrefs): List<ContentRow> {
        if (!hasTvListings(app)) return emptyList()
        val channels = readChannels(app)
        val programs = query(app, TvContractCompat.WatchNextPrograms.CONTENT_URI) { it.program(TABLE_WATCH_NEXT) } +
            query(app, TvContractCompat.PreviewPrograms.CONTENT_URI) { it.program(TABLE_PREVIEW) }
        val labels = appLabels(app, (channels.map { it.pkg } + programs.map { it.pkg }).toSet())
        return buildRows(channels, programs, labels, s) { p -> intentFor(p) }
    }

    private fun intentFor(p: TvProgram): Intent? {
        val parsed = p.intentUri?.takeIf { it.isNotBlank() }?.let {
            // From another app: no hidden selector, and it may not borrow our URI permissions.
            runCatching { Intent.parseUri(it, Intent.URI_INTENT_SCHEME).apply { selector = null; flags = 0 } }.getOrNull()
        }
        val pm = app.packageManager
        return (parsed ?: pm.getLeanbackLaunchIntentForPackage(p.pkg) ?: pm.getLaunchIntentForPackage(p.pkg))
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
