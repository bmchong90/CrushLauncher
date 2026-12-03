package com.crushlauncher.media.viz

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.crushlauncher.media.LocalAnimate
import com.crushlauncher.media.sampleScreenColors

/**
 * Calm POV footage (drives, rain, coast) as a muted wallpaper. Every clip is from Mixkit (Mixkit Free License: free to use, no
 * attribution) and is streamed from its own direct file; all are H.264 MP4, 1280x720. [place] is only what the clip shows
 * (Mixkit does not say where they were shot).
 */
internal class WallClip(val url: String, val place: String, val source: String = "Mixkit", val license: String = "Mixkit Free License")

private fun mixkit(id: Int, place: String) = WallClip("https://assets.mixkit.co/videos/$id/$id-720.mp4", place)

internal val WallClips = listOf(
    mixkit(27717, "Night drive"),
    mixkit(42039, "Night traffic from inside a car"),
    mixkit(10014, "Fast night drive through the city"),
    mixkit(47615, "Highway at night"),
    mixkit(50990, "City night drive, timelapse"),
    mixkit(42037, "Car window at night"),
    mixkit(41161, "Main avenue at night"),
    mixkit(28092, "Cars in the rain"),
    mixkit(47701, "Coast road at sunset"),
    mixkit(47702, "Beach drive at sunset"),
    mixkit(48490, "Foggy curved road"),
    mixkit(45312, "Forest road"),
    mixkit(45257, "Mountain drive"),
    mixkit(45258, "Autumn highway"),
    mixkit(20039, "Mountain road"),
    mixkit(48489, "Straight road to the mountains"),
    mixkit(28777, "Empty countryside road"),
    mixkit(42368, "Highway, sunny day"),
    mixkit(40, "Suspension bridge traffic"),
)

private const val FADE_MS = 1200L
private const val MAX_PLAY_MS = 45_000
private const val PREPARE_TIMEOUT_MS = 10_000L
private const val TICK_MS = 250L
private const val START_DELAY_MS = 300L // cycling quickly past this wallpaper never creates a player
private const val RETRY_AFTER_FAILS_MS = 60_000L

/** (sx, sy) for [TextureView.setTransform] so a [vw]x[vh] video fills a [w]x[h] view cropped to the centre (the view starts out stretched). */
internal fun cropScale(vw: Int, vh: Int, w: Int, h: Int): Pair<Float, Float> {
    if (vw <= 0 || vh <= 0 || w <= 0 || h <= 0) return 1f to 1f
    val k = maxOf(w / vw.toFloat(), h / vh.toFloat())
    return vw * k / w to vh * k / h
}

/** When the clip of [durMs] hands over to the next: after 45 s, or one fade before its end. */
internal fun handoverAt(durMs: Int): Int = if (durMs <= 0) MAX_PLAY_MS else minOf(MAX_PLAY_MS, maxOf(durMs - FADE_MS.toInt(), 1_000)) // <= 0: length unknown (streamed)

private enum class S { EMPTY, PREPARING, READY, FADING }

private class Slot(context: Context, val onSize: () -> Unit) {
    var mp: MediaPlayer? = null
    var surface: Surface? = null
    var state = S.EMPTY
    var started = false
    var clip: WallClip? = null
    var done = false
    var since = 0L
    val view = TextureView(context).apply {
        alpha = 0f
        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                surface = Surface(st); runCatching { mp?.setSurface(surface) }; fit()
            }
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = fit()
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                runCatching { mp?.setSurface(null) }; surface?.release(); surface = null; return true
            }
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
        }
    }

    fun fit() {
        val p = mp ?: return
        if (state == S.EMPTY || state == S.PREPARING) return
        val (sx, sy) = cropScale(p.videoWidth, p.videoHeight, view.width, view.height)
        view.setTransform(Matrix().apply { setScale(sx, sy, view.width / 2f, view.height / 2f) })
    }

    fun release() {
        mp?.let { p ->
            // Detach the surface here, on the main thread: the next player takes it at once, while this release may still be blocked.
            runCatching { p.setOnPreparedListener(null); p.setOnErrorListener(null); p.setOnCompletionListener(null); p.setSurface(null) }
            Thread { runCatching { p.release() } }.start() // release() can block for a network prepare in flight
        }
        mp = null; state = S.EMPTY; started = false; done = false
    }
}

/** What the last deck had on screen when it was released (its clip, how far in, the clips queued after it), and when. */
/** What the drive footage shows right now, for the channel's details corner. */
internal object WallCaption { val place = kotlinx.coroutines.flow.MutableStateFlow<String?>(null) }

private object WallResume {
    var clip: WallClip? = null
    var posMs = 0
    var order: List<WallClip> = emptyList()
    var at = 0L
}

