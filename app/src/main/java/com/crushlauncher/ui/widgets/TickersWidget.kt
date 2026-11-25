package com.crushlauncher.ui.widgets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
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

/** The change in price terms, derived from the same base as the percent (so crypto's rolling 24h base carries over); null without a percent. */
internal fun priceDiff(q: Quote): String? =
    q.changePct?.takeIf { it > -100 }?.let { String.format(Locale.US, "%+,.2f", q.price * it / (100 + it)) }

/** "H 60,120  L 58,410"; a missing end is left out, both missing gives an empty string. */
internal fun rangeText(q: Quote): String =
    listOfNotNull(q.dayHigh?.let { "H ${formatPrice(it)}" }, q.dayLow?.let { "L ${formatPrice(it)}" }).joinToString("  ")

@Composable
fun TickersWidget() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    // null until the stored list is read: starting with the defaults would fetch the wrong symbols, then get cancelled.
    val raw = prefs.string("tickers.symbols", "").collectAsState(null).value
    val tickers = remember(raw) { raw?.let(::parseTickers).orEmpty() }
    refreshWhileStarted(tickers, 10_000L) { if (tickers.isNotEmpty()) LiveData.refreshQuotes(tickers.map { it.symbol }) }
    val quotes = LiveData.quotes.collectAsState().value
    val loaded = tickers.mapNotNull { t -> quotes[t.symbol]?.let { t to it.quote } }
    if (loaded.isEmpty()) return
    val strip = LocalStrip.current
    // One stop for the whole group: OK opens its settings. Shows as many tickers as fit in the width left over by the widgets before it.
    StripStop("tickers", { strip.openSection("livestrip") }) { Layout(content = { loaded.forEach { (t, q) -> TickerItem(t.label, q) } }) { items, c ->
        val placeables = items.map { it.measure(Constraints()) }
        val gapPx = 24.dp.roundToPx()
        var x = 0
        val placed = ArrayList<Pair<Placeable, Int>>()
        for (p in placeables) {
            val start = if (placed.isEmpty()) 0 else x + gapPx
            if (start + p.width > c.maxWidth) break
            placed += p to start
            x = start + p.width
        }
        layout(x, placeables.maxOf { it.height }) {
            placed.forEach { (p, px) -> p.placeRelative(px, 0) }
        }
    } }
}

/** Decorative 24h line; the path is rebuilt only when the data or size changes. */
@Composable
private fun Sparkline(line: List<Float>, color: Color, modifier: Modifier) {
    val fractions = remember(line) { sparkFractions(line) }
    val draw = remember(fractions, color) {
        Modifier.drawWithCache {
            val stroke = 1.25.dp.toPx()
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
            val brush = Brush.verticalGradient(listOf(color.copy(alpha = 0.18f), Color.Transparent))
            onDrawBehind {
                drawPath(fill, brush)
                drawPath(path, color.copy(alpha = 0.85f), style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
    Spacer(modifier.then(draw))
}

/**
 * Line 1: label and 24h line, line 2: price and percent. Under them, revealed when the bar is expanded: the change in
 * price (coloured like the percent) and the day's range. The width counts all four lines, so it is the same in both states.
 */
@Composable
private fun TickerItem(label: String, q: Quote) {
    val color = when {
        q.changePct == null -> CrushColors.TextDim
        q.changePct >= 0 -> CrushColors.Up
        else -> CrushColors.Down
    }
    val strip = LocalStrip.current
    Column(Modifier.widthIn(min = 96.dp).width(IntrinsicSize.Max)) { // max intrinsic width keeps the label row from widening the item beyond the widest line
        Row {
            Text(label, Modifier.onLine(StripGrid.Line1), fontSize = CrushType.Caption, color = CrushColors.TextDim, maxLines = 1, softWrap = false)
            if (q.line.size >= 2) Sparkline(q.line, color, Modifier.weight(1f).padding(start = 6.dp, top = 7.dp).widthIn(min = 28.dp).height(12.dp)) // its bottom sits on the label's baseline
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(formatPrice(q.price), Modifier.onLine(StripGrid.Line2), style = CrushType.Tabular, fontSize = CrushType.Label, maxLines = 1, softWrap = false)
            Text(q.changePct?.let(::formatPct) ?: "", Modifier.onLine(StripGrid.Line2), style = CrushType.Tabular, fontSize = CrushType.Caption, maxLines = 1, softWrap = false, color = color)
        }
        Column(Modifier.stripExtra(strip)) {
            Text(priceDiff(q) ?: "", Modifier.onLine(StripGrid.Line3), style = CrushType.Tabular, fontSize = CrushType.Label, maxLines = 1, softWrap = false, color = color)
            Text(rangeText(q), Modifier.onLine(StripGrid.Line4), style = CrushType.Tabular, fontSize = CrushType.Caption, color = CrushColors.TextDim.copy(alpha = 0.7f), maxLines = 1, softWrap = false)
        }
    }
}
