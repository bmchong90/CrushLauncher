package com.crushlauncher.ui.home

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp

/**
 * A tile's moving state, as on the stock Android TV home: arrows beside it (only towards where it can go), LEFT/RIGHT shift it a
 * place ([step] gets -1 or +1), OK or BACK drops it ([done], on release so the press doesn't also click). Every other key is held
 * back, so focus stays on the tile. [growLeft] and [growRight]: how far the focused tile reaches past its bounds on each side, as a
 * fraction of its width (its focus scale), so the arrows sit clear of it.
 */
fun Modifier.moving(canLeft: Boolean, canRight: Boolean, growLeft: Float, growRight: Float, step: (Int) -> Unit, done: () -> Unit): Modifier = onPreviewKeyEvent { e ->
    val down = e.type == KeyEventType.KeyDown
    when (e.key) {
        Key.DirectionLeft -> if (down) step(-1)
        Key.DirectionRight -> if (down) step(1)
        Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Back, Key.Escape -> if (!down) done()
        else -> {}
    }
    true
}.drawWithContent {
    drawContent()
    val r = 14.dp.toPx() // a dark disc under each arrow, so it reads on any art
    val h = 6.dp.toPx()
    val cy = size.height / 2
    fun arrow(cx: Float, dir: Float) {
        drawCircle(Color.Black.copy(alpha = 0.55f), r, Offset(cx, cy))
        val tip = cx + dir * h * 0.5f
        val path = Path().apply { moveTo(tip - dir * h, cy - h); lineTo(tip, cy); lineTo(tip - dir * h, cy + h) }
        drawPath(path, Color.White, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    val gap = r + 6.dp.toPx()
    if (canLeft) arrow(-size.width * growLeft - gap, -1f)
    if (canRight) arrow(size.width * (1f + growRight) + gap, 1f)
}
