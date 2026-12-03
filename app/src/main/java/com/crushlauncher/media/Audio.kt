package com.crushlauncher.media

import android.Manifest
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import android.util.Log
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.widgets.httpGet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "Audio"
private const val FRAME_MS = 16L // ~60 a second: the least delay between a hit and the picture
private const val SILENT_MS = 4_000L
private const val PROBE_BATCH = 16
private const val RETRY_BPM_MS = 30_000L // tempo lookup failed: ask again after this
private const val SEARCH_AGAIN_MS = 20_000L // no session with sound found: tempo for this long, then search again
private val SILENT_BANDS = List(BAR_BANDS) { 0f }

/**
 * The one shared source of [AudioLevels]. Real mode taps the device output mix with the platform
 * Visualizer (never the microphone); synthetic mode pulses at the track's tempo. Runs only while leased.
 */
object Audio {
    private val _levels = MutableStateFlow(AudioLevels.Zero)
    val levels: StateFlow<AudioLevels> = _levels
    private val _fallback = MutableStateFlow(false)
    /** True when sound reactivity was asked for but synthetic tempo levels are used instead. */
    val usingFallback: StateFlow<Boolean> = _fallback

    private val bpmCache = ConcurrentHashMap<String, Int>()
    private val bpmPending = ConcurrentHashMap.newKeySet<String>()

    internal val lease = Lease { run() }

    /** When playback last started: levels ease in from there over [RAMP_MS], so nothing jumps from still to full motion. */
    @Volatile private var rampStart = 0L
    /** Real capture has delivered sound in this process: from then on silence is real silence (volume 0, a quiet part), never the tempo fallback. */
    @Volatile private var captureWorks = false
    /** The output mix stayed silent while music played (encoded/surround output); then [lastSession] is tapped instead. */
    @Volatile private var mixSilent = false
    @Volatile private var lastSession = 0
    private fun publish(l: AudioLevels) { _levels.value = rampLevels(l, (System.currentTimeMillis() - rampStart) / RAMP_MS.toFloat()) }

    private suspend fun run() {
        try {
            val app = Spotify.appContext()
            val reactive = Prefs(app).string("music.reactive", "false").map { it == "true" }
            val playing = Music.nowPlaying.map { it?.isPlaying == true }.distinctUntilChanged()
            combine(reactive, playing) { r, p -> r to p }.distinctUntilChanged().collectLatest { (r, p) ->
                if (!p) { _levels.value = AudioLevels.Zero; return@collectLatest }
                rampStart = System.currentTimeMillis()
                val granted = app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                Log.i(TAG, if (r && granted) "levels: capturing the output mix" else "levels: tempo (reactive=$r, permission=$granted)")
                // real() returns only on failure; a cancel ends the whole block.
                if (r && granted && (mixSilent || !real(0))) {
                    // Silent mix: on a TV that encodes its output (surround), music bypasses the mix. Its own session still taps.
                    // Remembered for this process, with the session found, so the next start goes straight there (~1 s, not ~9 s).
                    mixSilent = true
                    while (true) {
                        val s = coroutineScope {
                            val tempo = launch { synthetic() } // the glow keeps moving while the sessions are searched
                            (lastSession.takeIf { it > 0 && sessionHasSound(it) } ?: findPlayingSession(app)).also { tempo.cancel() }
                        }
                        if (s != null) { lastSession = s; real(s) } // returns when that session goes quiet (next track, new player)
                        _fallback.value = true
                        withTimeoutOrNull(SEARCH_AGAIN_MS) { synthetic() } // the tempo meanwhile, then look again
                    }
                }
                _fallback.value = r
                synthetic()
            }
        } finally {
            _levels.value = AudioLevels.Zero
            _fallback.value = false
        }
    }

    private suspend fun synthetic() {
        while (true) {
            Music.nowPlaying.value?.let { s -> publish(syntheticLevels(bpmFor(s), positionNow(s, System.currentTimeMillis()))) }
            delay(FRAME_MS)
        }
    }

    /**
     * Finds the audio session that is playing sound, for TVs whose output mix is idle while music plays (the Shield in
     * surround mode routes it to a bus and a Dolby encoder; the mix capture then hears silence). Android 11 numbers sessions
     * 9, 17, 25…, and the next free number bounds the search: each candidate is listened to for a moment, the first with sound wins.
     */
    private suspend fun findPlayingSession(app: android.content.Context): Int? {
        val top = (app.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager).generateAudioSessionId()
        val start = android.os.SystemClock.elapsedRealtime()
        var tries = 0
        // Newest and oldest alternately: a player made just now sits near the top, one kept since its app started near the bottom.
        val ids = (9 until top step 8).toList()
        // The newest 8 (64 ids) first: the active player is almost always among them; the rest follow, as before.
        val recent = ids.takeLast(8).asReversed()
        val rest = ids.dropLast(8)
        val order = sequence { var lo = 0; var hi = rest.lastIndex; while (lo <= hi) { yield(rest[hi]); if (lo < hi) yield(rest[lo]); hi--; lo++ } }
        // In batches: a new capture needs ~150 ms before it delivers data, so the candidates are listened to together.
        for (batch in sequenceOf(recent).filter { it.isNotEmpty() } + order.chunked(PROBE_BATCH)) {
            tries += batch.size
            heardIn(batch)?.let { id -> Log.i(TAG, "levels: capturing session $id (found in $tries tries, ${android.os.SystemClock.elapsedRealtime() - start} ms)"); return id }
        }
        Log.w(TAG, "levels: no session with sound below $top ($tries tries, ${android.os.SystemClock.elapsedRealtime() - start} ms)")
        return null
    }

