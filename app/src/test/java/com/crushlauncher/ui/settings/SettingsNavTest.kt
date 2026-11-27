package com.crushlauncher.ui.settings

import com.crushlauncher.update.plainNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SettingsNavTest {
    @Test fun oldShortcutIdsLandOnTheNewSections() {
        assertEquals("home" to null, resolveSection("livestrip"))
        assertEquals("home" to "rows", resolveSection("rows"))
        assertEquals("home" to "feed", resolveSection("feed"))
        assertEquals("home" to "tickers", resolveSection("tickers"))
        assertEquals("home" to "city", resolveSection("city"))
        assertEquals("music" to null, resolveSection("spotify"))
        assertEquals("system" to null, resolveSection("updates"))
        assertEquals("home" to "rows/add", resolveSection("rows/add"))
        assertEquals(null to null, resolveSection(null))
    }

    @Test fun everyShortcutTargetIsASection() {
        val ids = listOf("home", "music", "look", "screensaver", "system")
        listOf("livestrip", "rows", "feed", "apps", "tickers", "city", "appearance", "spotify", "updates").forEach {
            assert(resolveSection(it).first in ids) { it }
        }
    }

    @Test fun releaseNotesLoseTheirMarkdown() {
        val out = plainNotes("## What's new\n- **Faster** home\n* See [the guide](https://example.com/g)\n\n**Full Changelog**: https://example.com/compare/a...b")
        assertEquals("What's new\n• Faster home\n• See the guide", out)
        assertFalse(out.contains("*") || out.contains("http"))
    }
}
