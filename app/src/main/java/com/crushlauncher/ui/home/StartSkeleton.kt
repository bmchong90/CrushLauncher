package com.crushlauncher.ui.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.crushlauncher.ui.theme.CrushColors

/**
 * What shows while Home gets ready (the start curtain, and before the settings are read): the page colour with a small spinner
 * in the middle. Home then rises in over it (see revealIn). [alpha] fades it all out, read in draw only.
 */
@Composable
fun StartSkeleton(alpha: () -> Float = { 1f }, modifier: Modifier = Modifier) {
    val turn = rememberInfiniteTransition(label = "spinner").animateFloat(
        0f, 360f, infiniteRepeatable(tween(SPIN_MS, easing = LinearEasing), RepeatMode.Restart), label = "spinner-turn",
    )
    Spacer(modifier.fillMaxSize().drawBehind {
        val a = alpha().coerceIn(0f, 1f)
        if (a <= 0f) return@drawBehind
        drawRect(CrushColors.Background, alpha = a)
        val d = 28.dp.toPx()
        val w = 3.dp.toPx()
        val topLeft = Offset((size.width - d) / 2f + w / 2f, (size.height - d) / 2f + w / 2f)
        drawArc(CrushColors.Accent, turn.value, 100f, false, topLeft, Size(d - w, d - w), alpha = a, style = Stroke(w, cap = StrokeCap.Round))
    })
}

private const val SPIN_MS = 900
