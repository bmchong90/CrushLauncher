package com.crushlauncher.ui.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Column
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushType
import androidx.tv.material3.Text
import com.crushlauncher.data.Prefs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.roundToInt

data class Forecast(val temp: Double, val code: Int)
data class City(val name: String, val region: String?, val country: String?, val lat: Double, val lon: Double)

internal fun defaultUnit(country: String = Locale.getDefault().country) = if (country == "US") "F" else "C"

internal fun forecastUrl(lat: Double, lon: Double, unit: String) =
    "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code" +
        "&temperature_unit=${if (unit == "F") "fahrenheit" else "celsius"}"

internal fun geocodeUrl(query: String) =
    "https://geocoding-api.open-meteo.com/v1/search?name=${URLEncoder.encode(query, "UTF-8")}&count=5"

internal fun parseForecast(json: String): Forecast? = runCatching {
    val cur = Json.parseToJsonElement(json).jsonObject["current"]!!.jsonObject
    Forecast(cur["temperature_2m"]!!.jsonPrimitive.doubleOrNull!!, cur["weather_code"]!!.jsonPrimitive.intOrNull!!)
}.getOrNull()

/** Missing `results` (no match) gives an empty list; entries without name or coordinates are dropped. */
internal fun parseGeocoding(json: String): List<City> = runCatching {
    Json.parseToJsonElement(json).jsonObject["results"]?.jsonArray.orEmpty().mapNotNull {
        val o = it.jsonObject
        City(
            name = o["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
            region = o["admin1"]?.jsonPrimitive?.contentOrNull,
            country = o["country"]?.jsonPrimitive?.contentOrNull,
            lat = o["latitude"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null,
            lon = o["longitude"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null,
        )
    }
}.getOrDefault(emptyList())

internal fun wmoCondition(code: Int): String = when (code) {
    0 -> "Clear"
    1, 2 -> "Partly cloudy"
    3 -> "Cloudy"
    45, 48 -> "Fog"
    in 51..57 -> "Drizzle"
    in 61..67, in 80..82 -> "Rain"
    in 71..77, 85, 86 -> "Snow"
    in 95..99 -> "Storm"
    else -> "Unknown"
}

@Composable
fun WeatherWidget() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val city = prefs.string("weather.city", "").collectAsState("").value
    val lat = prefs.string("weather.lat", "").collectAsState("").value.toDoubleOrNull()
    val lon = prefs.string("weather.lon", "").collectAsState("").value.toDoubleOrNull()
    val unit = prefs.string("weather.unit", defaultUnit()).collectAsState(defaultUnit()).value
    val shown = city.isNotBlank() && lat != null && lon != null
    refreshWhileStarted(listOf(shown, lat, lon, unit), 60_000L) {
        if (shown) LiveData.refreshWeather(lat!!, lon!!, unit)
    }
    val state = LiveData.weather.collectAsState().value
    if (!shown || state == null || state.key != "$lat,$lon,$unit") return
    Column {
        Text("${state.reading.temp.roundToInt()}°$unit", style = CrushType.Tabular, fontSize = CrushType.Body, maxLines = 1)
        Text(wmoCondition(state.reading.code), fontSize = CrushType.Caption, color = CrushColors.TextDim, maxLines = 1)
    }
}
