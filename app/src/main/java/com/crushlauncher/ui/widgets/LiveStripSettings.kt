package com.crushlauncher.ui.widgets

import com.crushlauncher.ui.theme.CrushButton
import com.crushlauncher.ui.theme.CrushField
import com.crushlauncher.ui.theme.CrushType

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.crushlauncher.apps.ConfirmDialog
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.settings.ActionRow
import com.crushlauncher.ui.settings.rememberPrefs
import com.crushlauncher.ui.settings.GroupLabel
import com.crushlauncher.ui.settings.Note
import com.crushlauncher.ui.settings.ReorderList
import com.crushlauncher.ui.settings.Screen
import com.crushlauncher.ui.settings.SubNav
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** City search (Open-Meteo geocoding): a field, Search, and one button per match. [extra] sits beside Search; [searchFocus] focuses Search. */
@Composable
fun CityPicker(onPicked: (City) -> Unit, modifier: Modifier = Modifier, searchFocus: FocusRequester = remember { FocusRequester() }, extra: @Composable () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<City>>(emptyList()) }
    var status by remember { mutableStateOf("") }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) { // the focused field grows; keep it off the button
            CrushField(query, { query = it }, "City name", Modifier.width(320.dp))
            CrushButton(modifier = Modifier.focusRequester(searchFocus), onClick = {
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
                runCatching { searchFocus.requestFocus() } // the results are about to vanish
                results = emptyList(); query = ""
            }) { Text(listOfNotNull(c.name, c.region, c.country).joinToString(", "), fontSize = CrushType.Label) }
        }
    }
}

/** Settings sub-screen: find a city for the weather. */
@Composable
internal fun CityScreen(nav: SubNav) {
    val prefs = rememberPrefs()
    val scope = rememberCoroutineScope()
    val city = prefs.string("weather.city", "").collectAsState("").value
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<City>>(emptyList()) }
    var status by remember { mutableStateOf("") }
    fun search() {
        val q = query.trim()
        if (q.isEmpty()) return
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
    }
    nav.Screen("City") {
        Note(if (city.isBlank()) "No city set, the weather is hidden." else "Now: $city")
        CrushField(query, { query = it }, "City name", Modifier.fillMaxWidth(), onDone = ::search)
        ActionRow("Search", ::search, chevron = false)
        if (status.isNotEmpty()) Note(status)
        results.forEach { c ->
            ActionRow(listOfNotNull(c.name, c.region, c.country).joinToString(", "), {
                scope.launch {
                    prefs.setString("weather.city", c.name)
                    prefs.setString("weather.lat", c.lat.toString())
                    prefs.setString("weather.lon", c.lon.toString())
                }
                nav.close() // done: back to the menu, whose City row shows the new value
            }, chevron = false)
        }
        if (city.isNotBlank()) ActionRow("Clear city", {
            scope.launch { prefs.setString("weather.city", ""); prefs.setString("weather.lat", ""); prefs.setString("weather.lon", "") }
            nav.close()
        }, chevron = false)
    }
}

/** Settings sub-screen: the ticker list (reorderable) and a symbol search. */
@Composable
internal fun TickersScreen(nav: SubNav) {
    val prefs = rememberPrefs()
    val scope = rememberCoroutineScope()
    val tickers = parseTickers(prefs.string("tickers.symbols", "").collectAsState("").value)
    var query by remember { mutableStateOf("") }
    var searched by remember { mutableStateOf("") } // the query the results below belong to
    var hits by remember { mutableStateOf<List<SymbolHit>>(emptyList()) }
    var status by remember { mutableStateOf("") }
    var resetting by remember { mutableStateOf(false) }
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
    fun save(list: List<Ticker>) = scope.launch { prefs.setString("tickers.symbols", Json.encodeToString(list)) }
    // Edits apply to the stored list, not the composition snapshot, so two quick edits before the store re-emits both land.
    fun edit(change: (List<Ticker>) -> List<Ticker>) = scope.launch {
        val cur = parseTickers(prefs.string("tickers.symbols", "").first())
        prefs.setString("tickers.symbols", Json.encodeToString(change(cur)))
    }
    fun add(t: Ticker) = edit { if (it.size < MAX_TICKERS && it.none { x -> x.symbol == t.symbol }) it + t else it }

    nav.Screen("Tickers") {
        ReorderList(
            tickers, { it.symbol }, { "${it.label} (${it.symbol})" }, { save(it) },
            menu = { t -> listOf("Remove" to { edit { it - t } }) },
            fallback = nav.back,
        )
        Note("OK picks a ticker up to move it. Hold OK to remove it.")
        GroupLabel("Add")
        CrushField(query, { query = it }, "Search stocks, crypto, indices", Modifier.fillMaxWidth(), onDone = ::search)
        ActionRow("Search", ::search, chevron = false)
        if (status.isNotEmpty()) Note(status)
        hits.forEach { h ->
            val added = tickers.any { it.symbol == h.ticker.symbol }
            ActionRow("${h.ticker.symbol}  ${h.name}", { if (!added) add(h.ticker) }, value = if (added) "Added" else h.kind, chevron = false)
        }
        val raw = searched.uppercase()
        if (hits.isEmpty() && raw.isNotEmpty() && status != "Searching..." && tickers.none { it.symbol == raw }) {
            ActionRow("Add $raw anyway", {
                runCatching { nav.back.requestFocus() } // this row is about to vanish
                add(Ticker(raw, tickerLabel(raw, null, null)))
            }, chevron = false)
        }
        ActionRow("Reset to defaults", { resetting = true }, chevron = false)
    }
    if (resetting) ConfirmDialog("Reset tickers to defaults?", { scope.launch { prefs.setString("tickers.symbols", "") } }, { resetting = false })
}
