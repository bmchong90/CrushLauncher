package com.crushlauncher.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import coil.compose.AsyncImage

class WallpaperPreset(val id: String, val name: String, val colors: List<Color>)

val WallpaperPresets = listOf(
    WallpaperPreset("midnight", "Midnight", listOf(Color(0xFF0E0E12), Color(0xFF1C2340))),
    WallpaperPreset("dusk", "Dusk", listOf(Color(0xFF14101E), Color(0xFF4A2545))),
    WallpaperPreset("ocean", "Ocean", listOf(Color(0xFF07131C), Color(0xFF0F4C5C))),
    WallpaperPreset("forest", "Forest", listOf(Color(0xFF0A140F), Color(0xFF1F4D36))),
    WallpaperPreset("ember", "Ember", listOf(Color(0xFF160B0B), Color(0xFF5A2A1C))),
    WallpaperPreset("slate", "Slate", listOf(Color(0xFF101114), Color(0xFF353A45))),
)

val DefaultWallpaper = "preset:${WallpaperPresets.first().id}"

sealed interface Wallpaper {
    data class Preset(val preset: WallpaperPreset) : Wallpaper
    data class Url(val url: String) : Wallpaper
}

/** Returns the trimmed URL if it is a valid https URL, else null. */
fun validateWallpaperUrl(input: String): String? {
    val s = input.trim()
    if (s.any { it.isWhitespace() } || !s.startsWith("https://", ignoreCase = true)) return null
    val host = runCatching { java.net.URI(s).host }.getOrNull()
    return if (host.isNullOrBlank()) null else s
}

/** Stored `wallpaper.value` -> what to draw. Anything unrecognised falls back to the first preset. */
fun parseWallpaper(value: String): Wallpaper {
    if (value.startsWith("preset:")) {
        val p = WallpaperPresets.firstOrNull { it.id == value.removePrefix("preset:") }
        if (p != null) return Wallpaper.Preset(p)
    }
    validateWallpaperUrl(value)?.let { return Wallpaper.Url(it) }
    return Wallpaper.Preset(WallpaperPresets.first())
}

@Composable
fun WallpaperBackground(value: String, modifier: Modifier = Modifier, onImage: (android.graphics.Bitmap?) -> Unit = {}) {
    when (val w = parseWallpaper(value)) {
        is Wallpaper.Preset -> Box(modifier.background(Brush.linearGradient(w.preset.colors)))
        // The default gradient sits underneath, so a failed or slow download never leaves an empty area.
        is Wallpaper.Url -> Box(modifier.background(Brush.linearGradient(WallpaperPresets.first().colors))) {
            AsyncImage(w.url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                onSuccess = { onImage((it.result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap) })
        }
    }
}
