package com.crushlauncher.media.viz

import com.crushlauncher.ui.home.ChannelGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MagazineTest {
    private fun img(slug: String, n: String) = """<img src="/media/issues/$slug/pages/$n.webp?release=issues-$slug" alt="">"""

    @Test fun listedPagesAreUsedInOrderAndCapped() {
        val html = "<p>x</p>" + (1..12).reversed().joinToString("") { img("a-v1", it.toString().padStart(4, '0')) } + img("a-v1", "0003")
        val urls = pageUrls(html)
        assertEquals(MAX_PAGES, urls.size)
        assertEquals("https://driftmagarchive.com/media/issues/a-v1/pages/0001.webp?release=issues-a-v1", urls.first())
        assertTrue(urls.last().contains("/0008.webp"))
    }

    @Test fun coverOnlyDerivesThePages() {
        val urls = pageUrls("<div>${img("b-2006-11-v1", "0001")}</div>")
        assertEquals(MAX_PAGES, urls.size)
        assertEquals("https://driftmagarchive.com/media/issues/b-2006-11-v1/pages/0005.webp?release=issues-b-2006-11-v1", urls[4])
    }

    @Test fun noPageImageGivesNothing() {
        assertTrue(pageUrls("<img src=\"/static/logo.png\">").isEmpty())
        assertTrue(pageUrls("").isEmpty())
    }

    @Test fun spreadsPairFacingPages() {
        assertEquals(listOf(listOf(0), listOf(1, 2), listOf(3, 4), listOf(5, 6), listOf(7)), spreads(8))
        assertEquals(listOf(listOf(0), listOf(1, 2)), spreads(3))
        assertEquals(listOf(listOf(0)), spreads(1))
        assertTrue(spreads(0).isEmpty())
    }

    @Test fun onlyTheArchiveIsFetched() {
        assertTrue(isIssueUrl("https://driftmagarchive.com/drift-tengoku/2006-11/"))
        assertFalse(isIssueUrl("http://driftmagarchive.com/x"))
        assertFalse(isIssueUrl("https://driftmagarchive.com.evil.example/x"))
        assertFalse(isIssueUrl("https://example.com/driftmagarchive.com/"))
    }

    @Test fun channelShowsAtOnceAndHidesOnlyAfterTheHold() {
        val g = ChannelGate(5_000)
        assertFalse(g.update(false, 0))
        assertTrue(g.update(true, 1_000))
        assertTrue(g.update(false, 2_000)) // paused
        assertTrue(g.update(false, 6_000)) // 5 s not yet over
        assertTrue(g.update(true, 6_500)) // next track: never left
        assertTrue(g.update(false, 11_000))
        assertFalse(g.update(false, 11_501))
    }

    @Test fun visualizerStepWraps() {
        assertEquals("aurora", Visualizers.step("magazine", 1).id)
        assertEquals("aurora", Visualizers.step("magazine", -1).id)
        assertEquals("magazine", Visualizers.byId("gone").id)
    }
}
