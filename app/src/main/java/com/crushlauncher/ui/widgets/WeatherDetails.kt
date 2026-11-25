package com.crushlauncher.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.theme.Bezel
import com.crushlauncher.ui.theme.CrushButton
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.theme.ScaledDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** [time] is the response's local ISO time (yyyy-MM-ddTHH:mm); [hour] is its display label. */
internal data class HourPoint(val time: String, val hour: String, val code: Int, val day: Boolean, val temp: Double, val rainPct: Int?)
internal data class DayRow(val date: String, val code: Int, val high: Double, val low: Double, val rainPct: Int?)
internal data class WeatherDetail(
    val temp: Double,
    val code: Int,
    val day: Boolean,
    val feelsLike: Double?,
    val wind: Double?,
    val humidity: Int?,
    val hours: List<HourPoint>,
    val days: List<DayRow>,
)

internal fun detailsUrl(lat: Double, lon: Double, unit: String): String {
    val f = unit == "F"
    return "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
        "&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m,relative_humidity_2m" +
        "&hourly=temperature_2m,weather_code,precipitation_probability" +
        "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset" +
        "&forecast_days=5&timezone=auto&temperature_unit=${if (f) "fahrenheit" else "celsius"}" +
        "&wind_speed_unit=${if (f) "mph" else "kmh"}"
}

private fun JsonArray?.num(i: Int) = this?.getOrNull(i)?.jsonPrimitive?.doubleOrNull
private fun JsonArray?.str(i: Int) = this?.getOrNull(i)?.jsonPrimitive?.contentOrNull

/** "14" with [h24], else "2 pm"; [time] is yyyy-MM-ddTHH:mm. */
internal fun hourLabel(time: String, h24: Boolean): String {
    val h = time.substring(11, 13).toInt()
    return if (h24) "%02d:00".format(h) else "${if (h % 12 == 0) 12 else h % 12} ${if (h < 12) "am" else "pm"}"
}

/**
 * Null without a current temperature and code. Missing or short arrays drop only the affected hours or days.
 * Hours start at the response's own current hour and run up to 12, across midnight, in the city's local time.
 */
internal fun parseWeatherDetails(json: String, h24: Boolean): WeatherDetail? = runCatching {
    val root = Json.parseToJsonElement(json).jsonObject
    val cur = root["current"]!!.jsonObject
    val daily = root["daily"] as? JsonObject
    val hourly = root["hourly"] as? JsonObject
    val dDates = daily?.get("time") as? JsonArray
    val dCode = daily?.get("weather_code") as? JsonArray
    val dMax = daily?.get("temperature_2m_max") as? JsonArray
    val dMin = daily?.get("temperature_2m_min") as? JsonArray
    val dRain = daily?.get("precipitation_probability_max") as? JsonArray
    val rise = daily?.get("sunrise") as? JsonArray
    val set = daily?.get("sunset") as? JsonArray

    val days = (dDates?.indices ?: IntRange.EMPTY).mapNotNull { i ->
        DayRow(
            dDates.str(i) ?: return@mapNotNull null,
            dCode.num(i)?.toInt() ?: return@mapNotNull null,
            dMax.num(i) ?: return@mapNotNull null,
            dMin.num(i) ?: return@mapNotNull null,
            dRain.num(i)?.roundToInt(),
        )
    }.take(5)

    // Sunrise and sunset share the hour strings' format, so plain string comparison orders them.
    fun isDay(time: String): Boolean {
        val i = dDates?.indices?.firstOrNull { dDates.str(it) == time.take(10) }
        val up = i?.let { rise.str(it) }
        val down = i?.let { set.str(it) }
        return if (up != null && down != null) time >= up && time < down else time.substring(11, 13).toInt() in 6..19
    }

    val now = cur["time"]?.jsonPrimitive?.contentOrNull
    val hTimes = hourly?.get("time") as? JsonArray
    val hTemp = hourly?.get("temperature_2m") as? JsonArray
    val hCode = hourly?.get("weather_code") as? JsonArray
    val hRain = hourly?.get("precipitation_probability") as? JsonArray
    val hours = (hTimes?.indices ?: IntRange.EMPTY).mapNotNull { i ->
        val t = hTimes.str(i)?.takeIf { it.length >= 16 } ?: return@mapNotNull null
        if (now != null && t.take(13) < now.take(13)) return@mapNotNull null
        HourPoint(
            t, hourLabel(t, h24), hCode.num(i)?.toInt() ?: return@mapNotNull null, isDay(t),
            hTemp.num(i) ?: return@mapNotNull null, hRain.num(i)?.roundToInt(),
        )
    }.take(12)

    WeatherDetail(
        temp = cur["temperature_2m"]!!.jsonPrimitive.doubleOrNull!!,
        code = cur["weather_code"]!!.jsonPrimitive.doubleOrNull!!.toInt(),
        day = if (now != null && now.length >= 16) isDay(now) else true,
        feelsLike = cur["apparent_temperature"]?.jsonPrimitive?.doubleOrNull,
        wind = cur["wind_speed_10m"]?.jsonPrimitive?.doubleOrNull,
        humidity = cur["relative_humidity_2m"]?.jsonPrimitive?.doubleOrNull?.roundToInt(),
        hours = hours,
        days = days,
    )
}.getOrNull()

