package com.crushlauncher.media

import android.graphics.drawable.BitmapDrawable
import com.crushlauncher.ui.theme.rememberSnapFirstColor
import com.crushlauncher.ui.theme.startFade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.composed
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.drawscope.clipPath
import com.crushlauncher.ui.theme.drawDitheredRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.util.lerp
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.request.ImageRequest
import com.crushlauncher.ui.theme.drawDitheredCircle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

private fun RoundRect.shrink(d: Float): RoundRect {
    fun c(r: CornerRadius) = CornerRadius(max(0f, r.x - d), max(0f, r.y - d))
    return RoundRect(left + d, top + d, right - d, bottom - d, c(topLeftCornerRadius), c(topRightCornerRadius), c(bottomRightCornerRadius), c(bottomLeftCornerRadius))
}

/**
 * The glass edge shared by the bar and the card, inside [rr]: a hairline brightest at the top, a thin inner glow band (light
 * caught in a thick edge), a specular line along the top that fades towards the sides and a softer one along the bottom.
 * [tint] colours the highlights, [k] scales them. Build it in a cache block; the result only draws.
 */
internal fun CacheDrawScope.glassRims(rr: RoundRect, tint: Color, k: Float, strength: Float = 1f): DrawScope.() -> Unit {
    val hair = 1.dp.toPx()
    val band = 3.dp.toPx()
    val s = k * strength
    val w = White(tint)
    fun v(vararg stops: Pair<Float, Float>) = Brush.verticalGradient(*stops.map { it.first to tint.copy(alpha = it.second * s) }.toTypedArray(), startY = rr.top, endY = rr.bottom)
    val edge = Path().apply { addRoundRect(rr.shrink(hair / 2)) }
    val inner = Path().apply { addRoundRect(rr.shrink(hair + band / 2)) }
    val edgeBrush = v(0f to 0.36f, 0.3f to 0.1f, 0.7f to 0.05f, 1f to 0.16f)
    val bandBrush = v(0f to 0.16f, 0.5f to 0.03f, 1f to 0.09f)
    val mt = max(rr.topLeftCornerRadius.x * 0.9f, (rr.right - rr.left) * 0.03f)
    val mb = max(rr.bottomLeftCornerRadius.x * 0.9f, (rr.right - rr.left) * 0.03f)
    fun line(m: Float, a: Float) = Brush.horizontalGradient(0f to Color.Transparent, 0.5f to w.copy(alpha = a * s), 1f to Color.Transparent, startX = rr.left + m, endX = rr.right - m)
    val top = line(mt, 0.6f)
    val bottom = line(mb, 0.22f)
    val ty = rr.top + hair * 1.2f
    val by = rr.bottom - hair * 1.5f
    return {
        drawPath(inner, bandBrush, style = Stroke(band))
        drawPath(edge, edgeBrush, style = Stroke(hair))
        drawLine(top, Offset(rr.left + mt, ty), Offset(rr.right - mt, ty), 1.5.dp.toPx(), StrokeCap.Round)
        drawLine(bottom, Offset(rr.left + mb, by), Offset(rr.right - mb, by), 1.dp.toPx(), StrokeCap.Round)
    }
}

private fun White(tint: Color) = lerp(tint, Color.White, 0.6f)

/**
 * The top bar's material, after Apple's liquid glass: a neutral smoky body with a milky frost (no backdrop blur before Android
 * 12), edges that pool light inwards like a lens, a thin specular rim lit at the top-left and bottom-right corners, and a soft
 * shadow outside. A hint of the music palette tints it while it plays; [docked] (0..1) makes it a little more opaque.
 * The rim's two highlights drift slowly round the edge ([rimTurn]), drawn in a layer of their own so only the hairline redraws.
 */
