package com.crushlauncher.ui.widgets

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
import androidx.tv.material3.Button
import androidx.tv.material3.Switch
import androidx.tv.material3.Text
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.dpadLeavesField
import com.crushlauncher.ui.theme.CrushColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Composable
fun LiveStripSettings() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val city = prefs.string("weather.city", "").collectAsState("").value
    val unit = prefs.string("weather.unit", defaultUnit()).collectAsState(defaultUnit()).value
    val h24 = prefs.string("clock.24h", "false").collectAsState("false").value == "true"
    val tickers = parseTickers(prefs.string("tickers.symbols", "").collectAsState("").value)

    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<City>>(emptyList()) }
    var status by remember { mutableStateOf("") }
    val unitFocus = remember { FocusRequester() }
    val addFocus = remember { FocusRequester() }
    var newSymbol by remember { mutableStateOf("") }
    var newLabel by remember { mutableStateOf("") }

    fun set(key: String, value: String) = scope.launch { prefs.setString(key, value) }
    fun saveTickers(list: List<Ticker>) = set("tickers.symbols", Json.encodeToString(list))
    fun move(i: Int, d: Int) {
        if (i + d in tickers.indices) saveTickers(tickers.toMutableList().apply { add(i + d, removeAt(i)) })
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Weather", fontSize = 22.sp)
        Text(if (city.isBlank()) "No city set (weather hidden)" else "City: $city", fontSize = 16.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Field(query, { query = it }, "City name", Modifier.width(320.dp))
            Button(onClick = {
                val q = query.trim()
                if (q.isEmpty()) return@Button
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
            }) { Text("Search", fontSize = 14.sp) }
            if (city.isNotBlank()) Button(onClick = {
                set("weather.city", ""); set("weather.lat", ""); set("weather.lon", "")
                runCatching { unitFocus.requestFocus() } // this button is about to vanish
            }) { Text("Clear city", fontSize = 14.sp) }
        }
        if (status.isNotEmpty()) Text(status, fontSize = 14.sp)
        results.forEach { c ->
            Button(onClick = {
                scope.launch {
                    prefs.setString("weather.city", c.name)
                    prefs.setString("weather.lat", c.lat.toString())
                    prefs.setString("weather.lon", c.lon.toString())
                }
                results = emptyList(); query = ""
                runCatching { unitFocus.requestFocus() } // the result buttons are about to vanish; keep focus nearby
            }) { Text(listOfNotNull(c.name, c.region, c.country).joinToString(", "), fontSize = 14.sp) }
        }
        Button(onClick = { set("weather.unit", if (unit == "F") "C" else "F") }, modifier = Modifier.focusRequester(unitFocus)) {
            Text("Temperature unit: °$unit (press to change)", fontSize = 14.sp)
        }

        Spacer(Modifier.height(12.dp))
        Text("Clock", fontSize = 22.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Switch(checked = h24, onCheckedChange = { set("clock.24h", it.toString()) })
            Text("24-hour clock", fontSize = 16.sp)
        }

        Spacer(Modifier.height(12.dp))
        Text("Tickers", fontSize = 22.sp)
        // Up/Down stay on screen (no-ops at the ends) and rows are keyed, so focus follows a moved ticker.
        tickers.forEachIndexed { i, t ->
            key(t.symbol) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${t.label} (${t.symbol})", fontSize = 16.sp, modifier = Modifier.width(260.dp), maxLines = 1)
                    Button(onClick = { move(i, -1) }) { Text("Up", fontSize = 14.sp) }
                    Button(onClick = { move(i, 1) }) { Text("Down", fontSize = 14.sp) }
                    Button(onClick = {
                        saveTickers(tickers - t)
                        runCatching { addFocus.requestFocus() } // this row is about to vanish
                    }) { Text("Remove", fontSize = 14.sp) }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Field(newSymbol, { newSymbol = it }, "Symbol, e.g. AAPL", Modifier.width(220.dp))
            Field(newLabel, { newLabel = it }, "Label", Modifier.width(180.dp))
            Button(onClick = {
                val s = newSymbol.trim()
                if (s.isEmpty()) return@Button
                saveTickers(tickers + Ticker(s, newLabel.trim().ifEmpty { s }))
                newSymbol = ""; newLabel = ""
            }, modifier = Modifier.focusRequester(addFocus)) { Text("Add", fontSize = 14.sp) }
        }
        Button(onClick = { set("tickers.symbols", "") }) { Text("Reset to defaults", fontSize = 14.sp) }
    }
}

@Composable
internal fun Field(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), // the TV keyboard's check key moves on to the next control
        textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
        cursorBrush = SolidColor(Color.White),
        modifier = modifier
            .dpadLeavesField()
            .onFocusChanged { focused = it.isFocused }
            .background(CrushColors.Surface)
            .border(BorderStroke(if (focused) 3.dp else 1.dp, if (focused) Color.White else Color.Gray))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        decorationBox = { inner ->
            if (value.isEmpty()) Text(hint, fontSize = 16.sp, color = Color.Gray)
            inner()
        },
    )
}
