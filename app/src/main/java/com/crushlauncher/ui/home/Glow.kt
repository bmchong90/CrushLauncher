package com.crushlauncher.ui.home

import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import com.crushlauncher.ui.theme.rememberSnapFirstColor
import com.crushlauncher.ui.theme.startFade
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.drawDitheredRect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Colour of the focused card, for the light behind the rows. */
object Ambient {
    var color by mutableStateOf(CrushColors.Accent)
}

/** The picture's dominant colour (its vivid pixels count most), brightened to glow; a soft white for a grey picture. Opaque ARGB. */
fun glowColor(pixels: IntArray): Int {
    var r = 0.0; var g = 0.0; var b = 0.0; var sum = 0.0
    for (p in pixels) {
        val pr = (p shr 16) and 0xFF; val pg = (p shr 8) and 0xFF; val pb = p and 0xFF
        val hi = maxOf(pr, pg, pb)
        if ((p ushr 24) < 128 || hi < 24) continue // see-through and near-black pixels have no colour to give
        val k = (hi - minOf(pr, pg, pb)).toDouble() * hi
        r += pr * k; g += pg * k; b += pb * k; sum += k
    }
    val hi = if (sum == 0.0) 0.0 else maxOf(r, g, b) / sum
    val lo = if (sum == 0.0) 0.0 else minOf(r, g, b) / sum
    if (hi == 0.0 || (hi - lo) / hi < 0.12) return 0xFFDCDCE0.toInt()
    fun ch(c: Double) = ((c / sum - lo * 0.7) / (hi - lo * 0.7) * 235).roundToInt() // less of what all channels share: mixed pictures stay colourful
    return (0xFF shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
}

private val cache = LruCache<String, Color>(120)

/** Glow colour of [url] (a tiny decode); the accent until it is known or when there is no picture. Call it only for the focused card. */
@Composable
fun rememberGlow(url: String?): Color {
    val context = LocalContext.current
    val color by produceState(url?.let(cache::get) ?: CrushColors.Accent, url) {
        value = if (url == null) CrushColors.Accent else cache.get(url) ?: run {
            delay(80) // not for every card a held key runs past
            loadGlow(context, url)
        }
        Ambient.color = value
    }
    return color
}

/** Works out (and caches) [url]'s glow colour ahead of focus, so the light behind the rows is right from a card's first focus. */
suspend fun warmGlow(context: android.content.Context, url: String?) { if (url != null && cache.get(url) == null) loadGlow(context, url) }

private suspend fun loadGlow(context: android.content.Context, url: String): Color {
    val res = context.imageLoader.execute(ImageRequest.Builder(context).data(url).size(32).allowHardware(false).build())
    val bmp = ((res as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap ?: return CrushColors.Accent
    return withContext(Dispatchers.Default) {
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        Color(glowColor(px))
    }.also { cache.put(url, it) }
}

/**
 * Behind the rows once the open area is gone: two very large, very soft pools of light in the focused card's colour. The brushes
 * are rebuilt only when the colour changes (it crossfades over 1.2 s); otherwise nothing is recomputed. Dithered, with the fade
 * as draw alpha (no layer), and a long eased fall-off to nothing, so there is no band and no edge.
 */
@Composable
fun RowsBackdrop(open: State<Float>) {
    val warmed = androidx.compose.runtime.remember { BooleanArray(1) }
    val tint = rememberSnapFirstColor(Ambient.color, startFade(1200, CrushMotion.Ease), CrushColors.Accent)
    Spacer(
        Modifier.fillMaxSize().drawWithCache {
            val c = lerp(tint.value, CrushColors.Background, 0.45f)
            fun pool(x: Float, y: Float, r: Float) = Brush.radialGradient(
                0f to c, 0.3f to c.copy(alpha = 0.55f), 0.6f to c.copy(alpha = 0.14f), 1f to c.copy(alpha = 0f),
                center = Offset(size.width * x, size.height * y), radius = size.width * r,
            )
            val a = pool(0.12f, 0.2f, 0.75f); val b = pool(0.95f, 0.95f, 0.7f)
            onDrawBehind {
                var k = (1f - open.value).coerceIn(0f, 1f)
                // Drawn once while still hidden (far too faint to see), so its shaders are ready before the first scroll needs them.
                if (k <= 0.001f) { if (warmed[0]) return@onDrawBehind; warmed[0] = true; k = 0.01f }
                drawDitheredRect(a, alpha = 0.16f * k)
                drawDitheredRect(b, alpha = 0.10f * k)
            }
        },
    )
}