fun Modifier.liquidGlass(shape: Shape, docked: State<Float>, glow: MusicGlow?): Modifier = composed {
    val at = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val spin = remember { mutableFloatStateOf(0f) } // turns
    LaunchedEffect(Unit) { var t0 = -1L; while (true) withFrameNanos { n -> if (t0 < 0) t0 = n; spin.floatValue = rimTurn((n - t0) / 1e9) } }
    Modifier.onGloballyPositioned { at[0] = it }.drawWithCache {
    val live = glow?.live?.value ?: 0f
    val c1 = glow?.c1?.value ?: Color.White
    val d = docked.value
    val rr = (shape.createOutline(size, layoutDirection, this) as Outline.Rounded).roundRect
    val body = Path().apply { addRoundRect(rr) }
    val fill = Brush.verticalGradient(
        0f to lerp(Color(0xFF17181C), c1, 0.14f * live).copy(alpha = 0.78f + 0.08f * d),
        1f to lerp(Color(0xFF0A0B0D), c1, 0.1f * live).copy(alpha = 0.74f + 0.08f * d),
        startY = rr.top, endY = rr.bottom,
    )
    // Thinner fill over a backdrop, so its blurred colours show through.
    val clearFill = Brush.verticalGradient(
        0f to lerp(Color(0xFF17181C), c1, 0.14f * live).copy(alpha = 0.55f + 0.08f * d),
        1f to lerp(Color(0xFF0A0B0D), c1, 0.1f * live).copy(alpha = 0.5f + 0.08f * d),
        startY = rr.top, endY = rr.bottom,
    )
    val frost = SolidColor(Color.White.copy(alpha = 0.03f))
    // Lens: light gathered just inside the edge, in rings that fade inwards (brighter along the top).
    val ringW = 2.dp.toPx()
    val rings = List(LENS_RINGS) { i -> Path().apply { addRoundRect(rr.shrink(ringW * (i + 0.5f))) } to 0.075f * (1f - i / LENS_RINGS.toFloat()).let { it * it } }
    val lensTint = Brush.verticalGradient(0f to Color.White, 1f to Color.White.copy(alpha = 0.55f), startY = rr.top, endY = rr.bottom)
    // Soft shadow under the glass, outside only.
    val shadowW = 3.dp.toPx()
    val shadows = List(SHADOW_RINGS) { i -> Path().apply { addRoundRect(rr.grow(shadowW * (i + 0.5f)).let { RoundRect(it.left, it.top + shadowW * 2, it.right, it.bottom + shadowW * 2, it.topLeftCornerRadius, it.topRightCornerRadius, it.bottomRightCornerRadius, it.bottomLeftCornerRadius) }) } to 0.07f * (1f - i / SHADOW_RINGS.toFloat()) }
    onDrawBehind {
        clipPath(body, ClipOp.Difference) { for ((p, a) in shadows) drawPath(p, Color.Black.copy(alpha = a * (1f - d)), style = Stroke(shadowW)) }
        val c = at[0]
        val backdrop = GlassBackdrop.draw.takeIf { c != null && c.isAttached }
        clipPath(body) {
            if (backdrop != null) backdrop(this, c!!.positionInWindow())
            drawDitheredRect(if (backdrop != null) clearFill else fill)
            drawRect(frost)
            for ((p, a) in rings) drawPath(p, lensTint, alpha = a, style = Stroke(ringW))
        }
    }
    }.graphicsLayer {}.drawWithCache {
        val live = glow?.live?.value ?: 0f
        val rimColor = lerp(Color.White, glow?.c1?.value ?: Color.White, 0.35f * live)
        val rr = (shape.createOutline(size, layoutDirection, this) as Outline.Rounded).roundRect
        val cx = (rr.left + rr.right) / 2; val cy = (rr.top + rr.bottom) / 2
        fun frac(x: Float, y: Float) = ((atan2(y - cy, x - cx) / (2 * PI.toFloat())) + 1f) % 1f
        val fTL = frac(rr.left, rr.top); val fBR = frac(rr.right, rr.bottom)
        // Specular rim: brightest where light would catch the corners (top-left, then bottom-right), a faint line elsewhere.
        val sweep = (Brush.sweepGradient(*Array(RIM_STOPS + 1) { k ->
            val f = k / RIM_STOPS.toFloat()
            f to rimColor.copy(alpha = 0.1f + 0.55f * max(rimBump(f - fTL), 0.6f * rimBump(f - fBR)))
        }, center = Offset(cx, cy)) as ShaderBrush).createShader(size)
        val rim = object : ShaderBrush() { override fun createShader(size: Size) = sweep } // one shader, turned by its matrix
        val turn = android.graphics.Matrix()
        val hair = 1.2.dp.toPx()
        val edge = Path().apply { addRoundRect(rr.shrink(hair / 2)) }
        onDrawBehind {
            turn.setRotate(spin.floatValue * 360f, cx, cy)
            sweep.setLocalMatrix(turn)
            drawPath(edge, rim, style = Stroke(hair))
        }
    }
}

