package com.crushlauncher.ui.widgets

import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Stub: current time only. Another agent replaces the body. */
@Composable
fun LiveStrip(modifier: Modifier = Modifier) {
    val time by produceState(LocalTime.now()) {
        while (true) {
            value = LocalTime.now()
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)), fontSize = 22.sp)
    }
}
