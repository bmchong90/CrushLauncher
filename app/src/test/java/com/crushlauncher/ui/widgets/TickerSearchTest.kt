package com.crushlauncher.ui.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TickerSearchTest {
    @Test fun parsesQuotesAndLabelsThem() {
        val json = """{"quotes":[
            {"symbol":"NVDA","shortname":"NVIDIA Corporation","quoteType":"EQUITY","typeDisp":"Equity","exchDisp":"NASDAQ","isYahooFinance":true},
            {"symbol":"BTC-USD","shortname":"Bitcoin USD","quoteType":"CRYPTOCURRENCY","typeDisp":"Cryptocurrency","exchDisp":"CCC"},
            {"symbol":"^GSPC","shortname":"S&P 500","quoteType":"INDEX","typeDisp":"Index"}],"news":[]}"""
        val r = parseSearch(json)
        assertEquals(listOf(Ticker("NVDA", "NVDA"), Ticker("BTC-USD", "BTC"), Ticker("^GSPC", "S&P 500")), r.map { it.ticker })
        assertEquals(SymbolHit(Ticker("NVDA", "NVDA"), "NVIDIA Corporation", "Equity · NASDAQ"), r[0])
        assertEquals("Index", r[2].kind)
    }

    @Test fun dropsNonQuotesAndTakesMissingFields() {
        val json = """{"quotes":[
            "junk",
            {"shortname":"No symbol"},
            {"symbol":"","quoteType":"EQUITY"},
            {"symbol":"OPT1","isYahooFinance":false,"quoteType":"EQUITY"},
            {"symbol":"ABC"},
            {"symbol":"ETH-USD","longname":"Ethereum USD","quoteType":"CRYPTOCURRENCY"}]}"""
        val r = parseSearch(json)
        assertEquals(listOf(SymbolHit(Ticker("ABC", "ABC"), "ABC", ""), SymbolHit(Ticker("ETH-USD", "ETH"), "Ethereum USD", "CRYPTOCURRENCY")), r)
    }

    @Test fun emptyOrBrokenInputGivesNothing() {
        assertTrue(parseSearch("""{"quotes":[],"news":[]}""").isEmpty())
        assertTrue(parseSearch("""{"count":0}""").isEmpty())
        assertTrue(parseSearch("not json").isEmpty())
    }

    @Test fun urlAndLabels() {
        assertEquals("https://query1.finance.yahoo.com/v1/finance/search?q=s%26p+500&quotesCount=8&newsCount=0", searchUrl("s&p 500"))
        assertEquals("SOL", tickerLabel("SOL-USD", null, null))
        assertEquals("AAPL", tickerLabel("AAPL", "EQUITY", "Apple Inc."))
        assertEquals("Nasdaq", tickerLabel("^IXIC", "INDEX", "Nasdaq"))
    }
}
