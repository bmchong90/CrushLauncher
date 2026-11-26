package com.crushlauncher.media

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** All values 0..1. [beat] spikes to 1 on a beat and decays. */
data class AudioLevels(
    val bass: Float = 0f, val mid: Float = 0f, val treble: Float = 0f, val beat: Float = 0f,
    /** [mid] split at 1 kHz (the Visualizer is mono, so the bottom glow's sides use bands, not channels). */
    val lowMid: Float = mid, val highMid: Float = mid,
    /** [BAR_BANDS] log-spaced band levels for the equalizer bars; empty unless they come from real capture. */
    val bands: List<Float> = emptyList(),
    /** [SPECTRUM_BANDS] log-spaced levels (40 Hz - 16 kHz, low to high) from real capture, against a slow auto-gain; else empty. */
    val spectrum: List<Float> = emptyList(),
    /** How loud the output really is (0 silent .. 1 loud), from its RMS: follows the volume and the quiet passages. */
    val loudness: Float = 0f,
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

/**
 * Onsets from spectral flux (how many dB the low bands rose since the last frame) against the flux's own running mean and
 * spread, the usual adaptive threshold; at most one hit per 150 ms. Returns a 0..1 envelope that falls back in ~150 ms.
 */
class BeatDetector {
    private var mean = 0f
    private var spread = 0f
    private var since = 1f
    private var env = 0f

    fun update(flux: Float, dtSec: Float): Float {
        val d = dtSec.coerceIn(0f, 0.1f)
        since += d
        val hit = since > 0.15f && flux > 1.5f * mean + 0.5f * sqrt(spread) + 2f
        val a = 1f - exp(-d / 1f) // ~1 s memory
        val diff = flux - mean
        mean += a * diff
        spread = (1f - a) * (spread + a * diff * diff)
        if (hit) { env = 1f; since = 0f } else env *= exp(-d / 0.15f)
        return env
    }
}

const val SPECTRUM_BANDS = 16
private const val SPEC_LO = 40f
private const val SPEC_HI = 16000f
private const val RANGE_DB = 40f // a band this far under the reference reads as 0
private const val REF_MIN_DB = 14f // the reference never sinks below this, so near-silence is never gained up to full
private const val BEAT_BANDS = 5 // ~40-180 Hz, where the kick lives

/**
 * Turns successive `Visualizer.getFft` buffers into [AudioLevels] the way music analysers do: log-spaced bands in dB with a
 * +3 dB/octave tilt (a mix falls off towards the highs; this makes a typical one read level), shown against a reference that
 * rises at once and sinks over ~12 s (auto-gain that keeps a quiet song lively without hiding a drop in volume), plus the real
 * [AudioLevels.loudness] from the measured RMS and spectral-flux beats. Unsmoothed: each consumer eases at its own speed.
 */
class Analyzer(n: Int, private val rateHz: Int) {
    private val k0 = IntArray(SPECTRUM_BANDS)
    private val k1 = IntArray(SPECTRUM_BANDS)
    private val tilt = FloatArray(SPECTRUM_BANDS)
    private val db = FloatArray(SPECTRUM_BANDS)
    private val prev = FloatArray(SPECTRUM_BANDS)
    private var ref = REF_MIN_DB
    private var primed = false // no previous frame yet: the first one has nothing to rise from, so it is never a beat
    private var loud = 0f
    private val beats = BeatDetector()

    init {
        val half = (n / 2).coerceAtLeast(2)
        val binHz = rateHz.coerceAtLeast(1).toFloat() / n.coerceAtLeast(4)
        for (i in 0 until SPECTRUM_BANDS) {
            val lo = SPEC_LO * (SPEC_HI / SPEC_LO).pow(i / SPECTRUM_BANDS.toFloat())
            val hi = SPEC_LO * (SPEC_HI / SPEC_LO).pow((i + 1) / SPECTRUM_BANDS.toFloat())
            k0[i] = (lo / binHz).roundToInt().coerceIn(1, half - 1) // at 1024 points the lowest bands share a bin
            k1[i] = (hi / binHz).roundToInt().coerceIn(k0[i] + 1, half)
            tilt[i] = 3f * log2(sqrt(lo * hi) / 1000f)
        }
    }

    /** [rmsDb] is the output's RMS in dBFS, or null where the platform can't measure it (loudness then holds at 0.8). */
    fun update(fft: ByteArray, rmsDb: Float?, dtSec: Float): AudioLevels {
        val base = bandEnergies(fft, rateHz)
        val d = dtSec.coerceIn(0f, 0.1f)
        var top = -100f
        for (i in 0 until SPECTRUM_BANDS) {
            var p = 0f
            for (k in k0[i] until k1[i]) {
                if (2 * k + 1 >= fft.size) break
                val re = fft[2 * k].toFloat(); val im = fft[2 * k + 1].toFloat()
                p += re * re + im * im
            }
            db[i] = 10f * log10(p / (k1[i] - k0[i]) + 1e-4f) + tilt[i]
            top = max(top, db[i])
        }
        val target = max(top, REF_MIN_DB)
        ref += (target - ref) * (1f - exp(-d / (if (target > ref) 0.05f else 12f)))
        var flux = 0f
        if (primed) for (i in 0 until BEAT_BANDS) flux += max(0f, db[i] - prev[i])
        primed = true
        db.copyInto(prev)
        val spectrum = List(SPECTRUM_BANDS) { ((db[it] - (ref - RANGE_DB)) / RANGE_DB).coerceIn(0f, 1f) }
        // -50 dBFS RMS (barely audible) up to -12 dBFS (a loud master at full volume).
        val want = rmsDb?.let { ((it + 50f) / 38f).coerceIn(0f, 1f) } ?: 0.8f
        loud += (want - loud) * (1f - exp(-d / (if (want > loud) 0.05f else 0.3f)))
        return base.copy(beat = beats.update(flux, d), spectrum = spectrum, loudness = loud)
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
        (mid + 0.2f * slow).coerceIn(0f, 1f), (mid - 0.2f * slow).coerceIn(0f, 1f), loudness = 0.75f, // no capture, so no real loudness
    )
}
