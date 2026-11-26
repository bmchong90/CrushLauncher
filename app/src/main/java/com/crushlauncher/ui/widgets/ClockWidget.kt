package com.crushlauncher.ui.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.crushlauncher.data.Prefs
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The time and the date as strings, refreshed on the minute; the date has the same length in every bar state. */
class ClockText(val time: String, val date: String)

@Composable
fun rememberClock(): ClockText {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val h24 = remember { prefs.string("clock.24h", "false") }.collectAsState("false").value == "true"
    val now by produceState(LocalDateTime.now()) {
        while (true) {
            value = LocalDateTime.now()
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }
    val locale = Locale.getDefault()
    return ClockText(
        now.format(DateTimeFormatter.ofPattern(if (h24) "HH:mm" else "h:mm a", locale)),
        now.format(DateTimeFormatter.ofPattern("EEE, MMM d", locale)),
    )
}
