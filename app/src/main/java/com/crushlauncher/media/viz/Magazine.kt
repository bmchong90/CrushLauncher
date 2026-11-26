package com.crushlauncher.media.viz

import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Dimension
import coil.size.Size
import com.crushlauncher.data.Prefs
import com.crushlauncher.media.AudioLevels
import com.crushlauncher.media.Visualizer
import com.crushlauncher.media.rememberClock
import com.crushlauncher.media.rememberEased
import com.crushlauncher.media.softBrush
import com.crushlauncher.ui.theme.drawDitheredCircle
import com.crushlauncher.ui.widgets.BROWSER_UA
import kotlinx.coroutines.flow.MutableStateFlow
import com.crushlauncher.ui.widgets.httpGet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

private const val TURN_MS = 900

/** Name and edition of the issue on screen, for the channel's caption; null until an issue has loaded. */
internal object MagazineCaption { val info = MutableStateFlow<IssueInfo?>(null) }
private const val ASPECT = 2 * 1100f / 1600f // two pages side by side
private val Paper = Color(0xFF14110F)
private val Look = ColorFilter.colorMatrix(ColorMatrix().apply {
    setToSaturation(0.75f)
    timesAssign(ColorMatrix(floatArrayOf(.88f, 0f, 0f, 0f, 0f, 0f, .88f, 0f, 0f, 0f, 0f, 0f, .88f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))
})

/** Left and right page of a spread (the cover sits on the right, as in a real magazine); null where there is none. */
private fun sides(spread: List<Int>, index: Int) = if (index == 0) null to spread.firstOrNull() else spread.getOrNull(0) to spread.getOrNull(1)

/**
 * Facing pages of a magazine issue, slowly panned, turning now and then. Pages come from the issue set in
 * "music.magazine.issue" (the archive's own scans, fetched lazily and cached on disk by Coil, never stored anywhere
 * else). Until the first page is there, and whenever anything fails, it is the aurora instead.
 */
@Composable
fun MagazineViz(levels: () -> AudioLevels, palette: List<Color>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val issue by remember { Prefs(context).string("music.magazine.issue", DEFAULT_ISSUE) }.collectAsState(DEFAULT_ISSUE)
    val fetched by produceState<Pair<List<String>, IssueInfo?>?>(null, issue) {
        value = null
        value = withContext(Dispatchers.IO) {
            runCatching { val html = httpGet(issue, BROWSER_UA); pageUrls(html) to issueInfo(html, issue) }.getOrDefault(emptyList<String>() to null)
        }
    }
    val list = fetched?.first.orEmpty()
    val loaded = fetched
    LaunchedEffect(loaded) { if (loaded != null) MagazineCaption.info.value = loaded.second.takeIf { loaded.first.isNotEmpty() } }
    val spreadList = remember(list) { spreads(list.size) }
    val bitmaps = remember(list) { mutableStateMapOf<Int, ImageBitmap>() }
    var ready by remember(list) { mutableStateOf(false) }
    var shown by remember(list) { mutableIntStateOf(0) }
    var turnTo by remember(list) { mutableIntStateOf(-1) }
    val turn = remember(list) { Animatable(0f) }
    val height = remember { context.resources.displayMetrics.heightPixels.coerceAtMost(1080) }

    LaunchedEffect(list) {
        if (list.isEmpty()) return@LaunchedEffect
        suspend fun ensure(s: Int) = spreadList[s].all { p ->
            bitmaps[p] != null || withContext(Dispatchers.IO) {
                val r = context.imageLoader.execute(ImageRequest.Builder(context).data(list[p]).size(Size(Dimension.Undefined, Dimension(height))).build())
                ((r.drawable as? BitmapDrawable)?.bitmap)?.asImageBitmap()
            }?.also { bitmaps[p] = it } != null
        }
        if (!ensure(0)) return@LaunchedEffect // stays on the aurora
        ready = true
        var count = spreadList.size // when the page numbers were guessed, a spread that fails to load is the end of the issue
        if (count > 1) ensure(1) // one spread ahead, never the whole issue
        while (count > 1) {
            delay(SPREAD_MS)
            var next = (shown + 1) % count
            if (!ensure(next)) { count = next; next = 0; if (!ensure(0)) break } // past the end: wrap to the cover
            if (next == shown) break
            turn.snapTo(0f)
            turnTo = next
            turn.animateTo(1f, tween(TURN_MS, easing = FastOutSlowInEasing))
            shown = next
            turnTo = -1
            val keep = spreadList[next] + spreadList[(next + 1) % count]
            bitmaps.keys.removeAll { it !in keep }
            ensure((next + 1) % count)
        }
    }

    Crossfade(ready, modifier, animationSpec = tween(1200), label = "magazine") { on ->
        if (!on) Visualizer(Modifier.fillMaxSize(), levels, palette)
        else Spreads(spreadList, bitmaps, shown, turnTo, turn, levels, Modifier.fillMaxSize())
    }
}

@Composable
private fun Spreads(
    all: List<List<Int>>, bitmaps: Map<Int, ImageBitmap>, shown: Int, turnTo: Int, turn: Animatable<Float, *>,
    levels: () -> AudioLevels, modifier: Modifier,
) {
    val time = rememberClock()
    val eased = rememberEased(levels, time)
    val cur = sides(all[shown], shown)
    val nxt = if (turnTo >= 0) sides(all[turnTo], turnTo) else cur
    fun bm(p: Int?) = p?.let { bitmaps[it] }
    val leak = remember { softBrush(Color(0xFFFF9A4D)) }

    // Each spread drifts one way for its whole time (down, right, up, left in turn). The clock time its drift began is noted in draw.
    val began = remember(shown) { floatArrayOf(-1f) }
    Box(modifier.clipToBounds().background(Paper)) {
        // One drift and scale for the whole sheet. During a turn it glides from the old spread's end to the new spread's start. Layer transform only.
        Box(Modifier.fillMaxSize().graphicsLayer {
            val t = time.value
            if (began[0] < 0f) began[0] = t
            val s = SHEET_SCALE * (1f + 0.004f * eased().bass)
            scaleX = s; scaleY = s
            val travelX = size.width * (SHEET_SCALE - 1f) * 0.9f
            val travelY = max(0f, size.width / ASPECT * SHEET_SCALE - size.height) * 0.9f
            val p = (t - began[0]) * 1000f / SPREAD_MS
            val b = if (turnTo >= 0) turn.value * turn.value * (3f - 2f * turn.value) else 0f
            translationX = driftOffsetX(shown, p, travelX) * (1f - b) + (if (b > 0f) driftOffsetX(turnTo, 0f, travelX) * b else 0f)
            translationY = driftOffsetY(shown, p, travelY) * (1f - b) + (if (b > 0f) driftOffsetY(turnTo, 0f, travelY) * b else 0f)
        }.layout { m, c ->
            val w = c.maxWidth
            val h = (w / ASPECT).roundToInt()
            val p = m.measure(Constraints.fixed(w, h))
            layout(c.maxWidth, c.maxHeight) { p.place(0, (c.maxHeight - h) / 2) }
        }) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(0.5f).align(Alignment.CenterStart)) { Page(bm(cur.first), Alignment.CenterEnd) }
            Box(Modifier.fillMaxHeight().fillMaxWidth(0.5f).align(Alignment.CenterEnd)) { Page(bm(if (turnTo >= 0) nxt.second else cur.second), Alignment.CenterStart) }
            // The turning page: its front (the old right page) swings about the spine; past the half way its back (the new left page) takes over.
            Box(Modifier.fillMaxHeight().fillMaxWidth(0.5f).align(Alignment.CenterEnd).graphicsLayer {
                alpha = if (turnTo >= 0) 1f else 0f
                transformOrigin = TransformOrigin(0f, 0.5f)
                rotationY = -180f * turn.value
                cameraDistance = 14f * density
            }) {
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (turn.value < 0.5f) 1f else 0f }) { Page(bm(cur.second), Alignment.CenterStart) }
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (turn.value < 0.5f) 0f else 1f; scaleX = -1f }.background(Paper)) { Page(bm(nxt.first), Alignment.CenterEnd) }
                Box(Modifier.fillMaxSize().drawBehind { // shadow: darkest as the page stands edge on, strongest by the spine
                    val a = sin(PI.toFloat() * turn.value) * 0.5f
                    drawRect(Brush.horizontalGradient(0f to Color.Black.copy(alpha = a), 0.7f to Color.Black.copy(alpha = a * 0.25f), 1f to Color.Transparent))
                })
            }
        }
        // An occasional faint warm light leak from the top right; the beat lifts it a little.
        Canvas(Modifier.fillMaxSize()) {
            val t = time.value
            val gate = max(0f, sin(t * 0.11f) * sin(t * 0.047f + 1f))
            val a = gate * (0.05f + 0.1f * eased().beat)
            if (a < 0.004f) return@Canvas
            translate(size.width * (0.88f + 0.06f * sin(t * 0.05f)), size.height * 0.1f) {
                scale(max(size.width, size.height) * 0.6f / 1000f, Offset.Zero) {
                    drawDitheredCircle(leak, 1000f, Offset.Zero, alpha = a, blendMode = BlendMode.Plus)
                }
            }
        }
    }
}

@Composable
private fun Page(bitmap: ImageBitmap?, align: Alignment) {
    if (bitmap != null) Image(bitmap, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, alignment = align, colorFilter = Look)
}
