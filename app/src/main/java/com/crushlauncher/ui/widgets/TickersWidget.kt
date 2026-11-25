package com.crushlauncher.ui.widgets

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs

@Serializable
data class Ticker(val symbol: String, val label: String)

/** [changePct] is null when the previous close is unknown. */
data class Quote(val price: Double, val changePct: Double?)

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
    "https://query1.finance.yahoo.com/v8/finance/chart/${encodeSymbol(symbol)}?interval=1d&range=1d"

internal fun parseQuote(json: String): Quote? = runCatching {
    val meta = Json.parseToJsonElement(json).jsonObject["chart"]!!.jsonObject["result"]!!
        .jsonArray[0].jsonObject["meta"]!!.jsonObject
    fun num(k: String) = meta[k]?.jsonPrimitive?.doubleOrNull
    val price = num("regularMarketPrice")!!
    val prev = num("chartPreviousClose") ?: num("previousClose")
    Quote(price, prev?.takeIf { it != 0.0 }?.let { (price - it) / it * 100 })
}.getOrNull()

internal fun formatPrice(p: Double): String =
    if (abs(p) >= 1000) String.format(Locale.US, "%,.0f", p) else String.format(Locale.US, "%.2f", p)

internal fun formatPct(p: Double): String = String.format(Locale.US, "%+.2f%%", p)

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
    // Show as many tickers as fit in the width left over by the widgets before it.
    Layout(content = { loaded.forEach { (t, q) -> TickerItem(t.label, q) } }) { items, c ->
        val placeables = items.map { it.measure(Constraints()) }
        val gapPx = 16.dp.roundToPx()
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
    }
}

/** Label above; price with its change below. */
@Composable
private fun TickerItem(label: String, q: Quote) {
    Column {
        Text(label, fontSize = CrushType.Caption, color = CrushColors.TextDim, maxLines = 1, softWrap = false)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(formatPrice(q.price), style = CrushType.Tabular, fontSize = CrushType.Label, maxLines = 1, softWrap = false)
            q.changePct?.let {
                Spacer(Modifier.width(4.dp))
                Text(
                    formatPct(it),
                    style = CrushType.Tabular,
                    fontSize = CrushType.Caption,
                    maxLines = 1,
                    softWrap = false,
                    color = if (it >= 0) CrushColors.Up else CrushColors.Down,
                )
            }
        }
    }
}