private const val RIM_TURN_SEC = 30.0 // one turn round the edge, on average
private const val RIM_EASE_SEC = 14.0 // one slow-fast-slow cycle of its speed
private const val RIM_EASE = 0.75 // the speed swings between 0.25x and 1.75x the average

/** The rim's turn (0..1) after [sec] seconds: its speed eases up and down along a cosine, so it never starts or stops abruptly. */
internal fun rimTurn(sec: Double): Float {
    val w = 2 * PI / RIM_EASE_SEC
    val turns = (sec - RIM_EASE * kotlin.math.sin(w * sec) / w) / RIM_TURN_SEC
    return (turns - kotlin.math.floor(turns)).toFloat()
}

/** What runs under the top bar (the magazine) sets this to draw a blurred copy of itself; the bar paints it first. It gets the bar's top-left in window px. */
object GlassBackdrop { var draw by mutableStateOf<(DrawScope.(Offset) -> Unit)?>(null) }

private const val LENS_RINGS = 7
private const val SHADOW_RINGS = 5
private const val RIM_STOPS = 48

/** The rim's highlight around one corner, [df] turns away (wraps): 1 at the corner, 0 beyond 0.12 turns, a raised cosine between. */
internal fun rimBump(df: Float): Float {
    val x = abs(((df + 0.5f) % 1f + 1f) % 1f - 0.5f)
    return if (x >= 0.12f) 0f else 0.5f * (1f + cos(PI.toFloat() * x / 0.12f))
}

private fun RoundRect.grow(d: Float): RoundRect = shrink(-d)

private const val TURN_SEC = 10f
private const val ARC = 0.17f // half-width of the bright arc, in turns
private const val STOPS = 24

/** Degrees after [dtSec] more: one turn in about 10 s, a touch quicker with the eased [level] (0..1). Accumulated, so a speed change never jumps. */
fun advanceSpin(deg: Float, dtSec: Float, level: Float): Float =
    (deg + dtSec.coerceIn(0f, 0.1f) * (360f / TURN_SEC) * (1f + 0.3f * level.coerceIn(0f, 1f))) % 360f

/** Alpha of the hairline at [frac] turns from the arc's centre (wraps): [peak] at the centre, [base] outside the arc, a raised cosine between. */
fun arcAlpha(frac: Float, base: Float, peak: Float): Float {
    val d = abs(((frac + 0.5f) % 1f + 1f) % 1f - 0.5f)
    return if (d >= ARC) base else base + (peak - base) * 0.5f * (1f + cos(PI.toFloat() * d / ARC))
}

/** How much of the picker row shows at the bottom edge while it rests below the fold. */
fun peekHeight(rowHeight: Float) = rowHeight * 0.11f

/** The page's translationY (px, up is negative) at scroll [progress] 0..1. */
fun pageShift(progress: Float, travel: Float) = -progress.coerceIn(0f, 1f) * travel

/** A sweep-gradient brush around [center] with the bright arc at [deg] degrees (clockwise from 3 o'clock). */
fun spinBrush(center: Offset, color: Color, deg: Float, base: Float, peak: Float): Brush {
    val p0 = deg / 360f
    return Brush.sweepGradient(*Array(STOPS + 1) { k -> val f = k / STOPS.toFloat(); f to color.copy(alpha = arcAlpha(f - p0, base, peak)) }, center = center)
}

/**
 * What the home bar and the music card share while music plays: [live] 0 (nothing to show), 0.4 (paused: dim and still) or
 * 1 (playing), [time] that only runs while playing, eased [levels] and two palette colours that fade slowly. All of it is read
 * in draw lambdas only.
 */
