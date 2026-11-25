package com.crushlauncher.ui.theme

import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.darkColorScheme

object CrushColors {
    val Background = Color(0xFF0B0C0F)
    val Surface = Color(0xFF16181D)
    val Dialog = Color(0xFF101216)
    val SurfaceHigh = Color(0xFF262A32)
    val Accent = Color(0xFF8FB4DC) // calm steel blue: switches, progress, selected states only
    val OnAccent = Color(0xFF0B0C0F)
    val Text = Color(0xFFEEEEEA)
    val TextDim = Color(0xA6EEEEEA) // 65%
    val Scrim = Color(0xE6000000)
    val Up = Color(0xFF6FBF8E)
    val Down = Color(0xFFE07A7A)
}

/** The one type scale: use these instead of literal sizes. */
object CrushType {
    val Display = 34.sp
    val Title = 26.sp
    val Heading = 20.sp
    val Body = 16.sp
    val Label = 14.sp
    val Caption = 12.sp
}

/** The one spacing scale. */
object CrushSpace {
    val Xs = 4.dp
    val S = 8.dp
    val M = 16.dp
    val L = 24.dp
    val Xl = 48.dp
}

object CrushDims {
    val ScreenPadding = CrushSpace.Xl
    val RowGap = CrushSpace.S
    val TileWidth = 176.dp
}

/** Shared motion: quick springs, no overshoot. */
object CrushMotion {
    fun <T> snap() = spring<T>(dampingRatio = 1f, stiffness = 500f)
    const val ScreenMs = 180
}

@Composable
fun CrushTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = CrushColors.Accent,
            onPrimary = CrushColors.OnAccent,
            secondary = CrushColors.SurfaceHigh,
            onSecondary = CrushColors.Text,
            background = CrushColors.Background,
            onBackground = CrushColors.Text,
            surface = CrushColors.Background,
            onSurface = CrushColors.Text,
            surfaceVariant = CrushColors.Surface,
            onSurfaceVariant = CrushColors.TextDim,
            inverseSurface = CrushColors.SurfaceHigh,
            inverseOnSurface = CrushColors.Text,
            border = CrushColors.TextDim,
        ),
    ) {
        Surface(Modifier.fillMaxSize()) { content() }
    }
}
