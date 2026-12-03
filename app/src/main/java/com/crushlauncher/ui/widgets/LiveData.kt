package com.crushlauncher.ui.widgets

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "LiveData"
private const val WEATHER_EVERY_MS = 15 * 60_000L
private const val QUOTES_EVERY_MS = 60_000L
private const val WEATHER_RETRY_MS = 60_000L
private const val MAX_BODY = 4 * 1024 * 1024
private const val DEADLINE_NS = 20_000_000_000L // a slow-drip server beats the per-read timeout
// Yahoo answers 429 to non-browser agents.
internal const val BROWSER_UA =
    "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"

/** Blocking GET; call on Dispatchers.IO. Throws on non-2xx. */
internal fun httpGet(url: String, userAgent: String? = null, bearer: String? = null, timeoutMs: Int = 8_000): String {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        userAgent?.let { c.setRequestProperty("User-Agent", it) }
        bearer?.let { c.setRequestProperty("Authorization", "Bearer $it") }
        if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
        return c.inputStream.use { readCapped(it, MAX_BODY, System.nanoTime() + DEADLINE_NS) }
    } finally {
        c.disconnect()
    }
}

/** Throws past [max] bytes: a user-entered URL can point at anything, and running out of memory would crash-loop Home. */
internal fun readCapped(input: InputStream, max: Int, deadlineNs: Long = Long.MAX_VALUE): String {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    while (true) {
        if (System.nanoTime() - deadlineNs > 0) error("response too slow")
        val n = input.read(buf)
        if (n < 0) return out.toString("UTF-8")
        if (out.size() + n > max) error("response too large")
        out.write(buf, 0, n)
    }
}

/** Process-level cache so the strip shows last values the moment it reappears. */
object LiveData {
    /** [key] identifies the city+unit the reading belongs to. */
    data class WeatherState(val key: String, val reading: Forecast, val fetchedAt: Long)
    data class QuoteState(val quote: Quote, val fetchedAt: Long)

    private val _weather = MutableStateFlow<WeatherState?>(null)
    val weather: StateFlow<WeatherState?> = _weather
    private val _quotes = MutableStateFlow<Map<String, QuoteState>>(emptyMap())
    val quotes: StateFlow<Map<String, QuoteState>> = _quotes

    // When the next request is allowed, and for which reading. Short after a failure: the TV often boots before the network is up.
    @Volatile private var weatherNext = 0L to ""
    // Attempt times (not success times) so a failing endpoint is not retried faster than its interval.
    private val quoteAttempt = ConcurrentHashMap<String, Long>()

    suspend fun refreshWeather(lat: Double, lon: Double, unit: String) {
        val key = "$lat,$lon,$unit"
        val now = System.currentTimeMillis()
        if (weatherNext.second == key && now < weatherNext.first) return
        weatherNext = now + WEATHER_RETRY_MS to key
        try {
            val body = withContext(Dispatchers.IO) { httpGet(forecastUrl(lat, lon, unit)) }
            parseForecast(body)?.let {
                _weather.value = WeatherState(key, it, now)
                weatherNext = now + WEATHER_EVERY_MS to key
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w(TAG, "weather refresh failed: ${e.message}")
        }
    }

    suspend fun refreshQuotes(symbols: List<String>) {
        val now = System.currentTimeMillis()
        val due = symbols.filter { now - (quoteAttempt[it] ?: 0L) >= QUOTES_EVERY_MS }
        if (due.isEmpty()) return
        due.forEach { quoteAttempt[it] = now }
        val fresh = try { coroutineScope {
            due.map { s ->
                async(Dispatchers.IO) {
                    try {
                        parseQuote(httpGet(quoteUrl(s), BROWSER_UA))?.let { s to QuoteState(it, now) }
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        Log.w(TAG, "quote $s failed: ${e.message}")
                        null
                    }
                }
            }.awaitAll().filterNotNull()
        } } catch (e: kotlinx.coroutines.CancellationException) {
            due.forEach { quoteAttempt.remove(it) } // cancelled before an answer: do not let the throttle hide the retry
            throw e
        }
        if (fresh.isNotEmpty()) _quotes.value = _quotes.value + fresh
    }
}

/** Runs [block] every [everyMs] while the lifecycle is at least STARTED; restarts when [key] changes. */
@Composable
internal fun refreshWhileStarted(key: Any?, everyMs: Long, block: suspend () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val current = rememberUpdatedState(block)
    LaunchedEffect(key, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                current.value()
                delay(everyMs)
            }
        }
    }
}
