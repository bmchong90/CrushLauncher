package com.crushlauncher.media

import android.content.Context
import android.content.Intent
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.compose.ui.graphics.Color
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.crushlauncher.data.Prefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private const val TAG = "Spotify"

// One stray exception in a fire-and-forget launch must not take the launcher process down.
internal val musicScope = CoroutineScope(
    SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> Log.e(TAG, "uncaught in musicScope", e) },
)

/** Runs [body] in [musicScope] while at least one consumer holds the lease. */
internal class Lease(private val body: suspend () -> Unit) {
    private var n = 0
    private var job: Job? = null
    @Synchronized fun acquire() { if (n++ == 0) job = musicScope.launch { body() } }
    @Synchronized fun release() { if (n > 0 && --n == 0) { job?.cancel(); job = null } }
}

sealed interface Link {
    data object NotLinked : Link
    data object Linked : Link
    data class Error(val message: String) : Link
}

private class Resp(val code: Int, val body: String, val retryAfterSec: Long?)

/** Spotify Web API client, state and controls. Process level, like LiveData; polls only while leased. */
object Spotify {
    const val HANDOFF_ACTION = "com.crushlauncher.SPOTIFY_HANDOFF"
    const val EXTRA_CLIENT_ID = "clientId"
    const val EXTRA_REFRESH_TOKEN = "refreshToken"
    const val K_CLIENT_ID = "spotify.clientId"
    const val K_REFRESH = "spotify.refreshToken"
    private const val K_ACCESS = "spotify.accessToken"
    private const val K_EXPIRY = "spotify.accessExpiry"
    private const val API = "https://api.spotify.com/v1"
    private const val TOKEN_URL = "https://accounts.spotify.com/api/token"
    private const val POLL_MS = 5_000L
    private const val FROZEN_MS = 15_000L // position unchanged this long while "playing" = a dead device (a phone on a stalled network can freeze 5 s)
    private const val RESCUE_GAP_MS = 60_000L // at most once a minute, so it never fights a deliberate choice
    private const val PLAY_CHECK_MS = 2_500L // long enough for Spotify to report the play, short enough to feel like one press
    private const val PICKER_EVERY_MS = 300_000L
    private const val REFUSED_BACKOFF_MS = 300_000L
    private val APP_PACKAGES = listOf("com.spotify.tv.android", "com.spotify.music")

    private val _link = MutableStateFlow<Link>(Link.NotLinked)
    val link: StateFlow<Link> = _link
    private val _nowPlaying = MutableStateFlow<NowPlayingState?>(null)
    val nowPlaying: StateFlow<NowPlayingState?> = _nowPlaying
    private val _picker = MutableStateFlow<List<PickerItem>>(emptyList())
    val picker: StateFlow<List<PickerItem>> = _picker
    private val _account = MutableStateFlow<String?>(null)
    val account: StateFlow<String?> = _account
    /** Short-lived human readable problem from the last control action; clears itself. */
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice
    private val _palette = MutableStateFlow(listOf(Color(0xFF5C6BC0), Color(0xFF26A69A), Color(0xFFAB47BC)))
    /** Colours sampled from the current album art (a muted default before the first track). */
    val palette: StateFlow<List<Color>> = _palette

    private lateinit var app: Context
    internal fun appContext() = app
    private lateinit var prefs: Prefs
    private val tokenLock = Mutex()
    private val isrcCache = java.util.concurrent.ConcurrentHashMap<String, String>()
    @Volatile private var backoffUntil = 0L
    @Volatile private var pickerAt = 0L
    @Volatile private var accountLoaded = false
    private var noticeJob: Job? = null

    internal val lease = Lease { engine() }

    @Synchronized internal fun init(context: Context) {
        if (!::app.isInitialized) { app = context.applicationContext; prefs = Prefs(app) }
    }

    private fun now() = System.currentTimeMillis()
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    // ---- HTTP and tokens -------------------------------------------------------------------

