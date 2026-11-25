package com.crushlauncher.media

import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.request.ImageRequest
import com.crushlauncher.ui.theme.grain
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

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
class MusicGlow(val live: State<Float>, val time: State<Float>, val c1: State<Color>, val c2: State<Color>) {
    var levels: () -> AudioLevels = { AudioLevels.Zero }
    private var deg = 0f
    private var last = -1f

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
    val np by Music.nowPlaying.collectAsState()
    val ready by Music.ready.collectAsState()
    val colors by Music.palette.collectAsState()
    val playing = ready && np?.isPlaying == true
    val live = animateFloatAsState(if (!(ready && np != null)) 0f else if (playing) 1f else 0.4f, tween(1200), label = "glow")
    val time = rememberClock(playing)
    val levels = rememberEased(if (playing) rememberAudioLevels() else IdleLevels, time)
    val first = colors.firstOrNull() ?: Color.White
    val c1 = animateColorAsState(first, tween(1200), label = "glow-c1")
    val c2 = animateColorAsState(colors.getOrNull(1) ?: first, tween(1200), label = "glow-c2")
    return remember { MusicGlow(live, time, c1, c2) }.also { it.levels = levels }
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

/**
 * A frosted-glass card background, drawn behind the content: the tiny cover stretched with bilinear filtering, a dark tint,
 * two slow palette glows that swell with the eased bass and beat, a faint top highlight, grain and a hairline with one
 * brighter arc turning around it. Own layer, no offscreen pass; nothing is animated unless [MusicGlow.time] runs.
 */
fun Modifier.musicGlass(glow: MusicGlow, art: ImageBitmap?, radius: Dp = 16.dp): Modifier = this
    .clip(RoundedCornerShape(radius))
    .grain(0.04f)
    .drawWithCache {
        val r = radius.toPx()
        val hair = 1.dp.toPx()
        val g1 = softBrush(glow.c1.value)
        val g2 = softBrush(glow.c2.value)
        val arc = lerp(glow.c1.value, Color.White, 0.3f)
        val shine = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.07f), 1f to Color.Transparent, startY = 0f, endY = size.height * 0.45f)
        val dst = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1))
        onDrawBehind {
            val live = glow.live.value
            if (live <= 0.001f) return@onDrawBehind
            val l = glow.levels()
            val t = glow.time.value
            val deg = glow.angle()
            art?.let { drawImage(it, dstSize = dst, alpha = 0.35f * live, filterQuality = FilterQuality.Low) }
            drawRect(Color.Black.copy(alpha = 0.35f * live))
            val k = max(size.width, size.height) * (0.55f + 0.12f * l.bass) / 1000f
            val a = (0.1f + 0.08f * (0.5f * l.bass + 0.5f * l.beat)) * live
            for ((i, b) in listOf(g1, g2).withIndex()) {
                translate(size.width * (0.5f + 0.3f * sin(t * 0.21f + i * 2.4f)), size.height * (0.5f + 0.25f * cos(t * 0.17f + i * 2.4f))) {
                    scale(k, k, Offset.Zero) { drawCircle(b, 1000f, Offset.Zero, alpha = a) }
                }
            }
            drawRect(shine, alpha = live)
            val ins = hair / 2
            drawRoundRect(
                spinBrush(center, arc, deg, base = 0.08f * live, peak = 0.35f * live), Offset(ins, ins), Size(size.width - hair, size.height - hair),
                CornerRadius(r - ins), style = Stroke(hair),
            )
        }
    }
