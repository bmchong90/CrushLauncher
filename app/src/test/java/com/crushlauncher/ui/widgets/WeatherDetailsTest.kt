package com.crushlauncher.ui.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherDetailsTest {
    private fun hours(from: String, n: Int): String {
        val times = (0 until n).map { i ->
            val total = from.toInt() + i
            "\"2025-03-%02dT%02d:00\"".format(1 + total / 24, total % 24)
        }
        return """"hourly":{"time":[${times.joinToString()}],"temperature_2m":[${(0 until n).joinToString { "${10 + it}.4" }}],
            "weather_code":[${(0 until n).joinToString { "3" }}],"precipitation_probability":[${(0 until n).joinToString { "${it * 5}" }}]}"""
    }

    private val daily = """"daily":{"time":["2025-03-01","2025-03-02"],"weather_code":[61,0],"temperature_2m_max":[12.6,15.0],
        "temperature_2m_min":[3.2,4.0],"precipitation_probability_max":[40,null],
        "sunrise":["2025-03-01T06:30","2025-03-02T06:28"],"sunset":["2025-03-01T18:00","2025-03-02T18:02"]}"""

    private fun json(current: String = """"time":"2025-03-01T14:15","temperature_2m":11.6,"apparent_temperature":9.4,"weather_code":2,"wind_speed_10m":13.2,"relative_humidity_2m":71""",
                     hourly: String = hours("0", 48), d: String = daily) =
        """{"current":{$current},$hourly,$d}"""

    @Test fun parsesCurrentAndDays() {
        val d = parseWeatherDetails(json(), h24 = true)!!
        assertEquals(11.6, d.temp, 0.0)
        assertEquals(9.4, d.feelsLike!!, 0.0)
        assertEquals(71, d.humidity)
        assertEquals(13.2, d.wind!!, 0.0)
        assertTrue(d.day)
        assertEquals(2, d.days.size)
        assertEquals(40, d.days[0].rainPct)
        assertNull(d.days[1].rainPct) // null entry stays unknown
    }

    @Test fun hoursStartAtCurrentHourAndCrossMidnight() {
        val h = parseWeatherDetails(json(), h24 = true)!!.hours
        assertEquals(6, h.size)
        assertEquals("14:00", h.first().hour)
        assertEquals("2025-03-01T14:00", h.first().time)
        assertEquals("2025-03-01T19:00", h.last().time)
        assertTrue(h[0].day) // 14:00 is between sunrise and sunset
        assertFalse(h[5].day) // 19:00 is after sunset
        val late = parseWeatherDetails(json(current = """"time":"2025-03-01T22:15","temperature_2m":5.0,"weather_code":2"""), h24 = true)!!.hours
        assertEquals("2025-03-02T03:00", late.last().time) // crosses midnight into the next local date
    }

    @Test fun twelveHourLabels() {
        assertEquals("12 am", hourLabel("2025-03-01T00:00", false))
        assertEquals("12 pm", hourLabel("2025-03-01T12:00", false))
        assertEquals("2 pm", hourLabel("2025-03-01T14:00", false))
        assertEquals("9 am", hourLabel("2025-03-01T09:00", false))
        assertEquals("09:00", hourLabel("2025-03-01T09:00", true))
    }

    @Test fun shortHourlyGivesFewerHours() {
        assertEquals(3, parseWeatherDetails(json(hourly = hours("12", 5)), true)!!.hours.size) // 12:00-16:00, from 14
    }

    @Test fun missingSectionsAreTolerated() {
        val d = parseWeatherDetails("""{"current":{"temperature_2m":5,"weather_code":3}}""", true)!!
        assertTrue(d.hours.isEmpty() && d.days.isEmpty())
        assertNull(d.feelsLike)
        assertNull(d.wind)
        assertNull(d.humidity)
    }

    @Test fun raggedDailyDropsOnlyBrokenDays() {
        val ragged = """"daily":{"time":["2025-03-01","2025-03-02"],"weather_code":[61],"temperature_2m_max":[12,13],"temperature_2m_min":[1,2]}"""
        assertEquals(1, parseWeatherDetails(json(d = ragged), true)!!.days.size)
    }

    @Test fun unusableResponsesAreNull() {
        assertNull(parseWeatherDetails("not json", true))
        assertNull(parseWeatherDetails("""{"current":{"weather_code":3}}""", true))
        assertNull(parseWeatherDetails("""{"hourly":{}}""", true))
    }

    @Test fun urlUsesUnit() {
        assertTrue(detailsUrl(1.0, 2.0, "F").contains("fahrenheit") && detailsUrl(1.0, 2.0, "F").contains("mph"))
        assertTrue(detailsUrl(1.0, 2.0, "C").contains("celsius"))
    }
}
