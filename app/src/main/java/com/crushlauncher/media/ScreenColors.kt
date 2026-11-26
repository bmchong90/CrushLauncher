package com.crushlauncher.media

import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.max
import kotlin.math.min

/**
 * The vivid colours of what is on screen now (the wallpaper's pages, or the focused card), or null. The top bar and the bottom
 * glow follow them while they exist and fall back to the album palette otherwise. Last writer wins; clearing is by owner token,
 * so a stale publisher never wipes another's colours (the one before it shows again).
 */
object ScreenColors {
    val colors = MutableStateFlow<List<Color>?>(null)
    private val owners = LinkedHashMap<Any, List<Color>>()

    @Synchronized
    fun publish(owner: Any, list: List<Color>?) {
        owners.remove(owner)
        if (!list.isNullOrEmpty()) owners[owner] = list
        colors.value = owners.values.lastOrNull()
    }

    fun clear(owner: Any) = publish(owner, null)
}

/**
 * Up to [n] vivid, distinct colours of [pixels] (opaque or not; ARGB): pixels are bucketed into 12 hues and scored by
 * count x saturation x value (greys, s < 0.2, and darks, v < 0.2, are ignored); each pick is the bucket's score-weighted mean,
 * then boosted to at least s 0.65 and v 0.9. Empty when nothing passes.
 */
fun vividColors(pixels: IntArray, n: Int = 3): List<Color> {
    val bins = 12
    val score = DoubleArray(bins); val r = DoubleArray(bins); val g = DoubleArray(bins); val b = DoubleArray(bins)
    for (p in pixels) {
        if ((p ushr 24) < 128) continue
        val pr = (p shr 16) and 0xFF; val pg = (p shr 8) and 0xFF; val pb = p and 0xFF
        val hi = max(pr, max(pg, pb)); val lo = min(pr, min(pg, pb))
        val v = hi / 255.0
        if (hi == 0) continue
        val s = (hi - lo).toDouble() / hi
        if (s < 0.2 || v < 0.2) continue
        val d = (hi - lo).toDouble()
        var h = when (hi) {
            pr -> ((pg - pb) / d) % 6
            pg -> (pb - pr) / d + 2
            else -> (pr - pg) / d + 4
        } * 60
        if (h < 0) h += 360
        val k = ((h / 30).toInt()) % bins
        val w = s * v
        score[k] += w; r[k] += pr * w; g[k] += pg * w; b[k] += pb * w
    }
    return (0 until bins).filter { score[it] > 0 }.sortedByDescending { score[it] }.take(n).map { k ->
        val cr = (r[k] / score[k]).toInt(); val cg = (g[k] / score[k]).toInt(); val cb = (b[k] / score[k]).toInt()
        val hi = max(cr, max(cg, cb)); val lo = min(cr, min(cg, cb))
        val d = (hi - lo).toFloat()
        var h = if (d == 0f) 0f else when (hi) {
            cr -> ((cg - cb) / d) % 6
            cg -> (cb - cr) / d + 2
            else -> (cr - cg) / d + 4
        } * 60
        if (h < 0) h += 360
        Color.hsv(h, max(if (hi == 0) 0f else d / hi, 0.65f).coerceIn(0f, 1f), max(hi / 255f, 0.9f).coerceIn(0f, 1f))
    }
}
