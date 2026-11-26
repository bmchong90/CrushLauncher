package com.crushlauncher.media.viz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoWallTest {
    @Test fun wideVideoInWideViewIsNotScaled() {
        val (sx, sy) = cropScale(1280, 720, 1920, 1080)
        assertEquals(1f, sx, 1e-4f); assertEquals(1f, sy, 1e-4f)
    }

    @Test fun tallVideoInWideViewIsCroppedOnHeight() {
        val (sx, sy) = cropScale(720, 1280, 1920, 1080)
        assertEquals(1f, sx, 1e-4f); assertTrue(sy > 1f)
    }

    @Test fun badSizesDoNotScale() = assertEquals(1f to 1f, cropScale(0, 0, 100, 100))

    @Test fun handoverIsCappedAndBeforeTheEnd() {
        assertEquals(45_000, handoverAt(63_000))
        assertEquals(10_800, handoverAt(12_000))
        assertEquals(1_000, handoverAt(500))
        assertEquals(45_000, handoverAt(-1)) // unknown length: the usual cap, not a one-second flash
    }

    @Test fun clipsAreWellFormed() {
        assertTrue(WallClips.size >= 12)
        assertTrue(WallClips.all { it.url.startsWith("https://") && it.url.endsWith(".mp4") })
        assertEquals(WallClips.size, WallClips.map { it.url }.toSet().size)
    }
}
