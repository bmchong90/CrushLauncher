package com.crushlauncher.media.viz

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import android.os.SystemClock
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
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.crushlauncher.media.GlassBackdrop
import androidx.compose.ui.geometry.Size as GSize
import kotlin.math.min
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Dimension
import coil.size.Size
import com.crushlauncher.data.Prefs
import com.crushlauncher.media.AudioLevels
import com.crushlauncher.media.ScreenColors
import com.crushlauncher.media.vividColors
import com.crushlauncher.media.Visualizer
import com.crushlauncher.media.rememberClock
import com.crushlauncher.media.rememberEased
import com.crushlauncher.media.softBrush
import com.crushlauncher.ui.theme.CrushColors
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
internal object MagazineCaption {
    val info = MutableStateFlow<IssueInfo?>(null)
    /** How many issues are in the playlist (the channel shows "Next issue" only when there is more than one). */
    val issues = MutableStateFlow(1)
    /** Bumped by the channel's "Next issue" button; the playing magazine moves on to the next issue's cover. */
    val skip = MutableStateFlow(0)
}
internal const val ASPECT =2 * 1100f / 1600f // two pages side by side
private val Paper = Color(0xFF14110F)

/** "Dim wallpaper" in the channel settings: how far every wallpaper fades into the page background (stored value to overlay alpha). Applied by the channel's stage, not here; the key keeps its old name so saved choices survive. */
internal const val K_DIM = "music.magazine.dim"
internal val DIM_CHOICES = listOf("Off" to "off", "Low" to "low", "Medium" to "medium", "High" to "high")
internal fun dimAlpha(pref: String?) = when (pref) { "off" -> 0f; "medium" -> 0.45f; "high" -> 0.65f; else -> 0.25f }
/** The sun button's label for the level [pref] names. */
/** The dim level 0 (off) to 3 (high) for the Dimmer button's dots; unset reads as Low. */
internal fun dimLevel(pref: String?): Int = DIM_CHOICES.indexOfFirst { it.second == pref }.takeIf { it >= 0 } ?: 1
private val Look = ColorFilter.colorMatrix(ColorMatrix().apply {
    setToSaturation(0.75f)
    timesAssign(ColorMatrix(floatArrayOf(.88f, 0f, 0f, 0f, 0f, 0f, .88f, 0f, 0f, 0f, 0f, 0f, .88f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))
})

/**
 * Facing pages of a magazine issue, slowly panned, turning now and then. Pages come from the built-in list of issues
 * (the archive's own scans, fetched lazily and cached on disk by Coil, never stored anywhere
 * else). Until the first page is there, and whenever anything fails, it is the aurora instead.
 */
@Composable
fun MagazineViz(levels: () -> AudioLevels, palette: List<Color>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val issues = DEFAULT_ISSUES
    // A random issue each start, unless this picks up from the magazine that just went away.
    var at by remember {
        mutableIntStateOf(issues.indexOf(MagResume.issue.takeIf { MagResume.fresh() }).takeIf { it >= 0 } ?: if (issues.size > 1) kotlin.random.Random.nextInt(issues.size) else 0)
    }
    val issue = issues[at]
    LaunchedEffect(at) { MagazineCaption.info.value = null } // the last issue's (or wallpaper's) caption goes until this one loads
    LaunchedEffect(Unit) {
        MagazineCaption.issues.value = issues.size
        var seen = MagazineCaption.skip.value
        MagazineCaption.skip.collect { if (it != seen) { seen = it; at = (at + 1) % issues.size } }
    }
    var retry by remember { mutableIntStateOf(0) }
    var fails by remember { mutableIntStateOf(0) }
    val fetched by produceState<Pair<List<String>, IssueInfo?>?>(null, issue, retry) {
        value = null
        value = withContext(Dispatchers.IO) {
            runCatching {
                val html = httpGet(issue, BROWSER_UA)
                // Some issues show no page image on their landing page; page 1 has it, the landing page has the page count.
                val pages = pageUrls(html).ifEmpty { pageUrls(html + httpGet(issue.trimEnd('/') + "/page-1/", BROWSER_UA)) }
                pages to issueInfo(html, issue)
            }.getOrDefault(emptyList<String>() to null)
        }
    }
    val list = fetched?.first.orEmpty()
    val loaded = fetched
    LaunchedEffect(loaded) {
        if (loaded == null) return@LaunchedEffect
        MagazineCaption.info.value = loaded.second.takeIf { loaded.first.isNotEmpty() }
        if (loaded.first.isNotEmpty()) { fails = 0; return@LaunchedEffect }
        delay(retryDelayMs(++fails)) // offline: back off; an issue that won't load is skipped, a lone one is tried again
        if (issues.size > 1) at = (at + 1) % issues.size else retry++
    }
    val spreadList = remember(list) { spreads(list.size) }
    val bitmaps = remember(list) { mutableStateMapOf<Int, ImageBitmap>() }
    val tiny = remember(list) { mutableStateMapOf<Int, Tiny>() }
    var ready by remember(list) { mutableStateOf(false) }
    var shown by remember(list) { mutableIntStateOf(0) }
    var turnTo by remember(list) { mutableIntStateOf(-1) }
    val turn = remember(list) { Animatable(0f) }
    val height = remember { context.resources.displayMetrics.heightPixels.coerceAtMost(1080) }

    LaunchedEffect(list) {
        if (list.isEmpty()) return@LaunchedEffect
        suspend fun ensure(s: Int) = spreadList[s].all { p ->
            bitmaps[p] != null || withContext(Dispatchers.IO) {
                // Software bitmaps (no hardware): the tiny copy for the top bar's blur is cut from them.
                val r = context.imageLoader.execute(ImageRequest.Builder(context).data(list[p]).size(Size(Dimension.Undefined, Dimension(height))).allowHardware(false).build())
                ((r.drawable as? BitmapDrawable)?.bitmap)?.also { b ->
                    tiny[p] = Tiny(Bitmap.createScaledBitmap(b, (b.width / 24).coerceAtLeast(1), (b.height / 24).coerceAtLeast(1), true).asImageBitmap(), b.width / b.height.toFloat())
                }?.asImageBitmap()
            }?.also { bitmaps[p] = it } != null
        }
        // Picking up from the magazine that just went away: its spread, else the cover.
        val from = if (MagResume.fresh(self = true) && MagResume.issue == issue) MagResume.spread.coerceIn(0, spreadList.lastIndex) else 0
        if (from > 0 && ensure(from)) shown = from
        else if (!ensure(0)) return@LaunchedEffect // stays on the aurora
        ready = true
        var count = spreadList.size // a spread that fails to load is the end of the issue
        if (count > 1) ensure((shown + 1) % count) // one spread ahead, never the whole issue
        while (true) {
            delay(if (shown == 0) COVER_MS else SPREAD_MS)
            var next = shown + 1
            if (next < count && !ensure(next)) count = next
            if (next >= count) {
                if (issues.size > 1) { at = (at + 1) % issues.size; return@LaunchedEffect } // on to the next issue's cover
                next = 0 // one issue: wrap to its cover
                if (count <= 1 || !ensure(0)) break
            }
            turn.snapTo(0f)
            turnTo = next
            turn.animateTo(1f, tween(TURN_MS, easing = FastOutSlowInEasing))
            shown = next
            turnTo = -1
            val ahead = (next + 1) % count
            val keep = spreadList[next] + if (next + 1 < count || issues.size == 1) spreadList[ahead] else emptyList()
            bitmaps.keys.removeAll { it !in keep }
            tiny.keys.removeAll { it !in keep }
            if (next + 1 < count || issues.size == 1) ensure(ahead)
        }
    }

    // Where it is, once it shows pages, so a magazine built alongside or right after this one (full screen) carries on from here.
    SideEffect { if (ready) { MagResume.issue = issue; MagResume.spread = shown } }
    DisposableEffect(Unit) { MagResume.alive++; onDispose { MagResume.alive--; MagResume.at = SystemClock.elapsedRealtime() } }

    // The page colours drive the bar and the bottom glow: once per shown spread, from the tiny bitmaps, off the main thread.
    val owner = remember { Any() }
    DisposableEffect(Unit) { onDispose { ScreenColors.clear(owner) } }
    LaunchedEffect(list, ready, shown) {
        if (!ready || shown !in spreadList.indices) return@LaunchedEffect
        val bmps = spreadList[shown].mapNotNull { tiny[it]?.bmp?.asAndroidBitmap() }
        if (bmps.isEmpty()) return@LaunchedEffect
        val out = withContext(Dispatchers.Default) {
            vividColors(bmps.flatMap { b -> IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }.asList() }.toIntArray())
        }
        ScreenColors.publish(owner, out)
    }

    // Plain paper while the first spread loads, then the spread fades in; the aurora only stands in when it fails or is late.
    var late by remember(issue) { mutableStateOf(false) }
    LaunchedEffect(issue) { delay(AURORA_AFTER_MS); late = true }
    val reveal = animateFloatAsState(if (ready) 1f else 0f, tween(600), label = "magazine")
    val aurora = !ready && (late || (loaded != null && list.isEmpty())) || (ready && reveal.value < 1f && late)
    Box(modifier.background(Paper)) {
        if (aurora) Visualizer(Modifier.fillMaxSize(), levels, palette)
        if (ready || reveal.value > 0f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = reveal.value }) {
            Spreads(spreadList, bitmaps, tiny, shown, turnTo, turn, levels, Modifier.fillMaxSize())
        }
    }
}

