package com.crushlauncher.media

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** Single switch for the smoke-like filaments that drift off the music halo. */
internal const val WISPS_ON = false

private const val N = 12 // live wisps at most
private const val P = 18 // points per trail
private const val STEP = 0.075f // seconds between stored trail points

/**
 * A few hairline trails peeling off the halo's outline and curling away like smoke. Fixed pools and one reused Path, no
 * per-frame allocation. Ticked by wall-clock time from the halo's draw, so a paused bar still lets them dissipate (the halo's
 * own fade keeps drawing for that second and a half) and nothing requests a frame by itself.
 */
internal class Wisps {
    private val xs = FloatArray(N * P); private val ys = FloatArray(N * P)
    private val head = IntArray(N); private val cnt = IntArray(N); private val live = BooleanArray(N)
    private val age = FloatArray(N); private val life = FloatArray(N)
    private val nx = FloatArray(N); private val ny = FloatArray(N); private val side = FloatArray(N)
    private val seed = FloatArray(N); private val mix = FloatArray(N); private val peak = FloatArray(N); private val acc = FloatArray(N)
    private var last = 0L; private var clk = 0f
    private var spawnIn = 1f; private var cool = 0f; private var lastHit = 0f
    private val path = Path()
    private var strokes: Array<Stroke>? = null
    private var soft: Stroke? = null
    private var strokeDens = 0f

    fun reset() { live.fill(false); last = 0L }

