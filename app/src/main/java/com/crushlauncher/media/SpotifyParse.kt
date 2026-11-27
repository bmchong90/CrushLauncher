package com.crushlauncher.media

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

// Pure parsing and decision logic; no android.* here so it is unit testable.

private fun JsonElement?.obj() = this as? JsonObject
private fun JsonElement?.arr() = this as? JsonArray
private fun JsonElement?.str() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonElement?.long() = (this as? JsonPrimitive)?.longOrNull
private fun JsonElement?.bool() = (this as? JsonPrimitive)?.booleanOrNull
private fun parse(body: String) = runCatching { Json.parseToJsonElement(body) }.getOrNull()

data class NowPlayingState(
    val trackId: String,
    val title: String,
    val artists: String,
    val album: String,
    val artUrl: String?,
    val durationMs: Long,
    val positionMs: Long,
    val isPlaying: Boolean,
    val deviceName: String?,
    /** null = not looked up yet, "" = looked up and the track has none. */
    val isrc: String?,
    val isEpisode: Boolean = false,
    val receivedAt: Long = 0L,
)

data class PickerItem(val uri: String, val name: String, val imageUrl: String?)
data class Device(val id: String, val name: String, val type: String, val isActive: Boolean)
data class Tokens(val access: String, val refresh: String?, val expiresAt: Long)

/** Smallest image at least 300 px wide, else the largest one. */
internal fun pickImage(images: JsonArray?): String? {
    val list = images?.mapNotNull { it.obj() }?.mapNotNull { o -> o["url"].str()?.let { it to (o["width"].long() ?: 0L) } }
        ?: return null
    return (list.filter { it.second >= 300 }.minByOrNull { it.second } ?: list.maxByOrNull { it.second })?.first
}

/** Body of GET /v1/me/player; null for an empty body (204), an ad, or anything without an item. */
fun parsePlayer(body: String, now: Long): NowPlayingState? {
    if (body.isBlank()) return null
    val root = parse(body).obj() ?: return null
    val item = root["item"].obj() ?: return null
    val title = item["name"].str() ?: return null
    val isEpisode = item["type"].str() == "episode"
    val (artists, album, art) = if (isEpisode) {
        val show = item["show"].obj()
        Triple(
            show?.get("publisher").str() ?: show?.get("name").str() ?: "",
            show?.get("name").str() ?: "",
            pickImage(item["images"].arr()) ?: pickImage(show?.get("images").arr()),
        )
    } else {
        val alb = item["album"].obj()
        Triple(
            item["artists"].arr()?.mapNotNull { it.obj()?.get("name").str() }?.joinToString(", ") ?: "",
            alb?.get("name").str() ?: "",
            pickImage(alb?.get("images").arr()),
        )
    }
    return NowPlayingState(
        trackId = item["id"].str() ?: item["uri"].str() ?: title,
        title = title,
        artists = artists,
        album = album,
        artUrl = art,
        durationMs = item["duration_ms"].long() ?: 0L,
        positionMs = root["progress_ms"].long() ?: 0L,
        isPlaying = root["is_playing"].bool() ?: false,
        deviceName = root["device"].obj()?.get("name").str(),
        isrc = item["external_ids"].obj()?.get("isrc").str(),
        isEpisode = isEpisode,
        receivedAt = now,
    )
}

/** ISRC from a GET /v1/tracks/{id} body, or "" when the track has none. */
fun parseIsrc(body: String): String = parse(body).obj()?.get("external_ids").obj()?.get("isrc").str() ?: ""

fun parseDisplayName(body: String): String? = parse(body).obj()?.get("display_name").str()?.takeIf { it.isNotBlank() }

fun parsePlaylists(body: String): List<PickerItem> =
    parse(body).obj()?.get("items").arr().orEmpty().mapNotNull { e ->
        val o = e.obj() ?: return@mapNotNull null // the API can return null entries
        PickerItem(o["uri"].str() ?: return@mapNotNull null, o["name"].str() ?: return@mapNotNull null, pickImage(o["images"].arr()))
    }

/** Albums and artists the user played recently, newest first; playlists only when [playlists] knows their name. */
fun parseRecentContexts(body: String, playlists: List<PickerItem>): List<PickerItem> =
    parse(body).obj()?.get("items").arr().orEmpty().mapNotNull { e ->
        val o = e.obj() ?: return@mapNotNull null
        val ctx = o["context"].obj() ?: return@mapNotNull null
        val uri = ctx["uri"].str() ?: return@mapNotNull null
        val track = o["track"].obj()
        val album = track?.get("album").obj()
        val art = pickImage(album?.get("images").arr())
        when (ctx["type"].str()) {
            "album" -> album?.get("name").str()?.let { PickerItem(uri, it, art) }
            "artist" -> track?.get("artists").arr()?.firstOrNull().obj()?.get("name").str()?.let { PickerItem(uri, it, art) }
            "playlist" -> playlists.firstOrNull { it.uri == uri }
            else -> null
        }
    }.distinctBy { it.uri }