class MusicGlow(
    val live: State<Float>, val time: State<Float>, val c1: State<Color>, val c2: State<Color>,
    /** Always the album palette (the music card stays album-based); [c1]/[c2] follow the screen when it has vivid colours. */
    val art1: State<Color>, val art2: State<Color>,
) {
    var levels: () -> AudioLevels = { AudioLevels.Zero }
    /** 0..1, fades over 1.5 s with playback (not paused): the bar halo's presence. */
    var halo: State<Float> = mutableFloatStateOf(0f)
    /** The halo's motion state. Kept here, not in its draw cache, which is rebuilt whenever the bar's shape animates (expand, dock). */
    internal val haloOwn = FloatArray(HALO_POINTS)
    internal var haloLast = -1f
    internal var haloEnv = 0f
    internal val wisps = Wisps()
    internal val strands = Strands()
    private var deg = 0f
    private var last = -1f
    private var hit = 0f
    private var avg = 0f
    private var lastHit = -1f
    /** The un-eased levels: the equalizer bars have their own, faster smoothing. */
    var raw: () -> AudioLevels = { AudioLevels.Zero }
    private val bar = FloatArray(BAR_BANDS)
    private var lastBar = -1f

    /** Per-bar heights 0..1 from real capture (once per clock tick), or null while the levels carry no spectrum (tempo fallback). */
    fun bars(): FloatArray? {
        // From the tilt-corrected, auto-gained spectrum (as the bottom glow), four of its bands per bar, the strongest of each:
        // raw band energy put nearly all of music's weight in the lowest bar, so only the left one moved.
        val l = raw()
        val sp = l.spectrum
        val per = SPECTRUM_BANDS / BAR_BANDS
        val b = if (sp.size == SPECTRUM_BANDS) List(BAR_BANDS) { g -> (0 until per).maxOf { sp[g * per + it] } } else l.bands
        if (b.size != BAR_BANDS) return null
        val t = time.value
        if (lastBar >= 0f && t != lastBar) for (i in 0 until BAR_BANDS) bar[i] = barFollow(bar[i], b[i], t - lastBar)
        lastBar = t
        return bar
    }

    /** The strong-hit envelope (0..1); advances once per clock tick however many callers draw in it. */
    fun hit(): Float {
        val t = time.value
        if (lastHit >= 0f && t != lastHit) {
            val dt = (t - lastHit).coerceIn(0f, 0.1f)
            val l = levels()
            hit = strongHit(hit, l.bass, l.beat, avg, dt)
            avg += (l.bass - avg) * (dt / 1.5f).coerceAtMost(1f)
        }
        lastHit = t
        return hit
    }

    /** The arc's angle; advances once per clock tick however many callers draw in it. */
    fun angle(): Float {
        val t = time.value
        if (last >= 0f && t != last) deg = advanceSpin(deg, t - last, levels().bass)
        last = t
        return deg
    }
}

val LocalMusicGlow = staticCompositionLocalOf<MusicGlow?> { null }

private val IdleLevels: () -> AudioLevels = { AudioLevels.Zero }

/** Keeps no audio tap and no clock while nothing plays; paused it dims and holds still. */
@Composable
fun rememberMusicGlow(): MusicGlow {
    // 0 nothing, 1 paused, 2 playing: the state carries the position, so collecting it whole would recompose the bar on every poll.
    fun stateOf(s: NowPlayingState?) = if (s == null) 0 else if (s.isPlaying) 2 else 1
    val np by remember { Music.nowPlaying.map(::stateOf).distinctUntilChanged() }.collectAsState(stateOf(Music.nowPlaying.value)) // the real start value: no fade-in replay on return
    val ready by Music.ready.collectAsState()
    val colors by Music.palette.collectAsState()
    val playing = ready && np == 2
    val live = animateFloatAsState(if (!(ready && np != 0)) 0f else if (playing) 1f else 0.4f, startFade(1200), label = "glow")
    val time = rememberClock(playing)
    val raw = if (playing) rememberAudioLevels() else IdleLevels
    val levels = rememberEased(raw, time)
    val first = colors.firstOrNull() ?: Color.White
    val art1 = rememberSnapFirstColor(first, tween(1200), Color.White)
    val art2 = rememberSnapFirstColor(colors.getOrNull(1) ?: first, tween(1200), Color.White)
    val screen by ScreenColors.colors.collectAsState()
    val s1 = screen?.firstOrNull() ?: first
    val c1 = rememberSnapFirstColor(s1, startFade(1800), Color.White)
    val c2 = rememberSnapFirstColor(screen?.let { it.getOrNull(1) ?: it.firstOrNull() } ?: colors.getOrNull(1) ?: first, startFade(1800), Color.White)
    val halo = animateFloatAsState(if (playing) 1f else 0f, startFade(1500), label = "halo")
    return remember { MusicGlow(live, time, c1, c2, art1, art2) }.also { it.levels = levels; it.raw = raw; it.halo = halo }
}

