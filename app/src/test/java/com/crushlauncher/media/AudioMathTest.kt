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

    @Test fun smoothingRisesFasterThanItFalls() {
        assertTrue(smooth(0f, 1f) > 1f - smooth(1f, 0f))
    }

    @Test fun steadyBassIsNoBeat() {
        val d = BeatDetector()
        var last = 0f
        repeat(40) { last = d.update(0.3f) }
        assertTrue(last < 0.1f)
    }

    @Test fun spikeIsABeatThenDecaysAndCoolsDown() {
        val d = BeatDetector()
        repeat(30) { d.update(0.2f) }
        assertEquals(1f, d.update(0.9f), 0f)
        val after = d.update(0.9f) // inside the cooldown: no new spike, just decay
        assertTrue(after < 1f)
        repeat(20) { d.update(0.2f) }
        assertTrue(d.update(0.2f) < 0.1f)
    }

    @Test fun syntheticPulsesOnTheBeat() {
        val onBeat = syntheticLevels(120, 0) // 500 ms per beat
        val offBeat = syntheticLevels(120, 250)
        assertEquals(1f, onBeat.beat, 0.001f)
        assertTrue(offBeat.beat < 0.2f && offBeat.bass < onBeat.bass)
        assertEquals(onBeat.beat, syntheticLevels(120, 5000).beat, 0.001f) // periodic
    }

    @Test fun syntheticIsDeterministicAndBounded() {
        assertEquals(syntheticLevels(100, 123_456), syntheticLevels(100, 123_456))
        for (bpm in listOf(0, 40, 110, 240, 999)) for (p in listOf(0L, 1L, 777L, 3_600_000L)) {
            val l = syntheticLevels(bpm, p)
            assertTrue(l.bass in 0f..1f && l.mid in 0f..1f && l.treble in 0f..1f && l.beat in 0f..1f)
        }
    }
}
