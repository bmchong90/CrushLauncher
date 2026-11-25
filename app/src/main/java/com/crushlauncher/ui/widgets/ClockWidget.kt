package com.crushlauncher.ui.widgets

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushType
import androidx.tv.material3.Text
import com.crushlauncher.data.Prefs
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Not a focus stop. Padded like one so every widget keeps the same distance from the rules. */
@Composable
fun ClockWidget() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val expanded = LocalStrip.current.expanded
    val h24 = prefs.string("clock.24h", "false").collectAsState("false").value == "true"
    val now by produceState(LocalDateTime.now()) {
        while (true) {
            value = LocalDateTime.now()
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }
    val locale = Locale.getDefault()
    val time = DateTimeFormatter.ofPattern(if (h24) "HH:mm" else "h:mm a", locale)
    val date = DateTimeFormatter.ofPattern(if (expanded) "EEEE, MMM d" else "EEE, MMM d", locale)
    Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
        if (expanded) Spacer(Modifier.height(StripGrid.Top.height)) // no caption above the time
        val main = if (expanded) StripGrid.Main else StripGrid.Line1
        Text(now.format(time), Modifier.onLine(main), style = CrushType.Tabular, fontSize = if (expanded) CrushType.Title else CrushType.Heading, fontWeight = FontWeight.Medium, maxLines = 1)
        Text(now.format(date), Modifier.onLine(if (expanded) StripGrid.Bottom else StripGrid.Line2), style = CrushType.Tabular, fontSize = CrushType.Caption, color = CrushColors.TextDim, maxLines = 1)
    }
}