private const val AURORA_AFTER_MS = 4_000L

/**
 * The issue and spread a magazine is showing (kept up to date while it shows pages). A new one picks up there while another is
 * still composed or one went away less than [RESUME_MS] ago: opening or closing full screen builds the new one before or after
 * the old one is gone.
 */
private object MagResume {
    var issue: String? = null
    var spread = 0
    var alive = 0
    var at = 0L // when the last one went away
    /** [self]: the asking magazine is composed already, so it doesn't count as another. */
    fun fresh(self: Boolean = false) = alive > (if (self) 1 else 0) || SystemClock.elapsedRealtime() - at < RESUME_MS
}

@Composable
private fun Spreads(
    all: List<List<Int>>, bitmaps: Map<Int, ImageBitmap>, tiny: Map<Int, Tiny>, shown: Int, turnTo: Int, turn: Animatable<Float, *>,
    levels: () -> AudioLevels, modifier: Modifier,
) {
    val time = rememberClock()
    val eased = rememberEased(levels, time)
    // While the next issue loads, the fading-out view is recomposed with its empty spread list: show bare paper, never index it.
    if (shown !in all.indices) { Box(modifier.background(Paper)); return }
    val cur = sides(all[shown], shown)
    val nxt = if (turnTo in all.indices) sides(all[turnTo], turnTo) else cur
    fun bm(p: Int?) = p?.let { bitmaps[it] }
    val leak = remember { softBrush(Color(0xFFFF9A4D)) }
    val context = LocalContext.current
    val dimPref by remember { Prefs(context).string(K_DIM, "low") }.collectAsState("low")
    val dim = dimAlpha(dimPref)

    // Each spread drifts one way for its whole time (down, right, up, left in turn). The clock time its drift began is noted in draw.
    val began = remember(shown) { floatArrayOf(-1f) }
    val pose = remember { FloatArray(3) }
    val bpose = remember { FloatArray(3) }
    val box = remember { arrayOfNulls<LayoutCoordinates>(1) }
    // The top bar blurs a copy of this: the same sheet in tiny bitmaps, same pose, drawn into the bar's own draw pass.
    DisposableEffect(shown, turnTo, dim) {
        val sheets = HashMap<Long, ImageBitmap>(4)
        val mine: DrawScope.(Offset) -> Unit = { origin ->
            val c = box[0]
            if (c != null && c.isAttached) {
                val w = c.size.width.toFloat(); val h = c.size.height.toFloat()
                val t = time.value
                sheetPose(bpose, shown, turnTo, turn.value, if (began[0] < 0f) 0f else (t - began[0]) * 1000f / SPREAD_MS, w, h, singleShift(cur.first, cur.second, w), singleShift(nxt.first, nxt.second, w))
                val sh = (w / ASPECT).roundToInt()
                val top = ((c.size.height - sh) / 2).toFloat()
                val o = c.positionInWindow() - origin
                translate(o.x, o.y) {
                    clipRect(0f, 0f, w, h) {
                        drawRect(Paper, size = GSize(w, h))
                        translate(bpose[1], bpose[2]) {
                            scale(bpose[0], bpose[0], Offset(w / 2, h / 2)) {
                                val late = turnTo >= 0 && turn.value >= 0.5f // the swinging left page has crossed the spine
                                val l = if (turnTo >= 0) nxt.first else cur.first
                                val r = if (late) nxt.second else cur.second
                                val lt = l?.let { tiny[it] }; val rt = r?.let { tiny[it] }
                                val key = (l ?: -1) * 100_000L + (r ?: -1)
                                // Cached only once every page it needs is there (a missing one may still be loading).
                                val sheet = sheets[key] ?: tinySheet(lt, rt).also { if ((l == null || lt != null) && (r == null || rt != null)) { if (sheets.size > 3) sheets.clear(); sheets[key] = it } }
                                drawSheet(sheet, top, w, sh.toFloat())
                            }
                        }
                        if (dim > 0f) drawRect(CrushColors.Background, size = GSize(w, h), alpha = dim)
                    }
                }
            }
        }
        GlassBackdrop.draw = mine
        onDispose { if (GlassBackdrop.draw === mine) GlassBackdrop.draw = null }
    }
    Box(modifier.clipToBounds().background(Paper).onGloballyPositioned { box[0] = it }) {
        // One drift and scale for the whole sheet. During a turn it glides from the old spread's end to the new spread's start. Layer transform only.
        Box(Modifier.fillMaxSize().graphicsLayer {
            val t = time.value
            if (began[0] < 0f) began[0] = t
            sheetPose(pose, shown, turnTo, turn.value, (t - began[0]) * 1000f / SPREAD_MS, size.width, size.height, singleShift(cur.first, cur.second, size.width), singleShift(nxt.first, nxt.second, size.width))
            scaleX = pose[0]; scaleY = pose[0]
            translationX = pose[1]; translationY = pose[2]
        }.layout { m, c ->
            val w = c.maxWidth
            val h = (w / ASPECT).roundToInt()
            val p = m.measure(Constraints.fixed(w, h))
            layout(c.maxWidth, c.maxHeight) { p.place(0, (c.maxHeight - h) / 2) }
        }) {
            // Read right to left: the spine is on the right of the cover, the earlier page of a spread is on the right.
            Box(Modifier.fillMaxHeight().fillMaxWidth(0.5f).align(Alignment.CenterStart)) { Page(bm(if (turnTo >= 0) nxt.first else cur.first), Alignment.CenterEnd) }
            Box(Modifier.fillMaxHeight().fillMaxWidth(0.5f).align(Alignment.CenterEnd)) { Page(bm(cur.second), Alignment.CenterStart) }
            // The turning page: its front (the old left page) swings over the spine to the right; past the half way its back (the new right page) takes over.
            Box(Modifier.fillMaxHeight().fillMaxWidth(0.5f).align(Alignment.CenterStart).graphicsLayer {
                alpha = if (turnTo >= 0) 1f else 0f
                transformOrigin = TransformOrigin(1f, 0.5f)
                rotationY = 180f * turn.value
                cameraDistance = 14f * density
            }) {
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (turn.value < 0.5f) 1f else 0f }) { Page(bm(cur.first), Alignment.CenterEnd) }
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (turn.value < 0.5f) 0f else 1f; scaleX = -1f }.background(Paper)) { Page(bm(nxt.second), Alignment.CenterStart) }
                Box(Modifier.fillMaxSize().drawBehind { // shadow: darkest as the page stands edge on, strongest by the spine
                    val a = sin(PI.toFloat() * turn.value) * 0.5f
                    drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.3f to Color.Black.copy(alpha = a * 0.25f), 1f to Color.Black.copy(alpha = a)))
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

