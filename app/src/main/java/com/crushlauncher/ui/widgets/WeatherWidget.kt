package com.crushlauncher.ui.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import com.crushlauncher.ui.theme.pingPongMarquee
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import com.crushlauncher.ui.theme.CrushIcons
import com.crushlauncher.ui.theme.CrushColors
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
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

/** One day of the daily forecast; [date] is ISO (yyyy-MM-dd) in the city's own time zone. */
data class Day(val date: String, val code: Int, val high: Double, val low: Double)

/** [days] starts with today; every field but [temp] and [code] may be missing. */
data class Forecast(
    val temp: Double,
    val code: Int,
    val feelsLike: Double? = null,
    val isDay: Boolean = true,
    val rainPct: Int? = null,
    val days: List<Day> = emptyList(),
)
data class City(val name: String, val region: String?, val country: String?, val lat: Double, val lon: Double)

internal fun defaultUnit(country: String = Locale.getDefault().country) = if (country == "US") "F" else "C"

internal fun forecastUrl(lat: Double, lon: Double, unit: String) =
    "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
        "&current=temperature_2m,weather_code,apparent_temperature,is_day" +
        "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
        "&forecast_days=4&timezone=auto&temperature_unit=${if (unit == "F") "fahrenheit" else "celsius"}"

internal fun geocodeUrl(query: String) =
    "https://geocoding-api.open-meteo.com/v1/search?name=${URLEncoder.encode(query, "UTF-8")}&count=5"

