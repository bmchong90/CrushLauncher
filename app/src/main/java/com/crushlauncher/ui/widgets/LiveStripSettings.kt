package com.crushlauncher.ui.widgets

import com.crushlauncher.ui.theme.CrushField
import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.theme.CrushButton
import com.crushlauncher.ui.theme.CrushSwitch

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.crushlauncher.apps.moveItem
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.dpadLeavesField
import com.crushlauncher.ui.settings.SizeChoice
import com.crushlauncher.ui.theme.CrushColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** City search (Open-Meteo geocoding): a field, Search, and one button per match. [extra] sits beside Search. */
@Composable
fun CityPicker(onPicked: (City) -> Unit, modifier: Modifier = Modifier, extra: @Composable () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<City>>(emptyList()) }
    var status by remember { mutableStateOf("") }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) { // the focused field grows; keep it off the button
            CrushField(query, { query = it }, "City name", Modifier.width(320.dp))
            CrushButton(onClick = {
                val q = query.trim()
                if (q.isEmpty()) return@CrushButton
                status = "Searching..."
                scope.launch {
                    val found = runCatching { withContext(Dispatchers.IO) { parseGeocoding(httpGet(geocodeUrl(q))) } }
                    results = found.getOrDefault(emptyList())
                    status = when {
                        found.isFailure -> "Search failed, check the network"
                        results.isEmpty() -> "No matches"
                        else -> ""
                    }
                }
            }) { Text("Search", fontSize = CrushType.Label) }
            extra()
        }
        if (status.isNotEmpty()) Text(status, fontSize = CrushType.Label)
        results.forEach { c ->
            CrushButton(onClick = {
                onPicked(c)
                results = emptyList(); query = ""
            }) { Text(listOfNotNull(c.name, c.region, c.country).joinToString(", "), fontSize = CrushType.Label) }
        }
    }
}

@Composable
fun LiveStripSettings() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val city = prefs.string("weather.city", "").collectAsState("").value
    val unit = prefs.string("weather.unit", defaultUnit()).collectAsState(defaultUnit()).value
    val h24 = prefs.string("clock.24h", "false").collectAsState("false").value == "true"
    val tickers = parseTickers(prefs.string("tickers.symbols", "").collectAsState("").value)

    val unitFocus = remember { FocusRequester() }
    val addFocus = remember { FocusRequester() }
    var query by remember { mutableStateOf("") }
    var searched by remember { mutableStateOf("") } // the query the results below belong to
    var hits by remember { mutableStateOf<List<SymbolHit>>(emptyList()) }
    var status by remember { mutableStateOf("") }
    fun search() {
        val q = query.trim()
        if (q.isEmpty()) return
        status = "Searching..."
        scope.launch {
            val found = runCatching { withContext(Dispatchers.IO) { parseSearch(httpGet(searchUrl(q), BROWSER_UA)) } }
            hits = found.getOrDefault(emptyList())
            searched = q
            status = when {
                found.isFailure -> "Search failed, check the network"
                hits.isEmpty() -> "No matches"
                else -> ""
            }
        }
    }

    fun set(key: String, value: String) = scope.launch { prefs.setString(key, value) }
    fun saveTickers(list: List<Ticker>) = set("tickers.symbols", Json.encodeToString(list))

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Top bar", fontSize = CrushType.Heading)
        SizeChoice("On Home", "bar.home", listOf("Expanded" to "expanded", "Compact" to "compact"), { parseBarHome(it).ordinal })
        SizeChoice("While scrolling", "bar.scroll", listOf("Dock, then hide" to "dock", "Stay docked" to "stay", "Hide" to "hide"), { parseBarScroll(it).ordinal })

        Spacer(Modifier.height(12.dp))
        Text("Weather", fontSize = CrushType.Heading)
        Text(if (city.isBlank()) "No city set (weather hidden)" else "City: $city", fontSize = CrushType.Body)
        CityPicker(onPicked = { c ->
            scope.launch {
                prefs.setString("weather.city", c.name)
                prefs.setString("weather.lat", c.lat.toString())
                prefs.setString("weather.lon", c.lon.toString())
            }
            runCatching { unitFocus.requestFocus() } // the result buttons are about to vanish; keep focus nearby
        }) {
            if (city.isNotBlank()) CrushButton(onClick = {
                set("weather.city", ""); set("weather.lat", ""); set("weather.lon", "")
                runCatching { unitFocus.requestFocus() } // this button is about to vanish
            }) { Text("Clear city", fontSize = CrushType.Label) }
        }
        CrushButton(onClick = { set("weather.unit", if (unit == "F") "C" else "F") }, modifier = Modifier.focusRequester(unitFocus)) {
            Text("Temperature unit: °$unit (press to change)", fontSize = CrushType.Label)
        }

        Spacer(Modifier.height(12.dp))
        Text("Clock", fontSize = CrushType.Heading)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CrushSwitch(checked = h24, onCheckedChange = { set("clock.24h", it.toString()) })
            Text("24-hour clock", fontSize = CrushType.Body)
        }

        Spacer(Modifier.height(12.dp))
        Text("Tickers", fontSize = CrushType.Heading)
        // Up/Down stay on screen (no-ops at the ends) and rows are keyed, so focus follows a moved ticker.
        tickers.forEach { t ->
            key(t.symbol) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${t.label} (${t.symbol})", fontSize = CrushType.Body, modifier = Modifier.width(260.dp), maxLines = 1)
                    CrushButton(onClick = { saveTickers(moveItem(tickers, t, -1)) }) { Text("Up", fontSize = CrushType.Label) }
                    CrushButton(onClick = { saveTickers(moveItem(tickers, t, 1)) }) { Text("Down", fontSize = CrushType.Label) }
                    CrushButton(onClick = {
                        saveTickers(tickers - t)
                        runCatching { addFocus.requestFocus() } // this row is about to vanish
                    }) { Text("Remove", fontSize = CrushType.Label) }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) { // the focused field grows; keep it off the button
            CrushField(query, { query = it }, "Search stocks, crypto, indices", Modifier.width(320.dp).focusRequester(addFocus), onDone = ::search)
            CrushButton(onClick = ::search) { Text("Search", fontSize = CrushType.Label) }
        }
        if (status.isNotEmpty()) Text(status, fontSize = CrushType.Label)
        hits.forEach { h ->
            val added = tickers.any { it.symbol == h.ticker.symbol }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${h.ticker.symbol}  ${h.name}", fontSize = CrushType.Body, modifier = Modifier.width(380.dp), maxLines = 1)
                Text(h.kind, fontSize = CrushType.Label, color = CrushColors.TextDim, modifier = Modifier.width(200.dp), maxLines = 1)
                CrushButton(onClick = { if (!added) saveTickers(tickers + h.ticker) }) { Text(if (added) "Added" else "Add", fontSize = CrushType.Label) }
            }
        }
        val raw = searched.uppercase()
        if (hits.isEmpty() && raw.isNotEmpty() && status != "Searching..." && tickers.none { it.symbol == raw }) {
            CrushButton(onClick = {
                saveTickers(tickers + Ticker(raw, tickerLabel(raw, null, null)))
                runCatching { addFocus.requestFocus() } // this button is about to vanish
            }) { Text("Add $raw anyway", fontSize = CrushType.Label) }
        }
        CrushButton(onClick = { set("tickers.symbols", "") }) { Text("Reset to defaults", fontSize = CrushType.Label) }
    }
}
