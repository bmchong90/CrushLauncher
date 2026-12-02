package com.crushlauncher.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs

/**
 * Exists only because the platform lets an app list other apps' media sessions once it is an enabled
 * notification listener. It overrides nothing, so it ignores notifications.
 */
class MediaAccessService : NotificationListenerService()

private const val POLL_MS = 1_000L
private const val ART_MAX_PX = 600

// ---- Pure helpers (unit tested) --------------------------------------------------------------

internal class Cand(val pkg: String, val hasTitle: Boolean, val playing: Boolean)

/** Index of the session to show: the playing one, else the first (highest priority) with a title. Never [own]. */
internal fun pickSession(c: List<Cand>, own: String): Int? {
    val ok = c.indices.filter { c[it].pkg != own && c[it].hasTitle }
    return ok.firstOrNull { c[it].playing } ?: ok.firstOrNull()
}

/**
 * Position now from a PlaybackState: [updatedAt] and [now] are on the same clock (elapsedRealtime).
 * Playback speed is applied here once; later interpolation in [positionNow] runs at 1x (shortcut: slow-motion apps drift until the next poll).
 */
internal fun devicePosition(pos: Long, speed: Float, updatedAt: Long, now: Long, playing: Boolean, duration: Long): Long {
    if (pos < 0) return 0 // PLAYBACK_POSITION_UNKNOWN
    val p = if (playing && updatedAt > 0) pos + ((now - updatedAt).coerceAtLeast(0) * speed).toLong() else pos
    return if (duration > 0) p.coerceIn(0, duration) else p
}

internal fun firstArt(vararg uris: String?): String? = uris.firstOrNull { !it.isNullOrBlank() }

/** null when there is no title. [now] is wall-clock millis, as [positionNow] expects. */
internal fun deviceState(
    title: String?, artist: String?, album: String?, artUrl: String?,
    durationMs: Long, positionMs: Long, playing: Boolean, app: String?, now: Long,
): NowPlayingState? {
    val t = title?.trim().orEmpty()
    if (t.isEmpty()) return null
    val a = artist?.trim().orEmpty()
    return NowPlayingState("d" + (t + "\u0000" + a).hashCode(), t, a, album?.trim().orEmpty(), artUrl, durationMs.coerceAtLeast(0), positionMs, playing, app, null, receivedAt = now)
}

/** Publishing every poll would recompose the UI each second; only a real change, or a seek, counts. */
internal fun needsUpdate(old: NowPlayingState?, new: NowPlayingState?, now: Long): Boolean {
    if (old == null || new == null) return old != new
    return old.copy(positionMs = 0, receivedAt = 0) != new.copy(positionMs = 0, receivedAt = 0) ||
        abs(positionNow(old, now) - positionNow(new, now)) > 1_000
}

// ---- The source ------------------------------------------------------------------------------

/** Now playing from whatever app on this device has an active media session. Polls only while leased. */
object DeviceMedia {
    private val _ready = MutableStateFlow(false)
    /** True while the platform lets us list media sessions (notification access granted). */
    val ready: StateFlow<Boolean> = _ready
    private val _polled = MutableStateFlow(false)
    /** True once a poll has completed, so [ready] is no longer just its initial false. */
    val polled: StateFlow<Boolean> = _polled
    private val _now = MutableStateFlow<NowPlayingState?>(null)
    val nowPlaying: StateFlow<NowPlayingState?> = _now
    private val _palette = MutableStateFlow(listOf(Color(0xFF5C6BC0), Color(0xFF26A69A), Color(0xFFAB47BC)))
    val palette: StateFlow<List<Color>> = _palette

    private lateinit var app: Context
    @Volatile private var chosen: MediaController? = null
    private var artId: String? = null
    private var artFile: File? = null
    private val labels = HashMap<String, String?>()

    internal val lease = Lease { engine() }

    @Synchronized internal fun init(context: Context) {
        if (!::app.isInitialized) app = context.applicationContext
    }

