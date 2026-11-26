package com.crushlauncher.ui.theme

import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas

// Compose draws brushes with a non-dithered paint, so soft dark gradients band. These use one reused dithered paint
// (drawing happens on the main thread only), which keeps them smooth without any noise layer.
private val paint = Paint().apply { asFrameworkPaint().isDither = true }

private fun DrawScope.prepare(brush: Brush, alpha: Float, blendMode: BlendMode, size: Size) {
    paint.blendMode = blendMode
    brush.applyTo(size, paint, alpha)
}

fun DrawScope.drawDitheredRect(brush: Brush, alpha: Float = 1f, blendMode: BlendMode = BlendMode.SrcOver) {
    prepare(brush, alpha, blendMode, size)
    drawIntoCanvas { it.drawRect(0f, 0f, size.width, size.height, paint) }
}

fun DrawScope.drawDitheredCircle(brush: Brush, radius: Float, center: Offset, alpha: Float = 1f, blendMode: BlendMode = BlendMode.SrcOver) {
    prepare(brush, alpha, blendMode, Size(radius * 2, radius * 2))
    drawIntoCanvas { it.drawCircle(center, radius, paint) }
}

/** A gradient background drawn dithered. */
fun Modifier.ditheredBackground(brush: Brush): Modifier = drawBehind { drawDitheredRect(brush) }