/** Two players alternating: one shows, the other prepares the next clip, then they crossfade. Main thread only. */
private class Deck(context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private val order = ArrayDeque<WallClip>()
    private val a = Slot(context) {}
    private val b = Slot(context) {}
    private var front = a
    private var failures = 0
    private var running = false
    private var released = false
    private var retryAt = 0L // after a run of failures: no new loads until then
    val views get() = a.view to b.view

    private var picked = false // the first load has looked for a deck to pick up from
    private var seekTo = 0 // where that first clip starts
    private var quick = false // it fades in fast: it is the picture that was just on screen

    private fun next(): WallClip {
        if (!picked) {
            picked = true // looked for at the first load, not on creation: closing full screen builds this deck before the old one goes
            if (SystemClock.elapsedRealtime() - WallResume.at < RESUME_MS) WallResume.clip?.let { c -> order.addAll(WallResume.order); seekTo = WallResume.posMs; quick = true; return c }
        }
        if (order.isEmpty()) order.addAll(WallClips.shuffled())
        return order.removeFirst()
    }

    fun setRunning(on: Boolean) {
        if (on == running || released) return
        running = on
        if (on) {
            val now = SystemClock.elapsedRealtime()
            for (s in listOf(a, b)) { s.since = now; if (s.started) runCatching { s.mp?.start() } }
            handler.postDelayed(tick, START_DELAY_MS)
        } else {
            handler.removeCallbacks(tick)
            for (s in listOf(a, b)) if (s.started) runCatching { s.mp?.pause() }
        }
    }

    fun release() {
        front.takeIf { it.started }?.let { f -> // what is on screen, for a deck built right after this one (full screen)
            WallResume.clip = f.clip; WallResume.posMs = runCatching { f.mp?.currentPosition }.getOrNull() ?: 0
            WallResume.order = order.toList(); WallResume.at = SystemClock.elapsedRealtime()
        }
        running = false; released = true
        handler.removeCallbacksAndMessages(null)
        a.release(); b.release()
    }

    private fun load(s: Slot) {
        s.release()
        s.state = S.PREPARING; s.since = SystemClock.elapsedRealtime()
        runCatching {
            val c = next()
            val seek = seekTo.also { seekTo = 0 }
            s.clip = c
            val p = MediaPlayer()
            s.mp = p
            p.setVolume(0f, 0f)
            p.setOnVideoSizeChangedListener { _, _, _ -> s.fit() }
            p.setOnPreparedListener { if (seek > 0) runCatching { p.seekTo(seek) }; s.state = S.READY; failures = 0; s.fit() }
            p.setOnCompletionListener { s.done = true }
            p.setOnErrorListener { _, _, _ -> fail(s); true }
            s.surface?.let { p.setSurface(it) }
            p.setDataSource(c.url)
            p.prepareAsync()
        }.onFailure { fail(s) }
    }

    private fun fail(s: Slot) {
        s.release()
        if (++failures > WallClips.size) { // nothing plays: wait a minute (Wi-Fi may be back), keep whatever still plays
            failures = 0; retryAt = SystemClock.elapsedRealtime() + RETRY_AFTER_FAILS_MS
            for (x in listOf(a, b)) if (!x.started) x.view.alpha = 0f
        }
    }

    private val tick: Runnable = object : Runnable {
        override fun run() {
            if (!running) return
            runCatching { step() }.onFailure {
                val f = front
                val o = if (f === a) b else a
                fail(f)
                f.view.alpha = 0f // emptied: no frozen last frame left on screen
                if (o.state == S.READY) { // step() only promotes after f.started, so hand over here
                    o.mp?.start(); o.started = true; WallCaption.place.value = o.clip?.place
                    o.view.alpha = 1f; front = o
                }
            }
            if (running) handler.postDelayed(this, TICK_MS)
        }
    }

    private fun step() {
        val f = front
        val o = if (f === a) b else a
        val now = SystemClock.elapsedRealtime()
        if (now >= retryAt) {
            if (f.state == S.EMPTY) load(f)
            else if (o.state == S.EMPTY) load(o)
        }
        for (s in listOf(f, o)) if (s.state == S.PREPARING && now - s.since > PREPARE_TIMEOUT_MS) fail(s)
        if (f.state == S.READY && !f.started) {
            f.mp?.start(); f.started = true; WallCaption.place.value = f.clip?.place
            f.view.animate().alpha(1f).setDuration(if (quick) 250L else FADE_MS).start(); quick = false
        }
        val p = f.mp
        if (f.started && p != null && o.state == S.READY && (f.done || p.currentPosition >= handoverAt(p.duration))) {
            o.mp?.start(); o.started = true; WallCaption.place.value = o.clip?.place
            // Only the upper view fades, over the other at full strength, so the picture never dips towards dark mid-way.
            if (o === b) { o.view.animate().alpha(1f).setDuration(FADE_MS).withEndAction { f.view.alpha = 0f }.start() }
            else { o.view.alpha = 1f; f.view.animate().alpha(0f).setDuration(FADE_MS).start() }
            f.state = S.FADING
            front = o
            handler.postDelayed({ if (f.state == S.FADING) f.release() }, FADE_MS + 100)
        }
    }
}

/** The "City drive" wallpaper: muted footage on TextureViews, playing only while the app is in front and the channel is on screen. */
@Composable
fun VideoWallViz(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val deck = remember { WallCaption.place.value = null; Deck(context) } // the last wallpaper's caption goes until a clip starts
    val visible = LocalAnimate.current
    val inFront = remember { booleanArrayOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    val seen = remember { booleanArrayOf(true) }.also { it[0] = visible } // the observer below outlives this composition: it reads the latest
    DisposableEffect(owner, deck) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) { inFront[0] = false; deck.setRunning(false) }
            else if (e == Lifecycle.Event.ON_START) { inFront[0] = true; deck.setRunning(seen[0]) }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs); deck.release() }
    }
    SideEffect { deck.setRunning(visible && inFront[0]) }
    Box(modifier.sampleScreenColors(visible)) {
        val (x, y) = deck.views
        AndroidView({ x }, Modifier.fillMaxSize())
        AndroidView({ y }, Modifier.fillMaxSize())
    }
}