/**
 * Strong-hit envelope 0..1 from eased levels: jumps up when the eased [beat] is high or [bass] is well above its running
 * average [bassAvg], then relaxes over about 0.8 s. Ordinary steady music stays near 0. Thresholds tuned by eye, not on real audio.
 */
fun strongHit(prev: Float, bass: Float, beat: Float, bassAvg: Float, dtSec: Float): Float {
    val trig = maxOf((beat - 0.6f) / 0.3f, (bass - bassAvg - 0.1f) / 0.2f).coerceIn(0f, 1f)
    return maxOf(trig, prev - dtSec.coerceIn(0f, 0.1f) / 0.8f)
}

private const val HALO_POINTS = 240
private const val HALO_REPEATS = 5
private const val SEAM = 0.08f

// Rings across the glow: two feathering inwards, the outline, then five outwards on a gaussian-like fall (no linear ramp).
// Positions are in units of the inner fade (negative) or of the reach (0 at the outline, 1 at the end).
private val HALO_POS = floatArrayOf(-1f, -0.5f, 0f, 0.2f, 0.4f, 0.6f, 0.8f, 1f)
private val HALO_ALPHA = floatArrayOf(0f, 0.35f, 1f, 0.88f, 0.6f, 0.32f, 0.13f, 0f)
private const val HALO_RINGS = 8

/** Frequency position (0 low .. 1 high) of [u] (0..1 around the outline) when the sweep repeats [repeats] times. */
internal fun stretchPos(u: Float, repeats: Int): Float { val x = u * repeats; return x - kotlin.math.floor(x) }

/**
 * Level at [u] around the outline: the [bands] (low to high, first [n] used) interpolated across each stretch. Over the last
 * [SEAM] of a stretch it blends into the first band's level, which is where the next stretch starts, so there is no step.
 */
internal fun spectrumLevel(u: Float, repeats: Int, bands: FloatArray, n: Int = bands.size): Float {
    fun at(p: Float): Float {
        val x = p.coerceIn(0f, 1f) * (n - 1)
        val i = x.toInt().coerceAtMost(n - 2)
        return bands[i] + (bands[i + 1] - bands[i]) * (x - i)
    }
    val p = stretchPos(u, repeats)
    if (p <= 1f - SEAM) return at(p)
    val w = ((p - (1f - SEAM)) / SEAM).coerceIn(0f, 1f)
    return at(p) + (at(0f) - at(p)) * (w * w * (3f - 2f * w))
}

/** Outward reach in dp: [quiet] at level 0 up to [full] at level 1. */
internal fun haloReach(level: Float, quiet: Float = 4.5f, full: Float = 20f) = quiet + (full - quiet) * level.coerceIn(0f, 1f)

/**
 * Spectrum glow wrapped around the bar's outline: the frequency axis (low to high) runs five times around it, each point with
 * its own attack/release level. A triangle strip with a colour per vertex (transparent just inside the outline, the glow's alpha
 * on it, transparent at the outer reach), so it feathers away behind the glass instead of being clipped. Draw only, drawn
 * behind the glass; [fade] (0..1) and [yShift] (px) are read in the draw phase. The mesh and paint are reused every frame.
 */