    private suspend fun http(method: String, url: String, headers: Map<String, String>, body: String?): Resp =
        withContext(Dispatchers.IO) {
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.requestMethod = method
                c.connectTimeout = 8_000
                c.readTimeout = 8_000
                headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
                if (method != "GET") {
                    val b = (body ?: "").toByteArray()
                    c.doOutput = true
                    c.setFixedLengthStreamingMode(b.size)
                    c.outputStream.use { it.write(b) }
                }
                val code = c.responseCode
                val stream = if (code in 200..299) c.inputStream else c.errorStream
                Resp(code, stream?.bufferedReader()?.use { it.readText() } ?: "", c.getHeaderField("Retry-After")?.trim()?.toLongOrNull())
            } finally {
                c.disconnect()
            }
        }

    /** A valid access token, refreshing when needed. null = not linked. Throws IOException when offline. */
    private suspend fun token(force: Boolean = false): String? = tokenLock.withLock {
        val id = prefs.string(K_CLIENT_ID, "").first()
        val refresh = prefs.string(K_REFRESH, "").first()
        if (id.isBlank() || refresh.isBlank()) return@withLock null
        _link.compareAndSet(Link.NotLinked, Link.Linked) // known from storage, so being offline never reads as "not linked"
        val access = prefs.string(K_ACCESS, "").first()
        val expiry = prefs.string(K_EXPIRY, "0").first().toLongOrNull() ?: 0L
        if (!force && access.isNotBlank() && isFresh(expiry, now())) return@withLock access
        val r = http(
            "POST", TOKEN_URL, mapOf("Content-Type" to "application/x-www-form-urlencoded"),
            "grant_type=refresh_token&refresh_token=${enc(refresh)}&client_id=${enc(id)}",
        )
        when (r.code) {
            in 200..299 -> {
                val t = parseTokenResponse(r.body, now()) ?: throw IOException("unreadable token response")
                t.refresh?.let { prefs.setString(K_REFRESH, it) } // rotates: store first, the old one is already dead
                prefs.setString(K_ACCESS, t.access)
                prefs.setString(K_EXPIRY, t.expiresAt.toString())
                t.access
            }
            400, 401 -> { // revoked or expired for good
                prefs.setString(K_REFRESH, ""); prefs.setString(K_ACCESS, "")
                null
            }
            else -> throw IOException("token endpoint HTTP ${r.code}")
        }
    }

    /** null = not linked. Refreshes once on 401. */
    private suspend fun api(method: String, path: String, body: String? = null): Resp? {
        suspend fun send(t: String) = http(
            method, API + path,
            mapOf("Authorization" to "Bearer $t") + (if (body != null) mapOf("Content-Type" to "application/json") else emptyMap()),
            body,
        )
        var r = send(token() ?: return null.also { _link.value = Link.NotLinked })
        if (r.code == 401) {
            r = send(token(force = true) ?: return null.also { _link.value = Link.NotLinked })
            if (r.code == 401) {
                _link.value = Link.Error("Spotify refused the sign-in. Link again.")
                backoffUntil = now() + REFUSED_BACKOFF_MS // stop refreshing the token on every poll
                return null
            }
        }
        if (r.code == 429) backoffUntil = now() + (r.retryAfterSec ?: 5L) * 1000
        return r
    }

    // ---- Link management -------------------------------------------------------------------

    /** Stores what the ADB handoff delivered. Returns false (and stores nothing) when it does not validate. */
    suspend fun saveHandoff(context: Context, clientId: String?, refreshToken: String?): Boolean {
        if (!validHandoff(clientId, refreshToken)) return false
        init(context)
        tokenLock.withLock { // an in-flight refresh must not overwrite or wipe the new link
            prefs.setString(K_CLIENT_ID, clientId!!)
            prefs.setString(K_REFRESH, refreshToken!!)
            prefs.setString(K_ACCESS, ""); prefs.setString(K_EXPIRY, "0")
        }
        resetState()
        return true
    }

    suspend fun unlink() {
        tokenLock.withLock {
            for (k in listOf(K_CLIENT_ID, K_REFRESH, K_ACCESS)) prefs.setString(k, "")
            prefs.setString(K_EXPIRY, "0")
        }
        resetState()
    }

    private fun resetState() {
        _link.value = Link.NotLinked; _nowPlaying.value = null; _picker.value = emptyList(); _account.value = null
        pickerAt = 0L; accountLoaded = false; backoffUntil = 0L
    }

    // ---- Engine ----------------------------------------------------------------------------

    private suspend fun engine() = coroutineScope {
        launch { paletteLoop() }
        while (true) {
            try {
                poll()
                loadExtras()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "poll failed: ${e.javaClass.simpleName}") // offline: keep the last state
            }
            delay(maxOf(POLL_MS, backoffUntil - now()))
        }
    }

    private suspend fun poll() {
        val r = api("GET", "/me/player?additional_types=episode") ?: return
        when (r.code) {
            200 -> {
                _link.value = Link.Linked
                val s = parsePlayer(r.body, now())
                if (s == null) idle() else { _nowPlaying.value = withIsrc(s); rescueFrozen(s) }
            }
            // Nothing active: keep the last track on screen, paused, so it can still be resumed.
            204 -> { _link.value = Link.Linked; idle() }
            429 -> {}
            else -> _link.value = Link.Error("Spotify error ${r.code}")
        }
    }

    private fun idle() = _nowPlaying.update { it?.copy(isPlaying = false) }

    private var frozenAt = -1L
    private var frozenSince = 0L
    private var lastRescue = 0L

    /**
     * Spotify sometimes moves playback to this TV's own Cast entry ("Chromecast"), which reports playing with the position stuck
     * and stays silent. A real remote device keeps advancing, so only a frozen one elsewhere is moved back to this TV.
     */
    private suspend fun rescueFrozen(s: NowPlayingState) {
        val name = s.deviceName
        if (!s.isPlaying || name == null || tvHints().any { nameMatches(name, it) }) { frozenAt = -1; return }
        if (s.positionMs != frozenAt) { frozenAt = s.positionMs; frozenSince = now(); return }
        if (now() - frozenSince < FROZEN_MS || now() - lastRescue < RESCUE_GAP_MS) return
        val here = devices().firstOrNull { d -> tvHints().any { nameMatches(d.name, it) } } ?: return
        lastRescue = now(); frozenAt = -1
        Log.i(TAG, "playback stuck on another device; moving it to this TV")
        playOn(here, null, null)
    }

    private suspend fun withIsrc(s: NowPlayingState): NowPlayingState {
        if (s.isrc != null || s.isEpisode) return s.copy(isrc = s.isrc ?: "")
        isrcCache[s.trackId]?.let { return s.copy(isrc = it) }
        val r = api("GET", "/tracks/${enc(s.trackId)}")
        val isrc = if (r != null && r.code == 200) parseIsrc(r.body) else return s
        if (isrcCache.size > 500) isrcCache.clear() // bounded over weeks of uptime
        isrcCache[s.trackId] = isrc
        return s.copy(isrc = isrc)
    }

    private suspend fun loadExtras() {
        if (_link.value != Link.Linked) return
        if (!accountLoaded) {
            val r = api("GET", "/me")
            if (r != null && r.code == 200) {
                accountLoaded = true
                _account.value = parseDisplayName(r.body)
            }
        }
        if (now() - pickerAt < PICKER_EVERY_MS) return
        pickerAt = now() - PICKER_EVERY_MS + 30_000 // on failure, retry in 30 s
        val pl = api("GET", "/me/playlists?limit=30")?.takeIf { it.code == 200 } ?: return
        val playlists = parsePlaylists(pl.body)
        val recent = api("GET", "/me/player/recently-played?limit=40")?.takeIf { it.code == 200 }
            ?.let { parseRecentContexts(it.body, playlists) }.orEmpty()
        _picker.value = mergePicker(recent, playlists)
        pickerAt = now()
    }

    private suspend fun paletteLoop() {
        _nowPlaying.map { it?.artUrl }.distinctUntilChanged().collectLatest { url ->
            if (url == null) return@collectLatest
            runCatching { loadPalette(url) }.getOrNull()?.let { _palette.value = it }
        }
    }

    internal suspend fun loadPalette(url: String): List<Color>? {
        val res = app.imageLoader.execute(ImageRequest.Builder(app).data(url).size(48).allowHardware(false).build())
        val bmp = ((res as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap ?: return null
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        return paletteOf(px, bmp.width, bmp.height).map { Color(it) }.ifEmpty { null }
    }

    // ---- Controls (fire and forget; they outlive the screen that pressed the key) ---------------

    fun toggle() = control {
        val cur = _nowPlaying.value
        if (cur?.isPlaying == true) {
            _nowPlaying.update { it?.copy(isPlaying = false, positionMs = positionNow(it, now()), receivedAt = now()) }
            send("PUT", "/me/player/pause")
        } else {
            _nowPlaying.update { it?.copy(isPlaying = true, receivedAt = now()) }
            play(null)
        }
    }

    /** A remote's media key went by: ask Spotify again shortly rather than at the next poll, up to [POLL_MS] later. */
    fun nudge() {
        musicScope.launch {
            for (wait in longArrayOf(500, 1_000)) {
                delay(wait)
                try { poll() } catch (e: CancellationException) { throw e } catch (e: Exception) { return@launch }
            }
        }
    }

    fun next() = control { send("POST", "/me/player/next") }
    fun previous() = control { send("POST", "/me/player/previous") }
    fun playContext(uri: String) = control { play(uri) }

    private fun control(block: suspend () -> Unit) {
        musicScope.launch {
            try {
                block()
                delay(700) // Spotify reports the new state a moment late
                poll()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                notice("No connection to Spotify")
            } catch (e: Exception) {
                Log.w(TAG, "control failed: ${e.javaClass.simpleName}")
            }
        }
    }

    private suspend fun send(method: String, path: String, body: String? = null): Resp? {
        val r = api(method, path, body)
        if (r != null && r.code == 403) notice("Spotify rejected that (Premium is required to control playback)")
        return r
    }

    private suspend fun play(contextUri: String?) {
        val body = contextUri?.let { buildJsonObject { put("context_uri", it) }.toString() }
        // Pressed on this TV: play here. The account's active device can be a Cast entry that cannot play (seen after a restart:
        // "Chromecast" took the play, reported playing, and stayed silent).
        val here = devices().firstOrNull { d -> tvHints().any { nameMatches(d.name, it) } }
        if (here != null && !here.isActive) { playOn(here, contextUri, body); return }
        val r = send("PUT", "/me/player/play", body) ?: return
        if (r.code == 404) { playHere(contextUri, body); return } // 404 = no active device
        if (r.code !in 200..299) return
        // Accepted is not playing: after a TV restart Spotify sends it to a dead Cast entry for this TV and it stops at once.
        delay(PLAY_CHECK_MS)
        poll()
        if (_nowPlaying.value?.isPlaying != true) playHere(contextUri, body)
    }

    /** Plays on this TV's own Spotify, opening the app when it is not a Connect device yet, then comes back to Crush. */
    private suspend fun playHere(contextUri: String?, body: String?) {
        launched = false
        val device = findOrLaunchDevice() ?: return
        playOn(device, contextUri, body)
        if (launched) { delay(1_200); backToCrush() } // Spotify only had to wake up; the user stays on Home
    }

    private suspend fun playOn(device: Device, contextUri: String?, body: String?) {
        if (contextUri == null) {
            send("PUT", "/me/player", buildJsonObject { put("device_ids", buildJsonArray { add(device.id) }); put("play", true) }.toString())
        } else {
            send("PUT", "/me/player/play?device_id=${enc(device.id)}", body)
        }
    }

    private fun tvHints() = listOfNotNull(Build.MODEL, Build.DEVICE, Settings.Global.getString(app.contentResolver, "device_name"))

    private var launched = false

    private fun backToCrush() {
        val pm = app.packageManager
        val home = pm.getLeanbackLaunchIntentForPackage(app.packageName) ?: pm.getLaunchIntentForPackage(app.packageName) ?: return
        try { app.startActivity(home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) } catch (e: Exception) { Log.w(TAG, "back to Crush failed") }
    }

    private suspend fun devices(): List<Device> =
        api("GET", "/me/player/devices")?.takeIf { it.code == 200 }?.let { parseDevices(it.body) }.orEmpty()

    private suspend fun findOrLaunchDevice(): Device? {
        val hints = tvHints()
        chooseDevice(devices(), hints)?.let { return it }
        if (!launchSpotifyApp()) { notice("The Spotify app is not installed on this device"); return null }
        launched = true
        repeat(10) { // about 15 s for the app to register as a Connect device
            delay(1_500)
            chooseDevice(devices(), hints)?.let { return it }
        }
        notice("Open Spotify once, then try again")
        return null
    }

    private fun launchSpotifyApp(): Boolean {
        val pm = app.packageManager
        val intent = APP_PACKAGES.firstNotNullOfOrNull { pm.getLeanbackLaunchIntentForPackage(it) ?: pm.getLaunchIntentForPackage(it) }
            ?: return false
        return try { app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (e: Exception) { false }
    }

    private fun notice(msg: String) {
        noticeJob?.cancel()
        _notice.value = msg
        noticeJob = musicScope.launch { delay(10_000); _notice.value = null }
    }
}