/** A page cut to about 1/24 (software bitmap) for the bar's blur, with the full page's aspect ratio. */
internal class Tiny(val bmp: ImageBitmap, val aspect: Float)

/**
 * Both tiny pages on one small sheet (spine-aligned, paper behind), so the bar's bilinear blur runs across the fold instead of
 * stopping in a hard line at it. Built only when the pair of pages changes.
 */
private fun tinySheet(left: Tiny?, right: Tiny?): ImageBitmap {
    val th = maxOf(left?.bmp?.height ?: 0, right?.bmp?.height ?: 0).coerceAtLeast(8)
    val tw = (th * ASPECT).roundToInt()
    val b = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
    val cv = android.graphics.Canvas(b)
    cv.drawColor(Paper.toArgb())
    val p = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    fun put(t: Tiny, end: Boolean) {
        val dw = min(tw / 2f, th * t.aspect); val dh = dw / t.aspect
        val x = if (end) tw / 2f - dw else tw / 2f
        val y = (th - dh) / 2f
        cv.drawBitmap(t.bmp.asAndroidBitmap(), null, android.graphics.RectF(x, y, x + dw, y + dh), p)
    }
    left?.let { put(it, true) }
    right?.let { put(it, false) }
    return b.asImageBitmap()
}

/** The sheet stretched over the full spread; twice, offset by a few px, so bilinear texels blend into a smooth blur. */
private fun DrawScope.drawSheet(sheet: ImageBitmap, top: Float, w: Float, h: Float) {
    for (k in 0..1) {
        val d = if (k == 0) -3f else 3f
        drawImage(sheet, dstOffset = IntOffset(d.roundToInt(), (top + d).roundToInt()), dstSize = IntSize(w.roundToInt(), h.roundToInt()),
            alpha = if (k == 0) 1f else 0.5f, colorFilter = Look, filterQuality = FilterQuality.Low)
    }
}

@Composable
private fun Page(bitmap: ImageBitmap?, align: Alignment) {
    if (bitmap != null) Image(bitmap, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, alignment = align, colorFilter = Look)
}
