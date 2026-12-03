package com.crushlauncher.ui.widgets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.crushlauncher.ui.theme.CrushMotion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.crushlauncher.media.LocalAnimate
import kotlinx.coroutines.delay
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.util.lerp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushType
import androidx.tv.material3.Text
import com.crushlauncher.data.Prefs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs

@Serializable
data class Ticker(val symbol: String, val label: String)

/**
 * [changePct] is null when the previous close is unknown; [line] is the last ~24h of closes, empty when unusable;
 * [dayLow]/[dayHigh] are the day's range when the quote has it.
 */
data class Quote(
    val price: Double,
    val changePct: Double?,
    val line: List<Float> = emptyList(),
    val dayLow: Double? = null,
    val dayHigh: Double? = null,
)

internal val DEFAULT_TICKERS = listOf(
    Ticker("BTC-USD", "BTC"),
    Ticker("SOL-USD", "SOL"),
    Ticker("^GSPC", "S&P 500"),
    Ticker("^IXIC", "Nasdaq"),
)

/** Blank or unreadable stored value means defaults; an explicit empty list "[]" means none. */
internal fun parseTickers(raw: String): List<Ticker> =
    if (raw.isBlank()) DEFAULT_TICKERS
    else runCatching { Json.decodeFromString<List<Ticker>>(raw) }.getOrDefault(DEFAULT_TICKERS)

internal fun encodeSymbol(symbol: String): String = URLEncoder.encode(symbol, "UTF-8")

// shortcut: unofficial Yahoo endpoint, can break or rate-limit; swap for a keyed quotes API if it does
internal fun quoteUrl(symbol: String) =
    "https://query1.finance.yahoo.com/v8/finance/chart/${encodeSymbol(symbol)}?interval=15m&range=2d"

/** Closes of the last 24h (at least 26 points, one trading day); empty when the series is unusable. */
private fun closeWindow(result: JsonObject): List<Double> = runCatching {
    val ts = result["timestamp"]!!.jsonArray
    val close = result["indicators"]!!.jsonObject["quote"]!!.jsonArray[0].jsonObject["close"]!!.jsonArray
    if (ts.size != close.size) return@runCatching emptyList()
    val points = ts.indices.mapNotNull { i ->
        val t = ts[i].jsonPrimitive.longOrNull
        val c = close[i].jsonPrimitive.doubleOrNull // JSON null reads as null
        if (t == null || c == null || !c.isFinite()) null else t to c
    }
    val recent = points.count { it.first >= points.last().first - 86_400 }
    points.takeLast(maxOf(26, recent)).map { it.second }.takeIf { it.size >= 2 }.orEmpty()
}.getOrDefault(emptyList())

internal fun parseQuote(json: String): Quote? = runCatching {
    val result = Json.parseToJsonElement(json).jsonObject["chart"]!!.jsonObject["result"]!!.jsonArray[0].jsonObject
    val meta = result["meta"]!!.jsonObject
    fun num(k: String) = meta[k]?.jsonPrimitive?.doubleOrNull
    val price = num("regularMarketPrice")!!
    val window = closeWindow(result)
    // 2d range: chartPreviousClose is the close before the window, so only previousClose is the day's base.
    // Crypto's Yahoo day starts at 00:00 UTC, so it gets a rolling 24h change to agree with the line.
    val crypto = meta["instrumentType"]?.jsonPrimitive?.contentOrNull == "CRYPTOCURRENCY"
    val first = window.firstOrNull()
    val base = if (crypto && first != null && first != 0.0) first else num("previousClose")
    Quote(price, base?.takeIf { it != 0.0 }?.let { (price - it) / it * 100 }, window.map { it.toFloat() }, num("regularMarketDayLow"), num("regularMarketDayHigh"))
}.getOrNull()

/** Values scaled to 0..1 (1 = highest); a flat series sits in the middle. */
internal fun sparkFractions(line: List<Float>): List<Float> {
    val lo = line.min()
    val range = line.max() - lo
    return line.map { if (range == 0f) 0.5f else (it - lo) / range }
}

