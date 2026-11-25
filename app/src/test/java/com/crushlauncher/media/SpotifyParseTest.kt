package com.crushlauncher.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyParseTest {
    private val track = """
        {"is_playing":true,"progress_ms":42000,"device":{"name":"Living room TV"},
         "item":{"type":"track","id":"t1","name":"Song","duration_ms":200000,
           "artists":[{"name":"A"},{"name":"B"}],
           "album":{"name":"Album","images":[{"url":"big","width":640},{"url":"mid","width":300},{"url":"small","width":64}]},
           "external_ids":{"isrc":"GBUM71029604"}}}"""

    @Test fun playing() {
        val s = parsePlayer(track, 1000)!!
        assertEquals("t1", s.trackId); assertEquals("Song", s.title); assertEquals("A, B", s.artists)
        assertEquals("Album", s.album); assertEquals("mid", s.artUrl); assertEquals(200000, s.durationMs)
        assertEquals(42000, s.positionMs); assertTrue(s.isPlaying); assertEquals("Living room TV", s.deviceName)
        assertEquals("GBUM71029604", s.isrc); assertEquals(1000, s.receivedAt)
    }

    @Test fun paused() {
        assertFalse(parsePlayer(track.replace("\"is_playing\":true", "\"is_playing\":false"), 0)!!.isPlaying)
    }

    @Test fun emptyAndGarbageBodies() {
        assertNull(parsePlayer("", 0)); assertNull(parsePlayer("not json", 0)); assertNull(parsePlayer("""{"is_playing":true,"item":null}""", 0))
    }

    @Test fun episode() {
        val s = parsePlayer(
            """{"is_playing":true,"progress_ms":5,"item":{"type":"episode","id":"e1","name":"Ep","duration_ms":99,
               "images":[{"url":"epimg","width":300}],"show":{"name":"Show","publisher":"Pub"}}}""", 0,
        )!!
        assertTrue(s.isEpisode); assertEquals("Pub", s.artists); assertEquals("Show", s.album); assertEquals("epimg", s.artUrl)
        assertNull(s.isrc)
    }

    @Test fun missingFieldsDoNotCrash() {
        val s = parsePlayer("""{"item":{"name":"Only a name"}}""", 0)!!
        assertEquals("Only a name", s.title); assertEquals("", s.artists); assertNull(s.artUrl)
        assertEquals(0, s.durationMs); assertFalse(s.isPlaying); assertNull(s.deviceName)
    }

    @Test fun isrcFromTrackBody() {
        assertEquals("X", parseIsrc("""{"external_ids":{"isrc":"X"}}""")); assertEquals("", parseIsrc("{}"))
    }

    @Test fun playlistsSkipNullEntries() {
        val p = parsePlaylists("""{"items":[null,{"uri":"spotify:playlist:1","name":"Mix","images":[{"url":"i","width":640}]},{"name":"no uri"}]}""")
        assertEquals(listOf(PickerItem("spotify:playlist:1", "Mix", "i")), p)
        assertTrue(parsePlaylists("{}").isEmpty())
    }

    @Test fun recentContexts() {
        val pl = listOf(PickerItem("spotify:playlist:p", "My list", null))
        val body = """{"items":[
          {"track":{"artists":[{"name":"Art"}],"album":{"name":"Alb","images":[{"url":"a","width":300}]}},"context":{"type":"album","uri":"spotify:album:1"}},
          {"track":{"artists":[{"name":"Art"}],"album":{"name":"Alb","images":[]}},"context":{"type":"album","uri":"spotify:album:1"}},
          {"track":{"artists":[{"name":"Solo"}],"album":{"name":"X","images":[]}},"context":{"type":"artist","uri":"spotify:artist:2"}},
          {"track":{"artists":[],"album":{"name":"Y"}},"context":{"type":"playlist","uri":"spotify:playlist:p"}},
          {"track":{"artists":[],"album":{"name":"Z"}},"context":{"type":"playlist","uri":"spotify:playlist:unknown"}},
          {"track":{"artists":[],"album":{"name":"Z"}},"context":null}]}"""
        assertEquals(listOf("spotify:album:1", "spotify:artist:2", "spotify:playlist:p"), parseRecentContexts(body, pl).map { it.uri })
        assertEquals("Solo", parseRecentContexts(body, pl)[1].name)
        val recent = listOf(PickerItem("spotify:album:1", "Alb", null), PickerItem("spotify:playlist:p", "My list", null))
        assertEquals(listOf("spotify:album:1", "spotify:playlist:p"), mergePicker(recent, pl).map { it.uri }) // recents first, no duplicates
    }

    @Test fun devices() {
        val d = parseDevices("""{"devices":[{"id":"1","name":"Phone","type":"Smartphone","is_active":false},{"id":null,"name":"Restricted","type":"TV"},{"id":"2","name":"SHIELD Android TV","type":"TV","is_active":true}]}""")
        assertEquals(listOf("1", "2"), d.map { it.id }); assertTrue(d[1].isActive)
    }

    private val phone = Device("1", "Phone", "Smartphone", false)
    private val tv = Device("2", "Some TV", "TV", false)
    private val shield = Device("3", "SHIELD Android TV", "Computer", false)

    @Test fun deviceChoicePrefersActive() {
        assertEquals("1", chooseDevice(listOf(shield, phone.copy(isActive = true)), listOf("SHIELD Android TV"))!!.id)
    }

    @Test fun deviceChoiceThenNameThenTv() {
        assertEquals("3", chooseDevice(listOf(phone, tv, shield), listOf("shield android tv"))!!.id)
        assertEquals("2", chooseDevice(listOf(phone, tv), listOf("SHIELD Android TV"))!!.id)
        assertNull(chooseDevice(listOf(phone), listOf("SHIELD Android TV")))
        assertNull(chooseDevice(emptyList(), listOf("x")))
        assertNull(chooseDevice(listOf(Device("9", "", "Computer", false)), listOf("")))
    }

    @Test fun tokenResponse() {
        val t = parseTokenResponse("""{"access_token":"a","token_type":"Bearer","expires_in":3600,"refresh_token":"r"}""", 1_000)!!
        assertEquals("a", t.access); assertEquals("r", t.refresh); assertEquals(1_000 + 3540_000L, t.expiresAt)
        assertNull(parseTokenResponse("""{"error":"invalid_grant"}""", 0)); assertNull(parseTokenResponse("", 0))
        assertNull(parseTokenResponse("""{"access_token":"a","expires_in":3600}""", 0)!!.refresh)
        assertEquals(0, parseTokenResponse("""{"access_token":"a","expires_in":10}""", 0)!!.expiresAt)
    }

    @Test fun expiry() {
        assertTrue(isFresh(2000, 1999)); assertFalse(isFresh(2000, 2000)); assertFalse(isFresh(0, 5))
    }

    @Test fun handoffValidation() {
        val id = "a".repeat(32)
        val rt = "A1_-".repeat(30)
        assertTrue(validHandoff(id, rt))
        assertFalse(validHandoff(null, rt)); assertFalse(validHandoff(id, null))
        assertFalse(validHandoff("", rt)); assertFalse(validHandoff(id, ""))
        assertFalse(validHandoff("short", rt)); assertFalse(validHandoff(id, "tooshort"))
        assertFalse(validHandoff("$id; rm", rt)); assertFalse(validHandoff(id, "$rt rm -rf"))
        assertFalse(validHandoff(id, "x".repeat(601)))
    }

    @Test fun deezerBpm() {
        assertEquals(120, parseBpm("""{"id":1,"bpm":120.0}"""))
        assertEquals(122, parseBpm("""{"bpm":121.6}"""))
        assertNull(parseBpm("""{"bpm":0}""")); assertNull(parseBpm("""{"error":{"type":"DataException"}}""")); assertNull(parseBpm("x"))
        assertEquals(110, tempoOrDefault(null)); assertEquals(110, tempoOrDefault(5)); assertEquals(128, tempoOrDefault(128))
    }

    @Test fun positionInterpolation() {
        val s = parsePlayer(track, 1000)!!
        assertEquals(44500, positionNow(s, 3500))
        assertEquals(42000, positionNow(s.copy(isPlaying = false), 9999))
        assertEquals(200000, positionNow(s, 10_000_000))
        assertEquals(42000, positionNow(s, 0)) // clock going backwards never rewinds
        assertEquals("3:05", formatTime(185_000)); assertEquals("0:00", formatTime(-5))
    }

    @Test fun palette() {
        val w = 4; val h = 4
        val px = IntArray(w * h) { i -> if (i % w < 2) 0xFF400000.toInt() else 0xFF000040.toInt() }
        val p = paletteOf(px, w, h)
        assertEquals(4, p.size)
        assertTrue(((p[0] shr 16) and 0xFF) > 200 && (p[0] and 0xFF) == 0) // dark red lifted to bright red
        assertTrue((p[1] and 0xFF) > 200)
        assertTrue(paletteOf(IntArray(16), 4, 4).isEmpty()) // transparent
        assertTrue(paletteOf(IntArray(3), 4, 4).isEmpty())
        assertNotNull(p)
    }
}
