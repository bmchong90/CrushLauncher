package com.crushlauncher.ui.theme

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.darkColorScheme

object CrushColors {
    val Background = Color(0xFF0E0E12)
    val Surface = Color(0xFF1B1B22)
    val Accent = Color(0xFFE91E63)
    val Scrim = Color(0xE6000000)
}

object CrushDims {
    val ScreenPadding = 48.dp
    val RowGap = 16.dp
    val TileWidth = 192.dp
}

@Composable
fun CrushTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = CrushColors.Accent,
            background = CrushColors.Background,
            surface = CrushColors.Background,
            surfaceVariant = CrushColors.Surface,
        ),
    ) {
        Surface(Modifier.fillMaxSize()) { content() }
    }
}
