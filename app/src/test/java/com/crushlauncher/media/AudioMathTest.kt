package com.crushlauncher.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioMathTest {
    private fun fft(vararg binMag: Pair<Int, Int>): ByteArray {
        val b = ByteArray(1024)
        for ((k, m) in binMag) b[2 * k] = m.toByte()
        return b
    }

    @Test fun bassOnly() {
        val e = bandEnergies(fft(2 to 100, 3 to 100), 44100) // ~86 and ~130 Hz
        assertTrue(e.bass > 0.2f); assertEquals(0f, e.mid, 0f); assertEquals(0f, e.treble, 0f)
    }

    @Test fun midAndTrebleBands() {
        val mid = bandEnergies(fft(20 to 100), 44100) // ~860 Hz
        assertTrue(mid.mid > 0f); assertEquals(0f, mid.bass, 0f)
        val hi = bandEnergies(fft(200 to 100), 44100) // ~8.6 kHz
        assertTrue(hi.treble > 0f); assertEquals(0f, hi.mid, 0f)
    }

    @Test fun midSplitsAtOneKilohertz() {
        val low = bandEnergies(fft(20 to 100), 44100) // ~860 Hz
        assertTrue(low.lowMid > 0f); assertEquals(0f, low.highMid, 0f)
        val high = bandEnergies(fft(40 to 100), 44100) // ~1.7 kHz
        assertTrue(high.highMid > 0f); assertEquals(0f, high.lowMid, 0f); assertTrue(high.mid > 0f)
    }

    @Test fun tempoFallbackMovesTheMidHalvesApart() {
        val l = syntheticLevels(120, 1000)
        assertTrue(l.lowMid != l.highMid && l.lowMid in 0f..1f && l.highMid in 0f..1f)
    }

    @Test fun barBandsAreLogSpacedAndBounded() {
        assertEquals(listOf(-1, 0, 0, 1, 2, 3, 3, -1), listOf(40f, 60f, 200f, 250f, 1500f, 4000f, 13999f, 14000f).map(::barBandOf))
    }

    @Test fun eachBarGetsItsOwnBand() {
        val e = bandEnergies(fft(5 to 100, 100 to 100), 44100) // ~215 Hz and ~4.3 kHz
        assertEquals(4, e.bands.size)
        assertTrue(e.bands[0] > 0f && e.bands[3] > 0f && e.bands[1] == 0f && e.bands[2] == 0f)
        assertTrue(bandEnergies(ByteArray(1024), 44100).bands.isEmpty()) // silence carries no spectrum
    }

    @Test fun barsRiseFasterThanTheyFallAndStayBetween() {
        val up = barFollow(0f, 1f, 0.033f); val down = 1f - barFollow(1f, 0f, 0.033f)
        assertTrue(up > 0.35f && up > 2f * down)
        assertEquals(barFollow(0.4f, 1f, 0.1f), barFollow(0.4f, 1f, 5f), 0f) // a long gap is clamped
        assertTrue(barFollow(0.4f, 1f, 0.033f) in 0.4f..1f)
    }

    @Test fun silenceAndBadInput() {
        assertEquals(AudioLevels.Zero, bandEnergies(ByteArray(1024), 44100))
        assertEquals(AudioLevels.Zero, bandEnergies(ByteArray(2), 44100))
        assertEquals(AudioLevels.Zero, bandEnergies(ByteArray(1024), 0))
    }

    @Test fun loudStaysInRange() {
        val b = ByteArray(1024) { 127 }
        val e = bandEnergies(b, 44100)
        assertTrue(e.bass in 0f..1f && e.mid in 0f..1f && e.treble in 0f..1f)
    }

    @Test fun steadyFluxIsNoBeat() {
        val d = BeatDetector()
        var last = 0f
        repeat(120) { last = d.update(1f, 0.016f) }
        assertTrue(last < 0.1f)
    }

    @Test fun fluxSpikeIsABeatThenDecaysAndCoolsDown() {
        val d = BeatDetector()
        repeat(60) { d.update(0.5f, 0.016f) }
        assertEquals(1f, d.update(25f, 0.016f), 0f)
        assertTrue(d.update(25f, 0.016f) < 1f) // inside the 150 ms refractory: no new hit, just decay
        repeat(50) { d.update(0.5f, 0.016f) } // ~0.8 s
        assertTrue(d.update(0.5f, 0.016f) < 0.1f)
    }

    /** A 1024-point FFT buffer with magnitude [m] at every bin in [bins]. */
    private fun tone(bins: IntRange, m: Int) = ByteArray(1024).also { for (k in bins) it[2 * k] = m.toByte() }

    @Test fun analyzerPutsAToneInItsBandAndSilenceAtZero() {
        val a = Analyzer(1024, 44100)
        var l = AudioLevels.Zero
        repeat(30) { l = a.update(tone(20..21, 100), -20f, 0.016f) } // ~860-900 Hz
        val peak = l.spectrum.indices.maxBy { l.spectrum[it] }
        assertEquals(SPECTRUM_BANDS, l.spectrum.size)
        assertTrue("peak band $peak", peak in 7..9)
        assertTrue(l.spectrum[0] < 0.2f && l.spectrum[SPECTRUM_BANDS - 1] < 0.2f)
        val quiet = Analyzer(1024, 44100).update(ByteArray(1024), -96f, 0.016f)
        assertTrue(quiet.spectrum.all { it == 0f } && quiet.loudness == 0f)
    }

    @Test fun analyzerShowsAVolumeDrop() {
        val a = Analyzer(1024, 44100)
        var loud = AudioLevels.Zero
        repeat(60) { loud = a.update(tone(1..200, 80), -14f, 0.016f) }
        var soft = loud
        repeat(30) { soft = a.update(tone(1..200, 20), -26f, 0.016f) } // 12 dB down, half a second later
        assertTrue(soft.spectrum.average() < loud.spectrum.average() - 0.15)
        assertTrue(soft.loudness < loud.loudness - 0.2f)
    }

    @Test fun analyzerCatchesAKick() {
        val a = Analyzer(1024, 44100)
        repeat(60) { a.update(tone(1..60, 20), -20f, 0.016f) }
        assertTrue(a.update(tone(1..3, 120) .also { b -> for (k in 4..60) b[2 * k] = 20 }, -12f, 0.016f).beat > 0.9f)
    }

    @Test fun syntheticPulsesOnTheBeat() {
        val onBeat = syntheticLevels(120, 0) // 500 ms per beat
        val offBeat = syntheticLevels(120, 250)
        assertEquals(1f, onBeat.beat, 0.001f)
        assertTrue(offBeat.beat < 0.2f && offBeat.bass < onBeat.bass)
        assertEquals(onBeat.beat, syntheticLevels(120, 5000).beat, 0.001f) // periodic
    }

    /** Brightness at 30 fps after a 2 s warm-up, 10 s long, through [follow]. */
    private fun brightness(gen: (Int) -> AudioLevels): List<Float> {
        var p = AudioLevels.Zero
        val out = ArrayList<Float>()
        for (k in 0 until 360) {
            p = follow(p, gen(k), 1f / 30)
            if (k >= 60) out += ribbonBrightness(p)
        }
        return out
    }

    private fun swing(b: List<Float>) = (b.max() - b.min()) / b.average().toFloat()
    private fun worst100ms(b: List<Float>) = (3 until b.size).maxOf { Math.abs(b[it] - b[it - 3]) } / b.average().toFloat()

    @Test fun syntheticMusicSwellsGently() {
        for (bpm in listOf(90, 120, 160)) {
            val b = brightness { syntheticLevels(bpm, it * 1000L / 30) }
            assertTrue("swing $bpm: ${swing(b)}", swing(b) in 0.05f..0.15f)
            assertTrue("change $bpm: ${worst100ms(b)}", worst100ms(b) <= 0.06f)
        }
    }

    @Test fun worstCaseBurstsStayUnderTenPercent() {
        val r = java.util.Random(7)
        val b = brightness { k ->
            AudioLevels(r.nextInt(2).toFloat(), r.nextInt(2).toFloat(), r.nextInt(2).toFloat(), if ((k * 1000L / 30 / 120) % 2 == 0L) 1f else 0f)
        }
        assertTrue("change ${worst100ms(b)}", worst100ms(b) <= 0.10f)
    }

    @Test fun zeroDecaysMonotonically() {
        var p = AudioLevels(1f, 1f, 1f, 1f)
        repeat(90) {
            val n = follow(p, AudioLevels.Zero, 1f / 30)
            assertTrue(n.bass <= p.bass && n.mid <= p.mid && n.treble <= p.treble && n.beat <= p.beat)
            assertTrue(ribbonBrightness(n) <= ribbonBrightness(p))
            p = n
        }
        assertTrue(p.bass < 0.1f)
    }

    @Test fun followIsFrameRateIndependent() {
        val a = AudioLevels(0.2f, 0.9f, 0.1f, 1f)
        val t = AudioLevels(0.8f, 0.3f, 0.6f, 0f)
        val one = follow(a, t, 0.06f)
        val two = follow(follow(a, t, 0.03f), t, 0.03f)
        assertEquals(one.bass, two.bass, 1e-5f); assertEquals(one.mid, two.mid, 1e-5f)
        assertEquals(one.treble, two.treble, 1e-5f); assertEquals(one.beat, two.beat, 1e-5f)
    }

    @Test fun followGuardsDt() {
        val t = AudioLevels(1f, 1f, 1f, 1f)
        assertEquals(AudioLevels.Zero, follow(AudioLevels.Zero, t, 0f))
        assertEquals(AudioLevels.Zero, follow(AudioLevels.Zero, t, -1f))
        assertEquals(follow(AudioLevels.Zero, t, 0.1f), follow(AudioLevels.Zero, t, 60f))
    }

    @Test fun mappingsStayInRange() {
        for (l in listOf(AudioLevels.Zero, AudioLevels(1f, 1f, 1f, 1f))) {
            assertTrue(ribbonBrightness(l) in 0.5f..1f)
            assertTrue(ribbonThickness(l) in 0.2f..0.5f)
        }
    }

    @Test fun syntheticIsDeterministicAndBounded() {
        assertEquals(syntheticLevels(100, 123_456), syntheticLevels(100, 123_456))
        for (bpm in listOf(0, 40, 110, 240, 999)) for (p in listOf(0L, 1L, 777L, 3_600_000L)) {
            val l = syntheticLevels(bpm, p)
            assertTrue(l.bass in 0f..1f && l.mid in 0f..1f && l.treble in 0f..1f && l.beat in 0f..1f)
        }
    }
}
