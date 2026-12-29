package com.crushlauncher.ui.widgets

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.crushlauncher.media.GlassBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Shield runs Android 11. Use a soft, tiny sample of the already decoded artwork instead
// of a full-window blur or a second image request. Never capture Home controls or text.
@Composable
internal fun Modifier.activityGlass(image: Bitmap?): Modifier {
    val sample by produceState<ImageBitmap?>(null, image) {
        value = null
        if (image != null) value = withContext(Dispatchers.Default) {
            try {
                val scaled = Bitmap.createScaledBitmap(image, 64, 36, true)
                Bitmap.createScaledBitmap(scaled, 22, 13, true).asImageBitmap()
            } catch (_: IllegalArgumentException) { null }
            catch (_: IllegalStateException) { null }
        }
    }
    val fade = animateFloatAsState(if (sample == null) 0f else 1f, tween(350), label = "activity-art")
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return clipToBounds().onGloballyPositioned { coords[0] = it }.drawWithCache {
        val art = sample
        val backdrop = GlassBackdrop.draw
        val tint = Brush.verticalGradient(listOf(Color(0xDD090D15), Color(0xD106080D), Color(0xEE050609)))
        val w = (size.height * 16f / 9f).toInt()
        val dest = IntSize(w, size.height.toInt())
        val right = IntOffset(size.width.toInt() - w, 0)
        onDrawBehind {
            val position = coords[0]
            if (backdrop != null && position != null && position.isAttached) {
                backdrop(this, position.positionInWindow())
            } else if (art != null) {
                drawRect(Color(0xFF080B11))
                drawImage(art, dstSize = dest, dstOffset = right, alpha = fade.value * 0.68f)
            }
            drawRect(tint)
        }
    }
}
