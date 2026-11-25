package com.crushlauncher.ui.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveParsersTest {
    @Test fun forecast() {
        val json = """{"latitude":51.49,"current":{"time":"2026-11-25T07:45","interval":900,"temperature_2m":5.0,"weather_code":3}}"""
        assertEquals(Forecast(5.0, 3), parseForecast(json))
        assertNull(parseForecast("""{"current":{"temperature_2m":5.0}}"""))
        assertNull(parseForecast("not json"))
    }

    @Test fun geocoding() {
        val json = """{"results":[
            {"id":1,"name":"London","latitude":51.5,"longitude":-0.12,"country":"United Kingdom","admin1":"England"},
            {"id":2,"name":"Nowhere","latitude":1.0,"longitude":2.0},
            {"id":3,"name":"NoCoords"}]}"""
        val r = parseGeocoding(json)
        assertEquals(2, r.size)
        assertEquals(City("London", "England", "United Kingdom", 51.5, -0.12), r[0])
        assertNull(r[1].region)
        assertTrue(parseGeocoding("""{"generationtime_ms":0.1}""").isEmpty())
        assertTrue(parseGeocoding("garbage").isEmpty())
    }

    private fun chart(meta: String, series: String = "") =
        """{"chart":{"result":[{"meta":{$meta}$series}],"error":null}}"""

    /** Points every [step] seconds from t=0; null closes are written as JSON null. */
    private fun series(closes: List<Double?>, step: Int = 900, tsCount: Int = closes.size) =
        ""","timestamp":[${(0 until tsCount).joinToString(",") { (it * step).toString() }}],""" +
            """"indicators":{"quote":[{"close":[${closes.joinToString(",") { it?.toString() ?: "null" }}]}]}"""

    private val dayMeta = """"regularMarketPrice":110.0,"chartPreviousClose":50.0,"previousClose":100.0"""

    @Test fun quoteUsesPreviousCloseNotChartPreviousClose() {
        val q = parseQuote(chart(""""instrumentType":"INDEX",$dayMeta""", series(List(30) { 100.0 + it })))!!
        assertEquals(110.0, q.price, 0.0)
        assertEquals(10.0, q.changePct!!, 1e-9)
        assertEquals(30, q.line.size)
    }

    @Test fun quoteWithoutPreviousCloseHasNoChange() {
        assertNull(parseQuote(chart(""""regularMarketPrice":90.0,"chartPreviousClose":100.0"""))!!.changePct)
        assertNull(parseQuote(chart(""""regularMarketPrice":90.0"""))!!.changePct)
    }

    @Test fun quoteMissingFields() {
        assertNull(parseQuote(chart(""""chartPreviousClose":100.0""")))
        assertNull(parseQuote("""{"chart":{"result":null,"error":{"code":"Not Found"}}}"""))
        assertNull(parseQuote("{}"))
    }

    @Test fun cryptoChangeIsRolling24h() {
        // 3 days of hourly points: 25 fall within 24h of the last, padded up to 26 (first kept = index 46).
        val closes = List(72) { 50.0 + it }
        val q = parseQuote(chart(""""instrumentType":"CRYPTOCURRENCY",$dayMeta""", series(closes, step = 3600)))!!
        assertEquals(26, q.line.size)
        assertEquals(96.0f, q.line.first(), 0f)
        assertEquals((110.0 - 96.0) / 96.0 * 100, q.changePct!!, 1e-9)
    }

    @Test fun lineKeepsTwentyFourHours() {
        // 5-minute round-the-clock points over 25h: exactly the last 24h (289 points) is kept.
        val q = parseQuote(chart(dayMeta, series(List(300) { it.toDouble() }, step = 300)))!!
        assertEquals(24 * 12 + 1, q.line.size)
    }

    @Test fun lineHasAtLeastOneTradingDay() {
        // Monday morning: only 3 points within 24h of the last one, so 26 are kept.
        val ts = List(40) { if (it < 37) it * 100_000 else 3_700_000 + (it - 37) * 900 }
        val json = chart(dayMeta, ""","timestamp":[${ts.joinToString(",")}],"indicators":{"quote":[{"close":[${List(40) { it }.joinToString(",")}]}]}""")
        assertEquals(26, parseQuote(json)!!.line.size)
    }

    @Test fun lineDropsNulls() {
        val q = parseQuote(chart(dayMeta, series(listOf(1.0, null, 3.0, null, 5.0))))!!
        assertEquals(listOf(1f, 3f, 5f), q.line)
    }

    @Test fun brokenSeriesStillGivesThePrice() {
        for (s in listOf(
            "", // missing
            series(listOf(1.0, 2.0, 3.0), tsCount = 2), // mismatched lengths
            series(listOf(1.0)), // too short to draw
            series(listOf(null, null, null)),
            ""","timestamp":[1,2],"indicators":{"quote":[{"close":["x",{}]}]}""",
            ""","timestamp":"oops","indicators":5""",
        )) {
            val q = parseQuote(chart(dayMeta, s))!!
            assertEquals(110.0, q.price, 0.0)
            assertTrue(q.line.isEmpty())
            assertEquals(10.0, q.changePct!!, 1e-9)
        }
    }

    @Test fun sparkScaling() {
        assertEquals(listOf(0f, 0.5f, 1f), sparkFractions(listOf(10f, 15f, 20f)))
        assertEquals(listOf(0.5f, 0.5f), sparkFractions(listOf(7f, 7f)))
    }

    @Test fun wmo() {
        assertEquals("Clear", wmoCondition(0))
        assertEquals("Cloudy", wmoCondition(3))
        assertEquals("Fog", wmoCondition(45))
        assertEquals("Rain", wmoCondition(63))
        assertEquals("Rain", wmoCondition(81))
        assertEquals("Snow", wmoCondition(73))
        assertEquals("Storm", wmoCondition(95))
        assertEquals("Unknown", wmoCondition(1234))
    }

    @Test fun formatting() {
        assertEquals("58,672", formatPrice(58671.8))
        assertEquals("1,000", formatPrice(1000.0))
        assertEquals("999.50", formatPrice(999.5))
        assertEquals("142.30", formatPrice(142.3))
        assertEquals("+1.25%", formatPct(1.249))
        assertEquals("-2.80%", formatPct(-2.795))
        assertEquals("+0.00%", formatPct(0.0))
    }

    @Test fun symbolEncoding() {
        assertEquals("%5EGSPC", encodeSymbol("^GSPC"))
        assertEquals("BTC-USD", encodeSymbol("BTC-USD"))
        assertTrue(quoteUrl("^IXIC").contains("/chart/%5EIXIC?"))
    }

    @Test fun tickerPrefs() {
        assertEquals(DEFAULT_TICKERS, parseTickers(""))
        assertEquals(DEFAULT_TICKERS, parseTickers("{bad"))
        assertTrue(parseTickers("[]").isEmpty())
        assertEquals(listOf(Ticker("AAPL", "Apple")), parseTickers("""[{"symbol":"AAPL","label":"Apple"}]"""))
    }

    @Test fun dailyForecast() {
        val json = """{"current":{"temperature_2m":41.4,"weather_code":3,"apparent_temperature":37.6,"is_day":0},
            "daily":{"time":["2026-11-25","2026-11-26","2026-11-27"],"weather_code":[3,61,0],
            "temperature_2m_max":[45.0,50.2,38.0],"temperature_2m_min":[32.0,40.0,25.5],"precipitation_probability_max":[20,80,null]}}"""
        val f = parseForecast(json)!!
        assertEquals(37.6, f.feelsLike!!, 0.0)
        assertEquals(false, f.isDay)
        assertEquals(20, f.rainPct)
        assertEquals(listOf(Day("2026-11-25", 3, 45.0, 32.0), Day("2026-11-26", 61, 50.2, 40.0), Day("2026-11-27", 0, 38.0, 25.5)), f.days)
    }

    @Test fun forecastMissingFields() {
        val f = parseForecast("""{"current":{"temperature_2m":5.0,"weather_code":0},"daily":{"time":["a","b"],"weather_code":[1],"temperature_2m_max":[2.0,3.0],"temperature_2m_min":[1.0,1.5]}}""")!!
        assertNull(f.feelsLike)
        assertEquals(true, f.isDay)
        assertNull(f.rainPct)
        assertEquals(listOf(Day("a", 1, 2.0, 1.0)), f.days) // the ragged second day is dropped
        assertTrue(parseForecast("""{"current":{"temperature_2m":5.0,"weather_code":0},"daily":"nope"}""")!!.days.isEmpty())
    }

    @Test fun weatherCodes() {
        assertEquals(WeatherKind.ClearDay, weatherKind(0, true))
        assertEquals(WeatherKind.ClearNight, weatherKind(0, false))
        assertEquals(WeatherKind.PartlyCloudy, weatherKind(2, true))
        assertEquals(WeatherKind.Cloudy, weatherKind(3, true))
        assertEquals(WeatherKind.Fog, weatherKind(45, true))
        assertEquals(WeatherKind.Rain, weatherKind(53, true))
        assertEquals(WeatherKind.Rain, weatherKind(81, true))
        assertEquals(WeatherKind.Snow, weatherKind(73, true))
        assertEquals(WeatherKind.Thunder, weatherKind(96, true))
        assertEquals(WeatherKind.Cloudy, weatherKind(1234, true))
        assertEquals("Sunny", weatherText(0, true))
        assertEquals("Clear", weatherText(0, false))
        assertEquals("Cloudy", weatherText(3, true))
    }

    @Test fun quoteDayRange() {
        val q = parseQuote(chart(""""regularMarketPrice":110.0,"previousClose":100.0,"regularMarketDayLow":98.5,"regularMarketDayHigh":1111.0"""))!!
        assertEquals(98.5, q.dayLow!!, 0.0)
        assertEquals(1111.0, q.dayHigh!!, 0.0)
        assertNull(parseQuote(chart(""""regularMarketPrice":110.0,"regularMarketDayLow":98.5"""))!!.dayHigh)
    }

    @Test fun priceDiffMatchesThePercentBase() {
        assertEquals("+10.00", priceDiff(Quote(110.0, 10.0)))
        assertEquals("-10.00", priceDiff(Quote(90.0, -10.0)))
        assertEquals("+1,000.00", priceDiff(Quote(11_000.0, 10.0)))
        assertEquals(null, priceDiff(Quote(5.0, null)))
    }

    @Test fun rangeTextLeavesOutMissingEnds() {
        assertEquals("H 60,120  L 58,410", rangeText(Quote(1.0, null, dayHigh = 60_120.0, dayLow = 58_410.0)))
        assertEquals("L 9.50", rangeText(Quote(1.0, null, dayLow = 9.5)))
        assertEquals("", rangeText(Quote(1.0, null)))
    }

    @Test fun unitDefault() {
        assertEquals("F", defaultUnit("US"))
        assertEquals("C", defaultUnit("GB"))
    }

    @Test fun oversizedBodyIsRefused() {
        assertEquals("abc", readCapped("abc".byteInputStream(), 3))
        org.junit.Assert.assertThrows(IllegalStateException::class.java) { readCapped("abcd".byteInputStream(), 3) }
    }
}