    /** Tick and draw; call inside the halo's translate. [own] is the halo's per-point level, the outline arrays are its points and outward normals. */
    fun frame(
        s: DrawScope, f: Float, glow: MusicGlow, px: FloatArray, py: FloatArray, ox: FloatArray, oy: FloatArray, own: FloatArray,
        cx: Float, cy: Float, dens: Float,
    ) {
        val now = System.nanoTime()
        val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.1f)
        if (last == 0L || dt >= 0.012f) { last = now; step(dt, glow, px, py, ox, oy, own, cx, cy, dens) }
        if (strokes == null || strokeDens != dens) {
            strokeDens = dens
            soft = Stroke(5f * dens, cap = StrokeCap.Round)
            strokes = Array(P) { j -> Stroke((2.0f - 1.1f * j / (P - 1)) * dens, cap = StrokeCap.Round) }
        }
        val c1 = glow.c1.value.toArgb(); val c2 = glow.c2.value.toArgb()
        val st = strokes!!
        for (i in 0 until N) {
            if (!live[i]) continue
            val u = age[i] / life[i]
            val base = peak[i] * min(1f, u / 0.12f) * (1f - u).pow(0.8f) * f // holds, then thins out like smoke
            if (base < 0.004f) continue
            val rgb = rgbMix(rgbMix(c1, c2, mix[i]), 0xFFFFFF, 0.2f) // a touch lighter than the glow: filaments read as light, not paint
            val c = cnt[i]; val o = i * P
            fun k(j: Int) = o + (head[i] - j + P) % P
            for (j in 0 until c) {
                val a = base * (1f - j / (c - 1f).coerceAtLeast(1f)).pow(1.3f)
                if (a < 0.003f) continue
                val m = k(j)
                path.rewind()
                if (j == 0) path.moveTo(xs[m], ys[m]) else { val q = k(j - 1); path.moveTo((xs[m] + xs[q]) / 2f, (ys[m] + ys[q]) / 2f) }
                if (j == c - 1) path.lineTo(xs[m], ys[m]) else { val q = k(j + 1); path.quadraticTo(xs[m], ys[m], (xs[m] + xs[q]) / 2f, (ys[m] + ys[q]) / 2f) }
                s.drawPath(path, Color(withAlpha(rgb, a * 0.22f)), style = soft!!) // a faint wide underlay: smoke, not wire
                s.drawPath(path, Color(withAlpha(rgb, a)), style = st[j])
            }
        }
    }

    private fun step(dt: Float, glow: MusicGlow, px: FloatArray, py: FloatArray, ox: FloatArray, oy: FloatArray, own: FloatArray, cx: Float, cy: Float, dens: Float) {
        clk += dt
        val l = glow.levels(); val r = glow.raw()
        val energy = (0.6f * r.loudness + 0.4f * l.bass).coerceIn(0f, 1f)
        val ok = glow.live.value > 0.9f && glow.halo.value > 0.5f // quiet when paused: live ones just finish
        val hit = glow.hit()
        if (ok) {
            spawnIn -= dt; cool -= dt
            if (spawnIn <= 0f) { spawn(px, py, ox, oy, own, cx, cy, glow.angle(), energy); spawnIn = (0.9f + 0.7f * Random.nextFloat()) / (1f + 0.8f * energy) }
            if (hit > 0.6f && lastHit <= 0.6f && cool <= 0f) {
                spawn(px, py, ox, oy, own, cx, cy, glow.angle(), energy)
                if (hit > 0.85f) spawn(px, py, ox, oy, own, cx, cy, glow.angle(), energy)
                cool = 0.6f
            }
        }
        lastHit = hit
        for (i in 0 until N) {
            if (!live[i]) continue
            age[i] += dt
            val u = age[i] / life[i]
            if (u >= 1f) { live[i] = false; continue }
            val h = i * P + head[i]
            val x = xs[h]; val y = ys[h]
            val sp = (52f + 40f * energy) * dens * (1f - u).pow(1.3f) // drag: slows as it ages
            val tw = side[i] * 0.45f * (1f - u * 3f).coerceAtLeast(0f) * sp // peels off along the edge first
            val xd = x / dens; val yd = y / dens; val sd = seed[i]
            val fx = sin(yd * 0.06f + clk * 0.8f + sd) + 0.6f * sin(xd * 0.045f - clk * 0.55f)
            val fy = cos(xd * 0.05f + clk * 0.7f + sd * 1.7f) + 0.6f * cos(yd * 0.04f + clk * 0.45f)
            val fa = 22f * dens * (0.4f + 0.6f * u) // the curl grows as it ages
            xs[h] = x + (nx[i] * sp - ny[i] * tw + fx * fa) * dt
            ys[h] = y + (ny[i] * sp + nx[i] * tw + fy * fa - 5f * dens * u) * dt
            acc[i] += dt
            if (acc[i] >= STEP) {
                acc[i] -= STEP
                val nh = (head[i] + 1) % P
                xs[i * P + nh] = xs[i * P + head[i]]; ys[i * P + nh] = ys[i * P + head[i]]
                head[i] = nh; cnt[i] = min(cnt[i] + 1, P)
            }
        }
    }

    private fun spawn(px: FloatArray, py: FloatArray, ox: FloatArray, oy: FloatArray, own: FloatArray, cx: Float, cy: Float, deg: Float, energy: Float) {
        val i = (0 until N).firstOrNull { !live[it] } ?: return
        var best = 0; var score = -1f
        repeat(4) { // the brightest of a few random points, favouring the glow's turning arc
            val c = Random.nextInt(px.size)
            val fr = ((atan2(py[c] - cy, px[c] - cx) / (2f * PI.toFloat())) + 1f) % 1f
            val sc = own[c] + 0.6f * arcAlpha(fr - deg / 360f, 0f, 1f)
            if (sc > score) { score = sc; best = c }
        }
        val o = i * P
        for (j in 0 until P) { xs[o + j] = px[best]; ys[o + j] = py[best] }
        head[i] = 0; cnt[i] = 2; live[i] = true; age[i] = 0f; acc[i] = 0f
        life[i] = 1.8f + 1.0f * Random.nextFloat()
        nx[i] = ox[best]; ny[i] = oy[best]; side[i] = if (Random.nextBoolean()) 1f else -1f
        seed[i] = Random.nextFloat() * 6.28f; mix[i] = Random.nextFloat()
        peak[i] = (0.42f + 0.14f * Random.nextFloat() + 0.12f * energy).coerceAtMost(0.66f) // visible over a busy wallpaper, still a filament
    }
}