fun Modifier.musicHalo(glow: MusicGlow, shape: Shape, fade: () -> Float, yShift: () -> Float): Modifier = drawWithCache {
    val o = shape.createOutline(size, layoutDirection, this) as Outline.Rounded
    val measure = PathMeasure().apply { setPath(Path().apply { addRoundRect(o.roundRect) }, true) }
    val len = measure.length
    val n = HALO_POINTS
    val px = FloatArray(n); val py = FloatArray(n); val nx = FloatArray(n); val ny = FloatArray(n)
    val cx = size.width / 2f; val cy = size.height / 2f
    for (i in 0 until n) {
        val d = len * i / n
        val p = measure.getPosition(d); val tg = measure.getTangent(d)
        var x = tg.y; var y = -tg.x
        if (x * (p.x - cx) + y * (p.y - cy) < 0f) { x = -x; y = -y } // point away from the centre
        px[i] = p.x; py[i] = p.y; nx[i] = x; ny[i] = y
    }
    val rr = HALO_RINGS
    val verts = FloatArray(n * rr * 2); val cols = IntArray(n * rr)
    val idx = ShortArray(n * (rr - 1) * 6)
    var m = 0
    for (i in 0 until n) { val j = (i + 1) % n; for (r in 0 until rr - 1) {
        val a = rr * i + r; val b = a + 1; val c = rr * j + r; val d = c + 1
        for (v in intArrayOf(a, b, c, b, d, c)) idx[m++] = v.toShort()
    } }
    val own = glow.haloOwn; val bands = FloatArray(SPECTRUM_BANDS)
    // Screen blend: the halo only ever adds light to what is behind it (never a dark or opaque smear), and the bar's glass is drawn over it, so its text is untouched.
    val paint = android.graphics.Paint().apply { isDither = true; xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SCREEN) }
    val inner = 14.dp.toPx(); val dens = density
    onDrawBehind {
        val f = glow.halo.value * fade()
        if (f <= 0.003f || len <= 0f) { glow.wisps.reset(); glow.strands.reset(); return@onDrawBehind }
        val t = glow.time.value
        val dt = if (glow.haloLast < 0f) 1f else t - glow.haloLast
        glow.haloLast = t
        val raw = glow.raw()
        val nb = if (raw.spectrum.size == SPECTRUM_BANDS) { for (k in 0 until SPECTRUM_BANDS) bands[k] = raw.spectrum[k] * (0.3f + 0.7f * raw.loudness); SPECTRUM_BANDS }
        else { bands[0] = raw.bass; bands[1] = raw.lowMid; bands[2] = raw.highMid; bands[3] = raw.treble; 4 }
        // Eases the motion in when the halo first appears (even mid-song), like the bottom glow; survives cache rebuilds.
        val env = kotlin.math.min(1f, glow.haloEnv + dt.coerceIn(0f, 0.1f) * 1000f / RAMP_MS).also { glow.haloEnv = it }
        val ease = env * env * (3f - 2f * env)
        val hit = glow.hit() * ease
        val c1 = glow.c1.value.toArgb(); val c2 = glow.c2.value.toArgb()
        val twoPi = 2f * PI.toFloat()
        for (i in 0 until n) {
            val u = i / n.toFloat()
            val ripple = 1f + 0.25f * sin(twoPi * 3f * u - t * 1.1f)
            own[i] = attackRelease(own[i], (spectrumLevel(u, HALO_REPEATS, bands, nb) * ease).coerceIn(0f, 1f), dt, release = 0.8f, attack = 0.08f)
            val lvl = (own[i] * ripple + 0.15f * hit).coerceIn(0f, 1f)
            val reach = haloReach(lvl) * 1.3f * dens
            val c = rgbMix(c1, c2, 0.5f + 0.5f * sin(twoPi * u + t * 0.15f))
            val a = ((0.10f + 0.30f * lvl) * 0.36f * f).coerceIn(0f, 1f)
            for (r in 0 until rr) {
                val d = if (HALO_POS[r] < 0f) HALO_POS[r] * inner else HALO_POS[r] * reach
                val k = (rr * i + r) * 2
                verts[k] = px[i] + nx[i] * d; verts[k + 1] = py[i] + ny[i] * d
                cols[rr * i + r] = withAlpha(c, a * HALO_ALPHA[r])
            }
        }
        translate(0f, yShift()) {
            drawContext.canvas.nativeCanvas.drawVertices(android.graphics.Canvas.VertexMode.TRIANGLES, verts.size, verts, 0, null, 0, cols, 0, idx, 0, idx.size, paint)
            if (WISPS_ON) glow.wisps.frame(this, f, glow, px, py, nx, ny, own, cx, cy, dens)
            if (STRANDS_ON) glow.strands.frame(this, f, glow, px, py, nx, ny, own, cx, cy, dens)
        }
    }
}