    /** The first of [ids] whose session plays sound within ~250 ms, or null. */
    private suspend fun heardIn(ids: List<Int>): Int? {
        val vs = ids.mapNotNull { id ->
            try { id to Visualizer(id).apply { captureSize = Visualizer.getCaptureSizeRange()[0]; enabled = true } } catch (e: Exception) { null } // no such session, or not allowed
        }
        try {
            val buf = ByteArray(Visualizer.getCaptureSizeRange()[0])
            for (i in 0 until 5) {
                delay(50)
                for ((id, v) in vs) if (v.getFft(buf) == Visualizer.SUCCESS && buf.any { kotlin.math.abs(it.toInt()) > 2 }) return id
            }
            return null
        } finally {
            vs.forEach { (_, v) -> runCatching { v.enabled = false; v.release() } }
        }
    }

    private suspend fun sessionHasSound(id: Int): Boolean = heardIn(listOf(id)) == id

    /** Taps [session] (0: the whole output mix). Returns false when capture failed or stayed silent; never returns while it works. */
    private suspend fun real(session: Int): Boolean {
        var measured = false
        var asPlayed = false
        var made: Visualizer? = null
        val v = try {
            Visualizer(session).also { made = it }.apply {
                enabled = false
                captureSize = Visualizer.getCaptureSizeRange()[1].coerceAtMost(1024)
                // As played, the data follows the volume; the default normalises every buffer to full scale, so loud and quiet look alike.
                asPlayed = runCatching { setScalingMode(Visualizer.SCALING_MODE_AS_PLAYED) == Visualizer.SUCCESS }.getOrDefault(false)
                measured = runCatching { setMeasurementMode(Visualizer.MEASUREMENT_MODE_PEAK_RMS) == Visualizer.SUCCESS }.getOrDefault(false)
                enabled = true
            }
        } catch (e: Exception) {
            Log.w(TAG, "Visualizer unavailable: ${e.javaClass.simpleName}")
            runCatching { made?.release() } // setup threw after the native object existed
            return false
        }
        try {
            val buf = ByteArray(v.captureSize)
            val analyzer = Analyzer(v.captureSize, v.samplingRate / 1000) // reported in milliHertz
            val peakRms = Visualizer.MeasurementPeakRms()
            var lastSound = System.currentTimeMillis()
            var lastNs = System.nanoTime()
            while (true) {
                if (v.getFft(buf) != Visualizer.SUCCESS) return false
                val ns = System.nanoTime()
                val rms = if (measured && v.getMeasurementPeakRms(peakRms) == Visualizer.SUCCESS) peakRms.mRms / 100f else null // millibels
                val l = analyzer.update(buf, rms, (ns - lastNs) / 1e9f)
                lastNs = ns
                val now = System.currentTimeMillis()
                if (maxOf(l.bass, l.mid, l.treble) > 0.01f) { lastSound = now; captureWorks = true }
                if ((session != 0 || !captureWorks) && now - lastSound > SILENT_MS) { // a session can end (next track): look again
                    // Some boxes return zeros as played: try the normalised data once before giving up on capture.
                    if (asPlayed && runCatching { v.enabled = false; v.setScalingMode(Visualizer.SCALING_MODE_NORMALIZED); v.enabled = true }.isSuccess) {
                        asPlayed = false; lastSound = now; continue
                    }
                    // Silent from the start may mean capture is blocked on this device: fall back to the tempo. Once it has
                    // worked, silence is genuine and the visuals rest.
                    Log.w(TAG, "capture stayed silent for ${SILENT_MS / 1000} s: falling back to the tempo")
                    return false
                }
                publish(l.copy(bands = l.bands.ifEmpty { SILENT_BANDS }))
                _fallback.value = false
                delay(FRAME_MS)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "capture failed: ${e.javaClass.simpleName}")
            return false
        } finally {
            runCatching { v.enabled = false; v.release() }
        }
    }

    private fun putBpm(id: String, bpm: Int) {
        if (bpmCache.size > 500) bpmCache.clear() // bounded over weeks of uptime
        bpmCache[id] = bpm
    }

    private fun bpmFor(s: NowPlayingState): Int {
        bpmCache[s.trackId]?.let { return it }
        val isrc = s.isrc?.filter { it.isLetterOrDigit() } ?: return tempoOrDefault(null) // not looked up yet
        if (isrc.isEmpty()) return tempoOrDefault(null).also { putBpm(s.trackId, it) }
        if (bpmPending.add(s.trackId)) {
            musicScope.launch(Dispatchers.IO) {
                try { putBpm(s.trackId, tempoOrDefault(parseBpm(httpGet("https://api.deezer.com/track/isrc:$isrc")))) }
                catch (e: Exception) { if (e is CancellationException) throw e; delay(RETRY_BPM_MS) } // offline: not cached; the pending marker doubles as the backoff
                finally { bpmPending.remove(s.trackId) }
            }
        }
        return tempoOrDefault(null)
    }
}

internal const val RAMP_MS = 2_500L

/** [l] scaled by an eased ramp at [progress] (0 = playback just started, 1 = full); past 1 it is [l] unchanged. */
internal fun rampLevels(l: AudioLevels, progress: Float): AudioLevels {
    if (progress >= 1f) return l
    val p = progress.coerceIn(0f, 1f)
    val k = p * p * (3f - 2f * p)
    return AudioLevels(l.bass * k, l.mid * k, l.treble * k, l.beat * k, l.lowMid * k, l.highMid * k, l.bands.map { it * k }, l.spectrum.map { it * k }, l.loudness * k)
}

