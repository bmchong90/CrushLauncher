package com.crushlauncher.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceMediaTest {
    private fun c(pkg: String, title: Boolean = true, playing: Boolean = false) = Cand(pkg, title, playing)

    @Test fun playingSessionWins() = assertEquals(1, pickSession(listOf(c("a"), c("b", playing = true)), "me"))
    @Test fun nonePlayingTakesTheFirst() = assertEquals(0, pickSession(listOf(c("a"), c("b")), "me"))
    @Test fun skipsOwnPackageAndUntitled() {
        assertEquals(2, pickSession(listOf(c("me", playing = true), c("a", title = false, playing = true), c("b")), "me"))
        assertNull(pickSession(listOf(c("me"), c("a", title = false)), "me"))
        assertNull(pickSession(emptyList(), "me"))
    }

    @Test fun positionAdvancesWithSpeedWhilePlaying() {
        assertEquals(12_000, devicePosition(10_000, 1f, 1_000, 3_000, true, 100_000))
        assertEquals(14_000, devicePosition(10_000, 2f, 1_000, 3_000, true, 100_000))
    }

    @Test fun positionStaysWhenPausedUnknownOrPastTheEnd() {
        assertEquals(10_000, devicePosition(10_000, 1f, 1_000, 9_000, false, 100_000))
        assertEquals(0, devicePosition(-1, 1f, 1_000, 3_000, true, 100_000))
        assertEquals(100_000, devicePosition(99_000, 1f, 1_000, 9_000, true, 100_000))
        assertEquals(15_000, devicePosition(10_000, 1f, 1_000, 6_000, true, 0)) // unknown duration: no cap
    }

    @Test fun firstArtSkipsBlank() {
        assertEquals("b", firstArt(null, " ", "b", "c"))
        assertNull(firstArt(null, ""))
    }

    @Test fun stateMapping() {
        val s = deviceState(" Song ", "Band", null, "u", -1, 500, true, "Tube", 77)!!
        assertEquals("Song", s.title); assertEquals("Band", s.artists); assertEquals("", s.album)
        assertEquals(0, s.durationMs); assertEquals(500, s.positionMs); assertEquals(77, s.receivedAt)
        assertNull(s.isrc); assertEquals("Tube", s.deviceName); assertTrue(s.isPlaying)
        assertEquals(s.trackId, deviceState("Song", "Band", "x", null, 1, 0, false, null, 0)!!.trackId)
        assertNotEquals(s.trackId, deviceState("Song", "Other", null, null, 1, 0, false, null, 0)!!.trackId)
        assertNull(deviceState("  ", "Band", null, null, 1, 0, true, null, 0))
        assertNull(deviceState(null, null, null, null, 1, 0, true, null, 0))
    }

    @Test fun updatesOnlyOnRealChange() {
        val a = deviceState("S", "A", null, null, 200_000, 10_000, true, null, 1_000)!!
        val steady = a.copy(positionMs = 11_000, receivedAt = 2_000) // exactly where playback should be
        assertFalse(needsUpdate(a, steady, 2_000))
        assertTrue(needsUpdate(a, steady.copy(positionMs = 60_000), 2_000)) // seek
        assertTrue(needsUpdate(a, steady.copy(isPlaying = false), 2_000))
        assertTrue(needsUpdate(a, steady.copy(artUrl = "x"), 2_000))
        assertTrue(needsUpdate(null, a, 0))
        assertTrue(needsUpdate(a, null, 0))
        assertFalse(needsUpdate(null, null, 0))
    }

    @Test fun sourceDefaultsFollowSpotifyLink() {
        assertEquals(MusicSource.Spotify, sourceOf("-", true))
        assertEquals(MusicSource.Device, sourceOf("-", false))
        assertEquals(MusicSource.Off, sourceOf("", true)) // an explicit None sticks
        assertEquals(MusicSource.Device, sourceOf("device", false))
        assertEquals(MusicSource.Off, sourceOf("junk", true))
    }
}
