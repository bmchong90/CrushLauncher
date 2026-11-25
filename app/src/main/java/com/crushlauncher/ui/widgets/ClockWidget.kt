package com.crushlauncher.ui.widgets

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.crushlauncher.data.Prefs
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun ClockWidget() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val h24 = prefs.string("clock.24h", "false").collectAsState("false").value == "true"
    val now by produceState(LocalDateTime.now()) {
        while (true) {
            value = LocalDateTime.now()
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }
    val locale = Locale.getDefault()
    val time = DateTimeFormatter.ofPattern(if (h24) "HH:mm" else "h:mm a", locale)
    val date = DateTimeFormatter.ofPattern("EEE, MMM d", locale)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(now.format(time), fontSize = 22.sp, maxLines = 1)
        Spacer(Modifier.width(12.dp))
        Text(now.format(date), fontSize = 16.sp, maxLines = 1)
    }
}
