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

    private fun chart(meta: String) = """{"chart":{"result":[{"meta":{$meta}}],"error":null}}"""

    @Test fun quote() {
        val q = parseQuote(chart(""""regularMarketPrice":110.0,"chartPreviousClose":100.0,"previousClose":50.0"""))!!
        assertEquals(110.0, q.price, 0.0)
        assertEquals(10.0, q.changePct!!, 1e-9)
    }

    @Test fun quotePreviousCloseFallback() {
        val q = parseQuote(chart(""""regularMarketPrice":90.0,"previousClose":100.0"""))!!
        assertEquals(-10.0, q.changePct!!, 1e-9)
    }

    @Test fun quoteMissingFields() {
        assertNull(parseQuote(chart(""""chartPreviousClose":100.0""")))
        assertNull(parseQuote("""{"chart":{"result":null,"error":{"code":"Not Found"}}}"""))
        assertNull(parseQuote("{}"))
        assertNull(parseQuote(chart(""""regularMarketPrice":90.0"""))!!.changePct)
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

    @Test fun unitDefault() {
        assertEquals("F", defaultUnit("US"))
        assertEquals("C", defaultUnit("GB"))
    }

    @Test fun oversizedBodyIsRefused() {
        assertEquals("abc", readCapped("abc".byteInputStream(), 3))
        org.junit.Assert.assertThrows(IllegalStateException::class.java) { readCapped("abcd".byteInputStream(), 3) }
    }
}
