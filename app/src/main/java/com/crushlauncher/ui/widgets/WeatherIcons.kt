package com.crushlauncher.ui.widgets

import androidx.compose.ui.graphics.vector.ImageVector
import com.crushlauncher.ui.theme.icon

enum class WeatherKind { ClearDay, ClearNight, PartlyCloudy, Cloudy, Fog, Rain, Snow, Thunder }

/** WMO weather code to one of the eight drawn kinds; unknown codes read as cloudy. */
internal fun weatherKind(code: Int, day: Boolean): WeatherKind = when (code) {
    0 -> if (day) WeatherKind.ClearDay else WeatherKind.ClearNight
    1, 2 -> WeatherKind.PartlyCloudy
    45, 48 -> WeatherKind.Fog
    in 51..67, in 80..82 -> WeatherKind.Rain
    in 71..77, 85, 86 -> WeatherKind.Snow
    in 95..99 -> WeatherKind.Thunder
    else -> WeatherKind.Cloudy
}

/** "Sunny" by day, "Clear" at night, else the plain WMO text. */
internal fun weatherText(code: Int, day: Boolean) = if (code == 0 && day) "Sunny" else wmoCondition(code)

// Same line style as CrushIcons: 24 unit box, 1.5 stroke, round caps.
private const val CLOUD_LOW = "a4,4 0 0 1 -0.5,-7.97a5.5,5.5 0 0 1 10.6,-1.0a4.5,4.5 0 0 1 0.9,8.97z"
private const val RAYS = "M12,3v2 M12,19v2 M3,12h2 M19,12h2 M5.6,5.6l1.4,1.4 M17,17l1.4,1.4 M5.6,18.4l1.4,-1.4 M17,7l1.4,-1.4"

private val clearDay = icon("clear-day", "M8,12a4,4 0 1 0 8,0a4,4 0 1 0 -8,0z", RAYS)
private val clearNight = icon("clear-night", "M20,14.5A8,8 0 1 1 9.5,4a6.5,6.5 0 0 0 10.5,10.5z")
private val partlyCloudy = icon(
    "partly-cloudy",
    "M5.26,9.22a3,3 0 1 1 5.69,-1.74 M8,2.5v1 M2.5,8h1 M4,4l0.8,0.8 M12,4l-0.8,0.8",
    "M9,19a3.5,3.5 0 0 1 -0.4,-6.98a4.8,4.8 0 0 1 9.3,-0.9a4,4 0 0 1 0.6,7.88z",
)
private val cloudy = icon("cloudy", "M7,18$CLOUD_LOW")
private val fog = icon("fog", "M5,8h14 M3,12h18 M7,16h10")
private val rain = icon("rain", "M7,15$CLOUD_LOW", "M8,18.5l-1,2 M12,18.5l-1,2 M16,18.5l-1,2")
private val snow = icon("snow", "M7,15$CLOUD_LOW", "M8,19v0.01 M12,20.5v0.01 M16,19v0.01 M10,17.5v0.01 M14,17.5v0.01")
private val thunder = icon("thunder", "M7,15$CLOUD_LOW", "M12.5,14.5l-2.5,3h3l-2,3")

internal fun weatherIcon(code: Int, day: Boolean): ImageVector = when (weatherKind(code, day)) {
    WeatherKind.ClearDay -> clearDay
    WeatherKind.ClearNight -> clearNight
    WeatherKind.PartlyCloudy -> partlyCloudy
    WeatherKind.Cloudy -> cloudy
    WeatherKind.Fog -> fog
    WeatherKind.Rain -> rain
    WeatherKind.Snow -> snow
    WeatherKind.Thunder -> thunder
}
