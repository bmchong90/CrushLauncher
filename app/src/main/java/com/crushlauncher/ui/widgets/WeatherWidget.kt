package com.crushlauncher.ui.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import com.crushlauncher.ui.theme.CrushIcons
import com.crushlauncher.ui.theme.CrushColors
import java.time.LocalDate
import java.time.format.TextStyle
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
    val strip = LocalStrip.current
    val open = { strip.openSection("livestrip") }
    if (!shown) {
        StripStop("weather", open) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(CrushIcons.Pin, null, Modifier.size(20.dp), tint = CrushColors.TextDim)
                Text("Set city", fontSize = CrushType.Label, color = CrushColors.TextDim, maxLines = 1)
            }
        }
        return
    }
    val state = LiveData.weather.collectAsState().value
    if (state == null || state.key != "$lat,$lon,$unit") return
    val f = state.reading
    val today = f.days.firstOrNull()
    val temp = "${f.temp.roundToInt()}°$unit"
    StripStop("weather", open) {
        if (!strip.expanded) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(weatherIcon(f.code, f.isDay), null, Modifier.size(26.dp))
                Column {
                    Text(temp, Modifier.onLine(StripGrid.Line1), style = CrushType.Tabular, fontSize = CrushType.Body, maxLines = 1)
                    today?.let { Text("H ${it.high.roundToInt()}° L ${it.low.roundToInt()}°", Modifier.onLine(StripGrid.Line2), style = CrushType.Tabular, fontSize = CrushType.Caption, color = CrushColors.TextDim, maxLines = 1) }
                }
            }
        } else {
            val feels = listOfNotNull(f.feelsLike?.let { "Feels ${it.roundToInt()}°" }, f.rainPct?.let { "Rain $it%" }).joinToString(" · ")
            val days = f.days.drop(1).take(3)
            // Caption line, then icon, temperature and condition, then the next three days inline on the bottom line.
            Column {
                Caption(feels, StripGrid.Top, strip)
                MainRow(weatherIcon(f.code, f.isDay), temp, weatherText(f.code, f.isDay))
                Row(Modifier.stripExtra(strip).heightIn(min = StripGrid.Bottom.height), horizontalArrangement = Arrangement.spacedBy(12.dp)) { // the line is kept with no forecast
                    days.forEach { d ->
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(weekday(d.date), Modifier.onLine(StripGrid.Bottom), fontSize = CrushType.Caption, color = DimDay, maxLines = 1)
                            Icon(weatherIcon(d.code, true), null, Modifier.onLineCentered(StripGrid.Bottom).size(14.dp), tint = DimDay)
                            Text(hiLo(d), Modifier.onLine(StripGrid.Bottom), style = CrushType.Tabular, fontSize = CrushType.Caption, color = DimDay, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

private val DimDay = CrushColors.TextDim.copy(alpha = 0.6f)

private fun hiLo(d: Day) = "${d.high.roundToInt()}°/${d.low.roundToInt()}°"

@Composable
private fun Caption(text: String, line: StripLine, strip: StripState) {
    Text(text, Modifier.onLine(line).stripExtra(strip), style = CrushType.Tabular, fontSize = CrushType.Caption, color = CrushColors.TextDim, maxLines = 1)
}

/** Icon, temperature and condition on the main line. */
@Composable
private fun MainRow(icon: androidx.compose.ui.graphics.vector.ImageVector, temp: String, cond: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, Modifier.onLineCentered(StripGrid.Main).size(34.dp))
        Text(temp, Modifier.onLine(StripGrid.Main), style = CrushType.Tabular, fontSize = CrushType.Heading, maxLines = 1)
        Text(cond, Modifier.onLine(StripGrid.Main), fontSize = CrushType.Label, color = CrushColors.TextDim, maxLines = 1)
    }
}

private fun weekday(iso: String) =
    runCatching { LocalDate.parse(iso).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }.getOrDefault("")
