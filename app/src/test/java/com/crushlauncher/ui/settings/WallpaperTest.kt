package com.crushlauncher.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WallpaperTest {
    private val first = WallpaperPresets.first()

    @Test fun presetById() {
        val last = WallpaperPresets.last()
        assertEquals(Wallpaper.Preset(last), parseWallpaper("preset:${last.id}"))
    }

    @Test fun unknownFallsBackToFirst() {
        assertEquals(Wallpaper.Preset(first), parseWallpaper("preset:nope"))
        assertEquals(Wallpaper.Preset(first), parseWallpaper("http://x.com/a.jpg"))
        assertEquals(Wallpaper.Preset(first), parseWallpaper(""))
        assertEquals(Wallpaper.Preset(first), parseWallpaper(DefaultWallpaper))
    }

    @Test fun httpsUrl() {
        assertEquals(Wallpaper.Url("https://x.com/a.jpg"), parseWallpaper("https://x.com/a.jpg"))
        assertEquals("https://x.com/a.jpg", validateWallpaperUrl("  https://x.com/a.jpg "))
    }

    @Test fun rejectsBadUrls() {
        listOf("http://x.com/a.jpg", "https://", "https://a b.com", "ftp://x.com", "x.com", "https:///a").forEach {
            assertNull(it, validateWallpaperUrl(it))
        }
    }
}
