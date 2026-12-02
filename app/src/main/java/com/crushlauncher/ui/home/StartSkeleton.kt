package com.crushlauncher.ui.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Spacer
import com.crushlauncher.ui.theme.CrushColors

/**
 * What shows while Home gets ready (the start curtain, and before the settings are read): the page colour with Home's shapes
 * on it, faint, and a soft band of light passing across them. Placed as Home lays out at the default sizes with icon rows (the
 * bar, the news text, the Apps row), so the real thing appears where the shapes were. [alpha] fades it all out, read in draw only.
 */
@Composable
fun StartSkeleton(alpha: () -> Float = { 1f }, modifier: Modifier = Modifier) {
    val sweep = rememberInfiniteTransition(label = "skeleton").animateFloat(
        -0.4f, 1.4f, infiniteRepeatable(tween(SWEEP_MS, easing = LinearEasing), RepeatMode.Restart), label = "skeleton-sweep",
    )
    Spacer(modifier.fillMaxSize().drawWithCache {
        // Fractions of the screen (x and width of its width, y, height and corner of its height), measured off Home itself.
        fun r(x: Float, y: Float, w: Float, h: Float, rad: Float) = Triple(Offset(x * size.width, y * size.height), Size(w * size.width, h * size.height), CornerRadius(rad * size.height))
        val shapes = buildList {
            add(r(0.04f, 0.027f, 0.66f, 0.191f, 0.055f)) // the top bar
            add(r(0.04f, 0.333f, 0.02f, 0.036f, 0.008f)); add(r(0.065f, 0.342f, 0.025f, 0.018f, 0.009f)) // source icon and age
            add(r(0.04f, 0.385f, 0.42f, 0.041f, 0.01f)); add(r(0.04f, 0.443f, 0.30f, 0.041f, 0.01f)) // headline
            add(r(0.04f, 0.518f, 0.45f, 0.021f, 0.01f)); add(r(0.04f, 0.556f, 0.44f, 0.021f, 0.01f)); add(r(0.04f, 0.593f, 0.29f, 0.021f, 0.01f)) // excerpt
            add(r(0.04f, 0.691f, 0.036f, 0.018f, 0.009f)) // "Apps"
            for (i in 0 until 11) add(r(0.048f + 0.076f * i, 0.753f, 0.053f, 0.094f, 0.022f)) // app icons
        }
        val base = Color.White.copy(alpha = 0.045f)
        onDrawBehind {
            val a = alpha().coerceIn(0f, 1f)
            if (a <= 0f) return@onDrawBehind
            drawRect(CrushColors.Background, alpha = a)
            // A diagonal band of light moving left to right across all the shapes at once.
            val x = size.width * sweep.value
            val band = Brush.linearGradient(
                listOf(Color.Transparent, Color.White.copy(alpha = 0.06f), Color.Transparent),
                start = Offset(x - size.width * 0.18f, 0f), end = Offset(x + size.width * 0.18f, size.height * 0.35f),
            )
            for ((o, s, c) in shapes) {
                drawRoundRect(base, o, s, c, alpha = a)
                drawRoundRect(band, o, s, c, alpha = a)
            }
        }
    })
}

private const val SWEEP_MS = 1600