internal fun formatPrice(p: Double): String =
    if (abs(p) >= 1000) String.format(Locale.US, "%,.0f", p) else String.format(Locale.US, "%.2f", p)

internal fun formatPct(p: Double): String = String.format(Locale.US, "%+.2f%%", p)

/** "H 60,120  L 58,410"; a missing end is left out, both missing gives an empty string. */
internal fun rangeText(q: Quote): String =
    listOfNotNull(q.dayHigh?.let { "H ${formatPrice(it)}" }, q.dayLow?.let { "L ${formatPrice(it)}" }).joinToString("  ")

internal const val MAX_TICKERS = 4

/** How many of the cards (in the user's order, at most [MAX_TICKERS]) fit in [available] with [gap] between them; stops at the first that does not fit. */
internal fun tickersThatFit(widths: List<Int>, gap: Int, available: Int): Int {
    var used = 0
    var n = 0
    for (w in widths.take(MAX_TICKERS)) {
        val next = used + (if (n == 0) 0 else gap) + w
        if (next > available) break
        used = next
        n++
    }
    return n
}

@Composable
fun TickersWidget() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    // null until the stored list is read: starting with the defaults would fetch the wrong symbols, then get cancelled.
    val raw = remember { prefs.string("tickers.symbols", "") }.collectAsState(null).value
    val tickers = remember(raw) { raw?.let(::parseTickers).orEmpty() }
    refreshWhileStarted(tickers, 10_000L) { if (tickers.isNotEmpty()) LiveData.refreshQuotes(tickers.map { it.symbol }) }
    val quotes = LiveData.quotes.collectAsState().value
    // Quotes older than 15 min (offline for a while) count as not loaded rather than showing stale prices in live colours.
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(60_000L); value = System.currentTimeMillis() } } // re-checks age even when no fetch succeeds
    val fresh = now - 15 * 60_000L
    val loaded = tickers.mapNotNull { t -> quotes[t.symbol]?.takeIf { it.fetchedAt >= fresh }?.let { t to it.quote } }
    if (loaded.isEmpty()) return
    val strip = LocalStrip.current
    // One stop for the whole group: OK opens its settings. Shows as many tickers as fit in the width left over by the widgets before it.
    val stack = remember { prefs.string("tickers.view", "ticker") }.collectAsState("ticker").value == "stack" || LocalForceStack.current
    val fade = if (LocalAnimate.current) com.crushlauncher.ui.theme.CrushMotion.fade<Float>(200) else androidx.compose.animation.core.snap()
    StripStop("tickers", { strip.openSection("tickers") }) { Crossfade(stack, animationSpec = fade, label = "tickers-view") { if (it) StackRows(loaded) else TickerRow(loaded) } }
}

private val ScrollSpeed = 24.dp // per second: slow enough to read, calm enough to ignore

/**
 * The cards side by side. When they do not all fit, they become a slow endless scroll: a second copy follows the first, and the
 * shared offset is read only in the layer block, so a frame redraws and never recomposes or re-measures.
 */