    private suspend fun engine() = coroutineScope {
        launch {
            _now.map { it?.artUrl }.distinctUntilChanged().collectLatest { url ->
                if (url != null) runCatching { Spotify.loadPalette(url) }.getOrNull()?.let { _palette.value = it }
            }
        }
        try {
            while (true) {
                try { poll() } catch (e: CancellationException) { throw e } catch (e: Exception) { clear() } // a dying session must not stop the loop
                delay(POLL_MS)
            }
        } finally {
            clear()
            _ready.value = false
        }
    }

    private fun clear() {
        chosen = null
        _now.value = null
        dropArt()
    }

    private fun poll() {
        val list = try {
            app.getSystemService(MediaSessionManager::class.java).getActiveSessions(ComponentName(app, MediaAccessService::class.java))
        } catch (e: SecurityException) { // access not granted, or revoked meanwhile
            _ready.value = false
            _polled.value = true
            clear()
            return
        }
        _ready.value = true
        val cands = list.map { c -> Cand(c.packageName, !titleOf(c.metadata).isNullOrBlank(), c.playbackState?.state == PlaybackState.STATE_PLAYING) }
        val c = pickSession(cands, app.packageName)?.let { list[it] }
        chosen = c
        val next = c?.let { read(it) }
        if (needsUpdate(_now.value, next, System.currentTimeMillis())) _now.value = next
        if (next == null) dropArt()
        _polled.value = true // after _now: a playing song is known before the start curtain lifts
    }

    private fun titleOf(m: MediaMetadata?) = m?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: m?.getString(MediaMetadata.METADATA_KEY_TITLE)

    private fun read(c: MediaController): NowPlayingState? {
        val m = c.metadata ?: return null
        val ps = c.playbackState
        val playing = ps?.state == PlaybackState.STATE_PLAYING
        val dur = m.getLong(MediaMetadata.METADATA_KEY_DURATION)
        val pos = ps?.let { devicePosition(it.position, it.playbackSpeed, it.lastPositionUpdateTime, SystemClock.elapsedRealtime(), playing, dur) } ?: 0L
        val url = firstArt(
            m.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI), m.getString(MediaMetadata.METADATA_KEY_ART_URI),
            m.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI),
        )
        val s = deviceState(
            titleOf(m),
            m.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: m.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: m.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE),
            m.getString(MediaMetadata.METADATA_KEY_ALBUM), url, dur, pos, playing, label(c.packageName), System.currentTimeMillis(),
        ) ?: return null
        return if (url == null) s.copy(artUrl = bitmapArt(s.trackId, m)) else s
    }

    /** Package visibility may hide the app; then there is simply no device name. */
    private fun label(pkg: String): String? = labels.getOrPut(pkg) {
        runCatching { app.packageManager.getApplicationLabel(app.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrNull()
    }

    /** A bitmap cannot be an image url, so it goes to a small cache file, rewritten only when the track changes. */
    private fun bitmapArt(id: String, m: MediaMetadata): String? {
        if (artId != id) { dropArt(); artId = id }
        artFile?.let { return Uri.fromFile(it).toString() }
        val bmp = m.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON) ?: return null // art may arrive a poll later
        return runCatching {
            val small = if (maxOf(bmp.width, bmp.height) > ART_MAX_PX) {
                val k = ART_MAX_PX.toFloat() / maxOf(bmp.width, bmp.height)
                Bitmap.createScaledBitmap(bmp, (bmp.width * k).toInt().coerceAtLeast(1), (bmp.height * k).toInt().coerceAtLeast(1), true)
            } else bmp
            val f = File(app.cacheDir, "device-art-$id.jpg") // new name per track, so image caches never serve a stale one
            f.outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            artFile = f
            Uri.fromFile(f).toString()
        }.getOrNull()
    }

    private fun dropArt() {
        artFile?.delete()
        artFile = null
        artId = null
    }

    // ---- Controls: the session's own transport; no-ops when access is gone ---------------------

    private fun control(f: (MediaController.TransportControls) -> Unit) { runCatching { chosen?.let { f(it.transportControls) } } }
    fun toggle() = control { if (_now.value?.isPlaying == true) it.pause() else it.play() }
    fun next() = control { it.skipToNext() }
    fun previous() = control { it.skipToPrevious() }
}