fun mergePicker(recent: List<PickerItem>, playlists: List<PickerItem>) = (recent + playlists).distinctBy { it.uri }

fun parseDevices(body: String): List<Device> =
    parse(body).obj()?.get("devices").arr().orEmpty().mapNotNull { e ->
        val o = e.obj() ?: return@mapNotNull null
        // Restricted devices come without an id and cannot be targeted.
        Device(
            o["id"].str() ?: return@mapNotNull null,
            o["name"].str() ?: "",
            o["type"].str() ?: "",
            o["is_active"].bool() ?: false,
        )
    }

internal fun nameMatches(a: String, b: String): Boolean {
    val x = a.trim().lowercase()
    val y = b.trim().lowercase()
    return x.length >= 3 && y.length >= 3 && (x.contains(y) || y.contains(x))
}

/** Active device, else one named like this device ([hints]), else any TV; null means "launch the Spotify app". */
fun chooseDevice(devices: List<Device>, hints: List<String>): Device? =
    devices.firstOrNull { it.isActive }
        ?: devices.firstOrNull { d -> hints.any { nameMatches(d.name, it) } }
        ?: devices.firstOrNull { it.type.equals("TV", ignoreCase = true) }

/** Token endpoint response; [Tokens.expiresAt] is shortened by a minute so a token is never used at its edge. */
fun parseTokenResponse(body: String, now: Long): Tokens? {
    val o = parse(body).obj() ?: return null
    val access = o["access_token"].str()?.takeIf { it.isNotBlank() } ?: return null
    val seconds = o["expires_in"].long() ?: 3600L
    return Tokens(access, o["refresh_token"].str()?.takeIf { it.isNotBlank() }, now + (seconds - 60).coerceAtLeast(0) * 1000)
}

fun isFresh(expiresAt: Long, now: Long) = now < expiresAt

private val CLIENT_ID = Regex("[A-Za-z0-9]{16,64}")
private val REFRESH_TOKEN = Regex("[A-Za-z0-9_.~+/=-]{20,600}")

/** Checks what the ADB handoff delivered before anything is stored. */
fun validHandoff(clientId: String?, refreshToken: String?) =
    clientId != null && refreshToken != null && CLIENT_ID.matches(clientId) && REFRESH_TOKEN.matches(refreshToken)

/** Deezer `bpm` (may be fractional); null when absent, zero or an error body. */
fun parseBpm(body: String): Int? =
    (parse(body).obj()?.get("bpm") as? JsonPrimitive)?.doubleOrNull?.takeIf { it > 0 }?.let { Math.round(it).toInt() }

fun tempoOrDefault(bpm: Int?): Int = bpm?.takeIf { it in 40..240 } ?: 110

/** Local interpolation between polls. */
fun positionNow(s: NowPlayingState, now: Long): Long {
    if (!s.isPlaying) return s.positionMs
    val p = s.positionMs + (now - s.receivedAt).coerceAtLeast(0)
    return if (s.durationMs > 0) p.coerceAtMost(s.durationMs) else p
}

fun formatTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

/** Four quadrant averages of an ARGB [w] x [h] image, each lifted so it is bright enough to glow on black. */
fun paletteOf(pixels: IntArray, w: Int, h: Int): List<Int> {
    if (w <= 0 || h <= 0 || pixels.size < w * h) return emptyList()
    val sum = LongArray(12)
    val n = IntArray(4)
    for (y in 0 until h) for (x in 0 until w) {
        val p = pixels[y * w + x]
        if ((p ushr 24) < 32) continue
        val q = (if (y * 2 >= h) 2 else 0) + (if (x * 2 >= w) 1 else 0)
        sum[q * 3] += (p shr 16) and 0xFF; sum[q * 3 + 1] += (p shr 8) and 0xFF; sum[q * 3 + 2] += p and 0xFF
        n[q]++
    }
    return (0 until 4).mapNotNull { q ->
        if (n[q] == 0) return@mapNotNull null
        val c = IntArray(3) { (sum[q * 3 + it] / n[q]).toInt() }
        val max = c.max()
        if (max < 24) return@mapNotNull null // near black: nothing to glow
        val k = 210f / max
        (0xFF shl 24) or (minOf(255, (c[0] * k).toInt()) shl 16) or (minOf(255, (c[1] * k).toInt()) shl 8) or minOf(255, (c[2] * k).toInt())
    }
}