@Composable
private fun TickerRow(loaded: List<Pair<Ticker, Quote>>) {
    val travelled = remember { mutableFloatStateOf(0f) }
    val loop = remember { IntArray(1) } // px per cycle; 0 while everything fits (set in measure, read in draw)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val animate = LocalAnimate.current
    val speed = with(LocalDensity.current) { ScrollSpeed.toPx() }
    LaunchedEffect(animate, lifecycle) {
        if (!animate) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var last = 0L
            while (true) {
                if (loop[0] == 0) { last = 0L; delay(1000); continue }
                withFrameNanos { t ->
                    if (last != 0L) travelled.floatValue = (travelled.floatValue + (t - last) * 1e-9f * speed) % loop[0]
                    last = t
                }
            }
        }
    }
    val fadeEdges = Modifier.drawWithContent {
        if (loop[0] == 0) return@drawWithContent drawContent()
        val fade = minOf(18.dp.toPx(), size.width / 2) / size.width
        drawIntoCanvas { it.saveLayer(Rect(0f, 0f, size.width, size.height), Paint()) }
        drawContent()
        drawRect(Brush.horizontalGradient(0f to Color.Transparent, fade to Color.Black, 1 - fade to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
        drawIntoCanvas { it.restore() }
    }
    SubcomposeLayout(fadeEdges) { c ->
        val gap = 28.dp.roundToPx()
        val cards = @Composable { loaded.forEach { (t, q) -> TickerItem(t.label, q) } }
        val a = subcompose("a", cards).map { it.measure(Constraints()) }
        val h = a.maxOf { it.height }
        var x = 0
        val xs = a.map { p -> x.also { x += p.width + gap } }
        val total = x - gap
        if (tickersThatFit(a.map { it.width }, gap, c.maxWidth) == a.size) {
            loop[0] = 0
            layout(total, h) { a.forEachIndexed { i, p -> p.placeRelative(xs[i], 0) } }
        } else {
            loop[0] = total + gap
            val b = subcompose("b", cards).map { it.measure(Constraints()) }
            layout(c.maxWidth, h) {
                listOf(a to 0, b to loop[0]).forEach { (ps, dx) ->
                    ps.forEachIndexed { i, p -> p.placeRelativeWithLayer(xs[i] + dx, 0) { translationX = -travelled.floatValue } }
                }
            }
        }
    }
}

private val StackLines = listOf(StripGrid.Line1, StripGrid.Line2, StripGrid.Line3, StripGrid.Line4)

/**
 * The compact view: one row per stock on the strip's line slots (symbol, price, change, 24h line in fixed columns, so it has a
 * fixed width). Compact shows the two slots of the compact bar, expanded all four; more stocks than slots take turns every 5 s.
 * Rows 3-4 fade in with the bar's extra lines. The timer is the only motion: nothing runs per frame.
 */
@Composable
private fun StackRows(loaded: List<Pair<Ticker, Quote>>) {
    val strip = LocalStrip.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val perPage = if (strip.expanded) StackLines.size else 2
    var first by remember { mutableIntStateOf(0) }
    LaunchedEffect(loaded.size, perPage, lifecycle) {
        first = 0
        if (loaded.size <= perPage) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) { delay(5000); first = (first + perPage) % loaded.size }
        }
    }
    Crossfade(first, animationSpec = CrushMotion.fade(400), label = "stack-page") { start ->
        Column {
            StackLines.forEachIndexed { i, line ->
                val item = if (i < perPage && i < loaded.size) loaded[(start + i) % loaded.size] else null
                Row(
                    Modifier.height(line.height).then(if (i >= 2) Modifier.stripExtra(strip) else Modifier),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (item != null) {
                        val (t, q) = item
                        val color = when {
                            q.changePct == null -> CrushColors.TextDim
                            q.changePct >= 0 -> CrushColors.Up
                            else -> CrushColors.Down
                        }
                        Text(t.label, Modifier.width(48.dp), fontSize = 11.sp, color = CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(formatPrice(q.price), Modifier.width(48.dp), style = CrushType.Tabular, fontSize = 11.sp, color = CrushColors.Text.copy(alpha = 0.92f), maxLines = 1, softWrap = false, textAlign = TextAlign.End)
                        Text(q.changePct?.let(::formatPct) ?: "", Modifier.width(46.dp), style = CrushType.Tabular, fontSize = 11.sp, color = color.copy(alpha = 0.85f), maxLines = 1, softWrap = false, textAlign = TextAlign.End)
                        if (q.line.size >= 2) Sparkline(q.line, color, Modifier.size(36.dp, 14.dp)) else Spacer(Modifier.width(36.dp))
                    } else Spacer(Modifier.width(48.dp + 48.dp + 46.dp + 36.dp + 18.dp))
                }
            }
        }
    }
}

