package com.crushlauncher.ui.widgets

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/** One search match: [ticker] is what Add stores; [name] and [kind] (type and exchange) only describe it in the list. */
data class SymbolHit(val ticker: Ticker, val name: String, val kind: String)

// shortcut: same unofficial Yahoo host as the quotes; if it breaks, the "Add anyway" path still takes a raw symbol
internal fun searchUrl(query: String) =
    "https://query1.finance.yahoo.com/v1/finance/search?q=${encodeSymbol(query)}&quotesCount=8&newsCount=0"

/** Crypto drops "-USD", an index uses its short name, everything else (and an unknown type) its symbol. */
internal fun tickerLabel(symbol: String, quoteType: String?, shortName: String?): String = when (quoteType) {
    "CRYPTOCURRENCY" -> symbol.removeSuffix("-USD")
    "INDEX" -> shortName ?: symbol
    null -> symbol.removeSuffix("-USD")
    else -> symbol
}

/** Entries without a symbol, or that Yahoo marks as not its own (no quote to fetch), are dropped; unreadable input gives an empty list. */
internal fun parseSearch(json: String): List<SymbolHit> = runCatching {
    Json.parseToJsonElement(json).jsonObject["quotes"]?.jsonArray.orEmpty().mapNotNull {
        val o = it as? JsonObject ?: return@mapNotNull null
        fun str(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull?.takeIf { v -> v.isNotBlank() }
        if ((o["isYahooFinance"] as? JsonPrimitive)?.contentOrNull == "false") return@mapNotNull null
        val symbol = str("symbol") ?: return@mapNotNull null
        val type = str("quoteType")
        val name = str("shortname") ?: str("longname")
        SymbolHit(
            Ticker(symbol, tickerLabel(symbol, type, name)),
            name ?: symbol,
            listOfNotNull(str("typeDisp") ?: type, str("exchDisp")).joinToString(" · "),
        )
    }
}.getOrDefault(emptyList())