/** No current temperature or code means null; a missing or ragged `daily` just leaves fewer (or no) days. */
internal fun parseForecast(json: String): Forecast? = runCatching {
    val root = Json.parseToJsonElement(json).jsonObject
    val cur = root["current"]!!.jsonObject
    val daily = root["daily"] as? JsonObject
    fun num(k: String, i: Int) = (daily?.get(k) as? JsonArray)?.getOrNull(i)?.jsonPrimitive?.doubleOrNull
    val dates = daily?.get("time") as? JsonArray ?: JsonArray(emptyList())
    val days = dates.indices.mapNotNull { i ->
        Day(
            dates[i].jsonPrimitive.contentOrNull ?: return@mapNotNull null,
            num("weather_code", i)?.toInt() ?: return@mapNotNull null,
            num("temperature_2m_max", i) ?: return@mapNotNull null,
            num("temperature_2m_min", i) ?: return@mapNotNull null,
        )
    }
    Forecast(
        cur["temperature_2m"]!!.jsonPrimitive.doubleOrNull!!,
        cur["weather_code"]!!.jsonPrimitive.intOrNull!!,
        feelsLike = cur["apparent_temperature"]?.jsonPrimitive?.doubleOrNull,
        isDay = cur["is_day"]?.jsonPrimitive?.intOrNull != 0,
        rainPct = num("precipitation_probability_max", 0)?.roundToInt(),
        days = days,
    )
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


private val DimDot = CrushColors.TextDim.copy(alpha = 0.6f)

/**
 * Time and weather in one left-aligned column and one focus stop (OK opens the weather, or the city setting when there is none).
 * Line 1 time, line 2 date (compact only: " · icon temp" after it, faded out when expanded); line 3 icon, temperature, high and
 * low; line 4 feels-like and, if it fits, the rain chance. Without a city only the time and date show, with a tiny pin on line 2.
 */
@Composable
fun TimeWeatherWidget() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val city = remember { prefs.string("weather.city", "") }.collectAsState("").value
    val lat = remember { prefs.string("weather.lat", "") }.collectAsState("").value.toDoubleOrNull()
    val lon = remember { prefs.string("weather.lon", "") }.collectAsState("").value.toDoubleOrNull()
    val unit = remember { prefs.string("weather.unit", defaultUnit()) }.collectAsState(defaultUnit()).value
    val shown = city.isNotBlank() && lat != null && lon != null
    refreshWhileStarted(listOf(shown, lat, lon, unit), 60_000L) {
        if (shown) LiveData.refreshWeather(lat!!, lon!!, unit)
    }
    val strip = LocalStrip.current
    val clock = rememberClock()
    val reading = LiveData.weather.collectAsState().value
    val f = if (shown) reading?.takeIf { it.key == "$lat,$lon,$unit" }?.reading else null
    val today = f?.days?.firstOrNull()
    StripStop("timeweather", { if (shown) strip.openWeather() else strip.openSection("city") }) {
        // Both states are always laid out (the extra lines only fade), so the width is the widest line of the two and never shifts.
        // The caption (line 4) may widen the column up to MaxWidth; past that it drifts (marquee).
        Layout(content = {
        Column {
            Text(clock.time, Modifier.onLine(StripGrid.Line1), style = CrushType.Tabular, fontSize = CrushType.Heading, fontWeight = FontWeight.Medium, maxLines = 1)
            Row(Modifier.height(StripGrid.Line2.height)) {
                Text(clock.date, Modifier.onLine(StripGrid.Line2), style = CrushType.Tabular, fontSize = CrushType.Caption, color = CrushColors.TextDim, maxLines = 1)
                if (f != null || !shown) Row(Modifier.graphicsLayer { alpha = 1f - strip.extra.value }) {
                    Text(" · ", Modifier.onLine(StripGrid.Line2), fontSize = CrushType.Caption, color = DimDot, maxLines = 1)
                    if (f != null) {
                        Icon(weatherIcon(f.code, f.isDay), null, Modifier.onLineCentered(StripGrid.Line2).size(14.dp))
                        Text(" ${f.temp.roundToInt()}°", Modifier.onLine(StripGrid.Line2), style = CrushType.Tabular, fontSize = CrushType.Caption, maxLines = 1)
                    } else Icon(CrushIcons.Pin, null, Modifier.onLineCentered(StripGrid.Line2).size(14.dp), tint = DimDot)
                }
            }
            Box(Modifier.height(StripGrid.Line3.height).stripExtra(strip)) {
                if (f != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(weatherIcon(f.code, f.isDay), null, Modifier.onLineCentered(StripGrid.Line3).size(18.dp))
                        Text("${f.temp.roundToInt()}°", Modifier.onLine(StripGrid.Line3), style = CrushType.Tabular, fontSize = CrushType.Label, fontWeight = FontWeight.Medium, maxLines = 1)
                        Text(today?.let { "H ${it.high.roundToInt()}° L ${it.low.roundToInt()}°" }.orEmpty(), Modifier.onLine(StripGrid.Line3), style = CrushType.Tabular, fontSize = CrushType.Caption, color = CrushColors.TextDim, maxLines = 1)
                    }
                }
            }
        }
        if (f != null) {
            val feels = f.feelsLike?.let { "Feels ${it.roundToInt()}°" }.orEmpty()
            val rain = f.rainPct?.takeIf { it > 0 }?.let { "Rain $it%" }
            Text(listOfNotNull(feels.takeIf { it.isNotEmpty() }, rain).joinToString(" · "), Modifier.stripExtra(strip).onLine(StripGrid.Line4).pingPongMarquee(CrushType.Tabular.copy(fontSize = 11.sp), CrushColors.TextDim.copy(alpha = 0.45f)), style = CrushType.Tabular, fontSize = 11.sp, color = CrushColors.TextDim.copy(alpha = 0.45f), maxLines = 1, overflow = TextOverflow.Ellipsis) // tertiary
        }
        }) { items, c ->
            val main = items[0].measure(c.copy(minWidth = 0))
            val caption = items.getOrNull(1)?.measure(Constraints(maxWidth = maxOf(main.width, MaxWidth.roundToPx())))
            val w = maxOf(main.width, caption?.width ?: 0)
            layout(w, main.height + StripGrid.Line4.height.roundToPx()) {
                main.placeRelative(0, 0)
                caption?.placeRelative(0, main.height)
            }
        }
    }
}

/** The weather column grows with its widest line up to this; a longer caption drifts instead. */
private val MaxWidth = 200.dp