/** Decorative 24h line; the path is rebuilt only when the data or size changes. */
@Composable
private fun Sparkline(line: List<Float>, color: Color, modifier: Modifier) {
    val fractions = remember(line) { sparkFractions(line) }
    val draw = remember(fractions, color) {
        Modifier.drawWithCache {
            val stroke = 1.dp.toPx()
            val w = size.width - stroke
            val h = size.height - stroke
            val path = Path()
            fractions.forEachIndexed { i, f ->
                val x = stroke / 2 + w * i / (fractions.size - 1)
                val y = stroke / 2 + (1 - f) * h
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            val fill = Path().apply {
                addPath(path)
                lineTo(stroke / 2 + w, size.height)
                lineTo(stroke / 2, size.height)
                close()
            }
            val brush = Brush.verticalGradient(listOf(color.copy(alpha = 0.12f), Color.Transparent))
            onDrawBehind {
                drawPath(fill, brush)
                drawPath(path, color.copy(alpha = 0.7f), style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
    Spacer(modifier.then(draw))
}

/**
 * Line 1: label and percent. Compact, line 2 is the price (the focal point). Expanded, line 2 is the 24h line, line 3 the
 * price (the same text, scaled and moved with the bar's expand progress in a layer, so nothing is laid out per frame) and
 * line 4 the day's range. All four lines are always laid out, so the width is the same in both states.
 */
/** How much taller the sparkline is than its grid line; the price drops by this much and the range comes back up. */
private val SparkExtra = 5.dp

@Composable
private fun TickerItem(label: String, q: Quote) {
    val color = when {
        q.changePct == null -> CrushColors.TextDim
        q.changePct >= 0 -> CrushColors.Up
        else -> CrushColors.Down
    }
    val strip = LocalStrip.current
    val l3 = StripGrid.Line3
    Column(Modifier.widthIn(min = 84.dp).width(IntrinsicSize.Max)) { // max intrinsic width keeps the label row from widening the item beyond the widest line
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, Modifier.onLine(StripGrid.Line1), fontSize = 11.sp, color = CrushColors.TextDim, maxLines = 1, softWrap = false)
            Text(q.changePct?.let(::formatPct) ?: "", Modifier.onLine(StripGrid.Line1), style = CrushType.Tabular, fontSize = 11.sp, maxLines = 1, softWrap = false, color = color.copy(alpha = 0.85f))
        }
        Box(Modifier.fillMaxWidth().height(StripGrid.Line2.height + SparkExtra).stripExtra(strip)) {
            // Air above and below the line, so label, line and price don't crowd each other.
            if (q.line.size >= 2) Sparkline(q.line, color, Modifier.fillMaxSize().padding(top = 4.dp, bottom = 2.dp))
        }
        // Laid out on line 3 at its expanded size; compact it is 0.8x, on the baseline of line 2.
        Text(
            "$" + formatPrice(q.price),
            Modifier.onLine(l3).graphicsLayer {
                val g = strip.grow.value
                transformOrigin = TransformOrigin(0f, l3.baseline / l3.height)
                val s = lerp(0.8f, 1f, g)
                scaleX = s; scaleY = s
                translationY = -(1 - g) * (StripGrid.Line2.height + SparkExtra + l3.baseline - 14.dp).toPx() // line 3's baseline up to 14 dp below line 2's top
            },
            style = CrushType.Tabular, fontSize = 15.sp, fontWeight = FontWeight.Normal, color = CrushColors.Text.copy(alpha = 0.92f), maxLines = 1, softWrap = false,
        )
        // Pulled up under the price (the taller sparkline pushed it down), so price and range read as one pair.
        Text(rangeText(q), Modifier.stripExtra(strip).offset(y = -(SparkExtra - 1.dp)).onLine(StripGrid.Line4), style = CrushType.Tabular, fontSize = 11.sp, color = CrushColors.TextDim.copy(alpha = 0.55f), maxLines = 1, softWrap = false)
    }
}