/** City, current conditions, the next 12 hours and 5 days. Own request on open; Back closes. */
@Composable
fun WeatherDetails(onDismiss: () -> Unit, onChangeCity: () -> Unit = {}) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val city = prefs.string("weather.city", "").collectAsState("").value
    val lat = prefs.string("weather.lat", "").collectAsState("").value.toDoubleOrNull()
    val lon = prefs.string("weather.lon", "").collectAsState("").value.toDoubleOrNull()
    val unit = prefs.string("weather.unit", defaultUnit()).collectAsState(defaultUnit()).value
    val h24 = prefs.string("clock.24h", "false").collectAsState("false").value == "true"
    val shown = city.isNotBlank() && lat != null && lon != null

    // null while loading; a failure (network, bad JSON) is a failed Result.
    val result by produceState<Result<WeatherDetail>?>(null, lat, lon, unit, h24) {
        if (!shown) return@produceState
        value = runCatching {
            val body = withContext(Dispatchers.IO) { httpGet(detailsUrl(lat!!, lon!!, unit)) }
            parseWeatherDetails(body, h24) ?: error("unreadable")
        }
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    ScaledDialog(onDismissRequest = onDismiss) {
        Bezel(Modifier.width(560.dp), radius = 24.dp) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(CrushSpace.L),
                verticalArrangement = Arrangement.spacedBy(CrushSpace.M),
            ) {
                if (shown) {
                    val r = result
                    val d = r?.getOrNull()
                    when {
                        r == null -> Text("Loading weather...", fontSize = CrushType.Body, color = CrushColors.TextDim)
                        d == null -> Text("Weather is not available right now", fontSize = CrushType.Body, color = CrushColors.TextDim)
                        else -> Details(city, d, unit)
                    }
                }
                CrushButton(onChangeCity, Modifier.fillMaxWidth().focusRequester(focus)) {
                    Text("Change city", fontSize = CrushType.Body, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun Details(city: String, d: WeatherDetail, unit: String) {
    val today = d.days.firstOrNull()
    Column(verticalArrangement = Arrangement.spacedBy(CrushSpace.M)) {
        Column {
            Text(city, fontSize = CrushType.Label, color = CrushColors.TextDim, maxLines = 1)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CrushSpace.M)) {
                Icon(weatherIcon(d.code, d.day), null, Modifier.size(44.dp))
                Text("${d.temp.roundToInt()}°", style = CrushType.Tabular, fontSize = CrushType.Display, maxLines = 1)
                Column {
                    Text(weatherText(d.code, d.day), fontSize = CrushType.Body, maxLines = 1)
                    today?.let {
                        Text("H ${it.high.roundToInt()}° L ${it.low.roundToInt()}°", style = CrushType.Tabular, fontSize = CrushType.Label, color = CrushColors.TextDim, maxLines = 1)
                    }
                }
            }
        }
        val caption = listOfNotNull(
            d.feelsLike?.let { "Feels like ${it.roundToInt()}°" },
            d.wind?.let { "Wind ${it.roundToInt()} ${if (unit == "F") "mph" else "km/h"}" },
            d.humidity?.let { "Humidity $it%" },
            today?.rainPct?.let { "Rain $it%" },
        ).joinToString(" · ")
        if (caption.isNotEmpty()) Text(caption, style = CrushType.Tabular, fontSize = CrushType.Caption, color = CrushColors.TextDim)

        if (d.hours.isNotEmpty()) Row(Modifier.fillMaxWidth()) {
            d.hours.forEach { h ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(h.hour, fontSize = CrushType.Caption, color = CrushColors.TextDim, maxLines = 1, textAlign = TextAlign.Center)
                    Icon(weatherIcon(h.code, h.day), null, Modifier.size(20.dp))
                    Text("${h.temp.roundToInt()}°", style = CrushType.Tabular, fontSize = CrushType.Label, maxLines = 1)
                    Text(h.rainPct?.let { "$it%" } ?: "", style = CrushType.Tabular, fontSize = CrushType.Caption, color = CrushColors.Accent, maxLines = 1)
                }
            }
        }

        if (d.days.isNotEmpty()) {
            val lo = d.days.minOf { it.low }
            val hi = d.days.maxOf { it.high }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                d.days.forEach { day ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CrushSpace.S)) {
                        Text(weekdayName(day.date), Modifier.width(44.dp), fontSize = CrushType.Label, maxLines = 1)
                        Icon(weatherIcon(day.code, true), null, Modifier.size(20.dp))
                        Text(day.rainPct?.let { "$it%" } ?: "", Modifier.width(40.dp), style = CrushType.Tabular, fontSize = CrushType.Caption, color = CrushColors.Accent, maxLines = 1, textAlign = TextAlign.End)
                        Text("${day.low.roundToInt()}°", Modifier.width(36.dp), style = CrushType.Tabular, fontSize = CrushType.Label, color = CrushColors.TextDim, maxLines = 1, textAlign = TextAlign.End)
                        RangeBar(day.low, day.high, lo, hi, Modifier.weight(1f))
                        Text("${day.high.roundToInt()}°", Modifier.width(36.dp), style = CrushType.Tabular, fontSize = CrushType.Label, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Thin track for the whole period's range with this day's low to high filled in. */
@Composable
private fun RangeBar(low: Double, high: Double, min: Double, max: Double, modifier: Modifier) {
    val span = (max - min).takeIf { it > 0 } ?: 1.0
    val start = ((low - min) / span).toFloat().coerceIn(0f, 1f)
    val end = ((high - min) / span).toFloat().coerceIn(start, 1f)
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.height(3.dp).background(CrushColors.Hairline, RoundedCornerShape(50))) {
        Box(Modifier.offset(maxWidth * start).width((maxWidth * (end - start)).coerceAtLeast(3.dp)).fillMaxHeight().background(CrushColors.Accent, RoundedCornerShape(50)))
    }
}

private fun weekdayName(iso: String) =
    runCatching { LocalDate.parse(iso).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }.getOrDefault("")