/** The cover decoded to about 16 px (Coil caches it): drawn scaled up it reads as frosted glass in the album colours. */
@Composable
fun rememberTinyArt(url: String?): ImageBitmap? {
    val context = LocalContext.current
    return produceState<ImageBitmap?>(null, url) {
        if (url == null) { value = null; return@produceState }
        val r = runCatching { context.imageLoader.execute(ImageRequest.Builder(context).data(url).size(16).allowHardware(false).build()).drawable }.getOrNull()
        (r as? BitmapDrawable)?.bitmap?.let { value = it.asImageBitmap() }
    }.value
}

private val lumaCache = java.util.WeakHashMap<ImageBitmap, Float>()

/** Mean luma 0..1 of the (16 px) cover, computed once per bitmap; 0 without art. */
private fun artLuma(art: ImageBitmap?): Float {
    if (art == null) return 0f
    return lumaCache.getOrPut(art) {
        val px = IntArray(art.width * art.height)
        art.readPixels(px)
        var sum = 0f
        for (c in px) sum += 0.299f * ((c shr 16) and 255) + 0.587f * ((c shr 8) and 255) + 0.114f * (c and 255)
        if (px.isEmpty()) 0f else sum / (px.size * 255f)
    }
}

/**
 * A frosted-glass card background, drawn behind the content: the tiny cover stretched with bilinear filtering, a dark tint,
 * two slow palette glows that swell with the eased bass and beat, a faint top highlight and a hairline with one
 * brighter arc turning around it. Own layer, no offscreen pass; nothing is animated unless [MusicGlow.time] runs.
 */
fun Modifier.musicGlass(glow: MusicGlow, art: ImageBitmap?, radius: Dp = 14.dp, rest: () -> Float = { 0f }): Modifier = this
    .clip(RoundedCornerShape(radius))
    .drawWithCache {
        val sat = androidx.compose.ui.graphics.ColorMatrix()
        val r = radius.toPx()
        val hair = 1.dp.toPx()
        val g1 = softBrush(glow.art1.value)
        val g2 = softBrush(glow.art2.value)
        val arc = lerp(glow.art1.value, Color.White, 0.3f)
        val rims = glassRims(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r)), lerp(Color.White, glow.art1.value, 0.6f), glow.live.value, 1.25f)
        val extra = 0.3f * ((artLuma(art) - 0.5f) / 0.5f).coerceIn(0f, 1f) // bright art: darker scrim, for the text
        val dst = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1))
        onDrawBehind {
            val live = glow.live.value
            if (live <= 0.001f) return@onDrawBehind
            val l = glow.levels()
            val t = glow.time.value
            val deg = glow.angle()
            val z = rest() // paused: the cover and tints go dimmer and greyer
            art?.let {
                val cf = if (z > 0.001f) androidx.compose.ui.graphics.ColorFilter.colorMatrix(sat.apply { setToSaturation(1f - 0.7f * z) }) else null
                drawImage(it, dstSize = dst, alpha = 0.35f * live * (1f - 0.5f * z), filterQuality = FilterQuality.Low, colorFilter = cf)
            }
            drawRect(Color.Black.copy(alpha = (0.3f + extra) * live))
            drawRect(glow.art1.value.copy(alpha = 0.07f * live * (1f - 0.5f * z))) // a little more tint than the bar around it
            val k = max(size.width, size.height) * (0.55f + 0.12f * l.bass) / 1000f
            val a = (0.1f + 0.08f * (0.5f * l.bass + 0.5f * l.beat)) * live * (1f - 0.5f * z)
            for ((i, b) in listOf(g1, g2).withIndex()) {
                translate(size.width * (0.5f + 0.3f * sin(t * 0.21f + i * 2.4f)), size.height * (0.5f + 0.25f * cos(t * 0.17f + i * 2.4f))) {
                    scale(k, k, Offset.Zero) { drawDitheredCircle(b, 1000f, Offset.Zero, alpha = a) }
                }
            }
            rims()
            val ins = hair / 2
            drawRoundRect(
                spinBrush(center, arc, deg, base = 0.08f * live, peak = 0.35f * live), Offset(ins, ins), Size(size.width - hair, size.height - hair),
                CornerRadius(r - ins), style = Stroke(hair),
            )
        }
    }
