package com.crushlauncher.ui.widgets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Slim top bar: every registered [LiveWidgets] item in a row. Only the now-playing pill takes focus. */
@Composable
fun LiveStrip(modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        LiveWidgets.all.forEach { it.content() }
    }
}
