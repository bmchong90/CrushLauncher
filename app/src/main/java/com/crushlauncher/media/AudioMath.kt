package com.crushlauncher.media

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** All values 0..1. [beat] spikes to 1 on a beat and decays. */
data class AudioLevels(
    val bass: Float = 0f, val mid: Float = 0f, val treble: Float = 0f, val beat: Float = 0f,
    /** [mid] split at 1 kHz (the Visualizer is mono, so the bottom glow's sides use bands, not channels). */
    val lowMid: Float = mid, val highMid: Float = mid,
    /** [BAR_BANDS] log-spaced band levels for the equalizer bars; empty unless they come from real capture. */
    val bands: List<Float> = emptyList(),
) {
    companion object { val Zero = AudioLevels() }
}

const val BAR_BANDS = 4
private val BAR_EDGES = floatArrayOf(60f, 250f, 1000f, 4000f, 14000f)

/** Which equalizer bar (0 = lowest) a frequency feeds, or -1 outside 60 Hz - 14 kHz. */
fun barBandOf(freqHz: Float): Int {
    for (i in 0 until BAR_BANDS) if (freqHz >= BAR_EDGES[i] && freqHz < BAR_EDGES[i + 1]) return i
    return -1
}

/** One equalizer bar's smoothing: about 60 ms to rise, 180 ms to fall, frame-rate independent. */
fun barFollow(prev: Float, target: Float, dtSec: Float): Float =
    prev + (target - prev) * (1f - exp(-dtSec.coerceIn(0f, 0.1f) / (if (target > prev) 0.06f else 0.18f)))

/**
 * Band energies of a `Visualizer.getFft` buffer: byte 0/1 are DC and Nyquist, then (re, im) pairs for bins
 * 1 until n/2, bin k sitting at k * rate / n Hz. Bands: bass < 250 Hz, mid < 4 kHz, treble above. [beat] is 0.
 */
fun bandEnergies(fft: ByteArray, sampleRateHz: Int): AudioLevels {
    val n = fft.size
    if (n < 8 || sampleRateHz <= 0) return AudioLevels.Zero
    val binHz = sampleRateHz.toFloat() / n
    var bs = 0f; var ms = 0f; var ts = 0f
    var bc = 0; var mc = 0; var tc = 0
    var lms = 0f; var hms = 0f; var lmc = 0; var hmc = 0
    val barSum = FloatArray(BAR_BANDS); val barCount = IntArray(BAR_BANDS)
    for (k in 1 until n / 2) {
        val re = fft[2 * k].toInt()
        val im = fft[2 * k + 1].toInt()
        val mag = sqrt((re * re + im * im).toFloat())
        val f = k * binHz
        val bar = barBandOf(f)
        if (bar >= 0) { barSum[bar] += mag; barCount[bar]++ }
        if (f < 250f) { bs += mag; bc++ } else if (f < 4000f) { ms += mag; mc++; if (f < 1000f) { lms += mag; lmc++ } else { hms += mag; hmc++ } } else { ts += mag; tc++ }
    }
    // sqrt compresses the huge dynamic range so quiet passages still move.
    fun norm(sum: Float, count: Int) = if (count == 0) 0f else sqrt(sum / count / 48f).coerceIn(0f, 1f)
    val bands = List(BAR_BANDS) { norm(barSum[it], barCount[it]) }
    return AudioLevels(norm(bs, bc), norm(ms, mc), norm(ts, tc), 0f, norm(lms, lmc), norm(hms, hmc), if (bands.any { it > 0f }) bands else emptyList())
}

/** Fast attack, slow release. */
// Per 16 ms capture frame; the same rise and fall per second as 0.6 / 0.15 at the original 40 ms frames.
fun smooth(prev: Float, next: Float) = prev + (next - prev) * (if (next > prev) 0.31f else 0.063f)

/**
 * Eases [prev] toward [target] for the draw side: exponential and frame-rate independent, slow attack and slower
 * release, so beats swell instead of flash and a drop to Zero fades. [dtSec] is clamped (first frame, long gaps).
 */
fun follow(prev: AudioLevels, target: AudioLevels, dtSec: Float): AudioLevels {
    val dt = dtSec.coerceIn(0f, 0.1f)
    fun ease(p: Float, t: Float, attack: Float, release: Float) = p + (t - p) * (1f - exp(-dt / (if (t > p) attack else release)))
    return AudioLevels(
        ease(prev.bass, target.bass, 0.4f, 1.2f), ease(prev.mid, target.mid, 0.4f, 1.2f),
        ease(prev.treble, target.treble, 0.4f, 1.2f), ease(prev.beat, target.beat, 0.5f, 1.0f),
        ease(prev.lowMid, target.lowMid, 0.4f, 1.2f), ease(prev.highMid, target.highMid, 0.4f, 1.2f),
    )
}

/** Steady base with a gentle swell; use on eased levels. */
fun ribbonBrightness(l: AudioLevels) = (0.6f + 0.15f * l.mid + 0.4f * l.beat).coerceAtMost(1f)

fun ribbonThickness(l: AudioLevels) = 0.24f + 0.14f * l.bass + 0.06f * l.beat

/** Bass against its own short moving average; call once per frame (~25 per second). */
class BeatDetector(private val window: Int = 60) { // ~1 s of 16 ms frames
    private val hist = FloatArray(window)
    private var i = 0
    private var filled = 0
    private var sum = 0f
    private var cooldown = 0
    private var env = 0f

    fun update(bass: Float): Float {
        val avg = if (filled == 0) bass else sum / filled
        val hit = cooldown == 0 && filled >= 4 && bass > avg * 1.35f + 0.04f
        sum += bass - hist[i]
        hist[i] = bass
        i = (i + 1) % window
        if (filled < window) filled++
        if (cooldown > 0) cooldown--
        if (hit) { env = 1f; cooldown = 16 } else env *= 0.942f // ~250 ms between hits, the same decay per second as before
        return env
    }
}

/** Pulse at [bpm]; depends only on the position, so it stays in step across pauses and seeks. */
fun syntheticLevels(bpm: Int, positionMs: Long): AudioLevels {
    val beatMs = 60000.0 / bpm.coerceIn(40, 240)
    val phase = ((positionMs % beatMs) / beatMs).toFloat()
    val beat = exp(-5f * phase)
    val bass = 0.25f + 0.65f * beat
    val mid = 0.4f + 0.25f * sin(2 * PI * positionMs / (beatMs * 2)).toFloat()
    val treble = 0.3f + 0.2f * sin(2 * PI * positionMs / (beatMs / 2)).toFloat()
    // The tempo fallback has no spectrum: the two mid halves just breathe against each other so the sides still move, gently.
    val slow = sin(2 * PI * positionMs / (beatMs * 8)).toFloat()
    return AudioLevels(
        bass.coerceIn(0f, 1f), mid.coerceIn(0f, 1f), treble.coerceIn(0f, 1f), beat.coerceIn(0f, 1f),
        (mid + 0.2f * slow).coerceIn(0f, 1f), (mid - 0.2f * slow).coerceIn(0f, 1f),
    )
}
