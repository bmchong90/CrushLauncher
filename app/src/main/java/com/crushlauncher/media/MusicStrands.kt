package com.crushlauncher.media

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Single switch for the line bundle that weaves around the music halo. */
internal const val STRANDS_ON = false

private const val K = 7 // lines
private const val S = 120 // samples around the loop (every 2nd outline point)
private const val CH = 24 // chunks per line
private const val PER = S / CH
private const val TAU = 2f * PI.toFloat()

private val BASE = floatArrayOf(4.0f, 4.9f, 5.7f, 6.6f, 7.4f, 8.3f, 9.2f) // dp out from the outline
private val PEAK = floatArrayOf(0.44f, 0.20f, 0.30f, 0.18f, 0.40f, 0.22f, 0.26f) // a couple bright, the rest faint
private val WIDTH = floatArrayOf(1.3f, 0.8f, 1.0f, 0.9f, 1.4f, 0.8f, 1.1f) // dp
private val PH = floatArrayOf(0.0f, 1.9f, 3.7f, 5.1f, 2.6f, 4.4f, 0.9f)
private val SPD = floatArrayOf(1.00f, 0.85f, 1.2f, 0.95f, 1.1f, 0.8f, 1.05f)

/**
 * Seven fine lines tracing the halo's outer rim, each a few travelling sines (3, 5 and 9 whole cycles, so they close seamlessly)
 * that cross and weave. Music sets their swing (bass the slow wave, mids and highs the faster ones). A slow noise thins stretches
 * of each line until they vanish, lifting and widening as they go, so they break up like smoke. Drawn in chunks with one Path,
 * no per-frame allocation, no frames requested of its own.
 */
internal class Strands {
    private val path = Path()
    private val sx = FloatArray(S); private val sy = FloatArray(S); private val sv = FloatArray(S)
    private val ca = FloatArray(CH); private val cl = FloatArray(CH); private val cc = IntArray(CH)
    private var last = 0L
    private var gate = 0f; private var loud = 0f; private var eb = 0f; private var em = 0f; private var eh = 0f
    private var dens = 0f
    private lateinit var main: Array<Array<Stroke>>
    private lateinit var under: Array<Stroke>

    fun reset() { last = 0L; gate = 0f }

    fun frame(s: DrawScope, f: Float, glow: MusicGlow, px: FloatArray, py: FloatArray, nx: FloatArray, ny: FloatArray, own: FloatArray, cx: Float, cy: Float, d: Float) {
        val now = System.nanoTime()
        val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceIn(0f, 0.1f)
        last = now
        if (dens != d) {
            dens = d
            main = Array(K) { k -> Array(3) { j -> Stroke(WIDTH[k] * (1f + 0.35f * j) * d, cap = StrokeCap.Round) } }
            under = Array(K) { Stroke(3.8f * d, cap = StrokeCap.Round) }
        }
        val l = glow.raw()
        val ok = glow.live.value > 0.9f && glow.halo.value > 0.5f
        val a = 1f - exp(-dt / 0.15f) // about 150 ms: flows instead of jittering
        gate += ((if (ok) 1f else 0f) - gate) * a
        loud += (l.loudness.coerceIn(0f, 1f) - loud) * a
        eb += (l.bass.coerceIn(0f, 1f) - eb) * a
        em += ((l.lowMid + l.highMid) * 0.5f).coerceIn(0f, 1f).minus(em) * a
        eh += (l.treble.coerceIn(0f, 1f) - eh) * a
        if (gate < 0.01f) return
        val t = glow.time.value
        val deg = glow.angle()
        val w3 = 0.5f + eb; val w5 = 0.35f + em; val w9 = 0.2f + eh
        val wn = 1f / (w3 + w5 + w9)
        val ampBase = (1.5f + 5.5f * loud) * d * gate
        val c1 = glow.c1.value.toArgb(); val c2 = glow.c2.value.toArgb()
        // Glow strength per chunk, shared by all lines.
        for (c in 0 until CH) {
            val i = (c * PER + PER / 2) * 2
            val fr = i / px.size.toFloat()
            ca[c] = 0.35f + 0.65f * max(own[i], 0.8f * arcAlpha(fr - deg / 360f, 0f, 1f)).coerceIn(0f, 1f)
        }
        for (k in 0 until K) {
            val ph = PH[k]; val sp = SPD[k]
            for (j in 0 until S) {
                val i = j * 2; val u = j / S.toFloat()
                val wave = (w3 * sin(TAU * 3f * u - 0.55f * sp * t + ph) + w5 * sin(TAU * 5f * u + 0.85f * sp * t + ph * 1.7f) + w9 * sin(TAU * 9f * u - 1.3f * sp * t + ph * 2.3f)) * wn
                val nz = 0.5f + 0.3f * sin(TAU * 2f * u + 0.23f * sp * t + ph) + 0.2f * sin(TAU * 5f * u - 0.31f * t + ph * 2f)
                val x = ((nz - 0.3f) / 0.3f).coerceIn(0f, 1f)
                val vis = x * x * (3f - 2f * x)
                sv[j] = vis
                val off = max(1.2f * d, BASE[k] * d + ampBase * (0.6f + 0.6f * own[i]) * wave + (1f - vis) * 2.5f * d) // dissolving stretches lift away
                sx[j] = px[i] + nx[i] * off; sy[j] = py[i] + ny[i] * off
            }
            val ps = PEAK[k] * f * gate
            val rgb = rgbMix(rgbMix(c1, c2, 0.5f + 0.5f * sin(TAU * k / K.toFloat() + t * 0.15f)), 0xFFFFFF, 0.2f)
            for (c in 0 until CH) {
                val v = sv[(c * PER + PER / 2) % S]
                val al = ps * ca[c] * v
                if (al < 0.004f) continue
                val a0 = c * PER
                path.rewind()
                path.moveTo((sx[a0] + sx[a0 + 1]) * 0.5f, (sy[a0] + sy[a0 + 1]) * 0.5f)
                for (q in a0 + 1..a0 + PER) {
                    val m = q % S; val n2 = (q + 1) % S
                    path.quadraticTo(sx[m], sy[m], (sx[m] + sx[n2]) * 0.5f, (sy[m] + sy[n2]) * 0.5f)
                }
                s.drawPath(path, Color(withAlpha(rgb, al * 0.2f)), style = under[k])
                s.drawPath(path, Color(withAlpha(rgb, al)), style = main[k][if (v > 0.8f) 0 else if (v > 0.45f) 1 else 2])
            }
        }
    }
}
