package com.crushlauncher.media.viz

import com.crushlauncher.ui.home.ChannelGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MagazineTest {
    private fun img(slug: String, n: String) = """<img src="/media/issues/$slug/pages/$n.webp?release=issues-$slug" alt="">"""

    private fun link(n: Int) = """<a href="/drift-tengoku/2006-11/page-$n/">$n</a>"""

    @Test fun everyPageOfTheIssueIsUsed() {
        val html = img("a-v1", "0001") + (1..284).joinToString("") { link(it) } + link(3)
        val urls = pageUrls(html)
        assertEquals(284, urls.size)
        assertEquals("https://driftmagarchive.com/media/issues/a-v1/pages/0001.webp?release=issues-a-v1", urls.first())
        assertEquals("https://driftmagarchive.com/media/issues/a-v1/pages/0284.webp?release=issues-a-v1", urls.last())
    }

    @Test fun driftCyclesDownRightUpLeft() {
        assertEquals(listOf(0 to 1, 1 to 0, 0 to -1, -1 to 0, 0 to 1), (0..4).map { driftX(it) to driftY(it) })
    }

    @Test fun driftIsOneWayAndStartsSoft() {
        var prev = -1f
        for (i in 0..100) { val p = driftPos(i / 100f); assertTrue(p >= prev); prev = p }
        assertEquals(0f, driftPos(0f), 0f)
        assertEquals(1f, driftPos(1f), 1e-5f)
        assertEquals(1f, driftPos(3f), 1e-5f) // holds at the end, never comes back
        assertTrue(driftPos(0.02f) < 0.02f) // eased in
        assertEquals(driftPos(0.6f) - driftPos(0.5f), driftPos(0.9f) - driftPos(0.8f), 1e-4f) // linear after the start
        assertEquals(-50f, driftOffsetY(0, 0f, 100f), 1e-4f) // down: from -travel/2 ...
        assertEquals(50f, driftOffsetY(0, 1f, 100f), 1e-4f)
        assertEquals(0f, driftOffsetX(0, 0.5f, 100f), 0f) // ... and no sideways drift
        assertEquals(50f, driftOffsetX(3, 0f, 100f), 1e-4f) // left: from +travel/2 to -travel/2
    }

    @Test fun sheetPoseStartsAtDriftAndEndsAtTheTargetsStart() {
        val o = FloatArray(3)
        sheetPose(o, 0, -1, 0f, 0f, 1000f, 600f)
        assertEquals(SHEET_SCALE, o[0], 1e-5f)
        assertEquals(0f, o[1], 1e-4f)
        assertEquals(-0.5f * 0.9f * (1000f / ASPECT * SHEET_SCALE - 600f), o[2], 1e-3f)
        sheetPose(o, 0, 1, 1f, 0.5f, 1000f, 600f) // turn finished: the sheet sits at spread 1's start (drifting right)
        assertEquals(-0.5f * 72f, o[1], 1e-3f)
        assertEquals(0f, o[2], 1e-3f)
    }

    @Test fun issueInfoFromThePage() {
        val html = """<html><head><title>Drift Tengoku, Nov 2006 | Drift Mag Archive</title>
            <meta property="article:published_time" content="2006-10-27T00:00:00Z"></head>
            <body><h1> Drift <span>Tengoku</span> &middot; November 2006 </h1></body></html>"""
        assertEquals(IssueInfo("Drift Tengoku · November 2006", "2006-10-27"), issueInfo(html, DEFAULT_ISSUE))
        assertEquals("Drift Tengoku, Nov 2006", issueInfo("<title>Drift Tengoku, Nov 2006 | Site</title>", DEFAULT_ISSUE).title)
        assertEquals("2006-11-01", issueInfo("""<h1>X</h1><time datetime="2006-11-01">Nov</time>""", DEFAULT_ISSUE).published)
    }

    @Test fun issueInfoFallsBackToTheUrl() {
        assertEquals(IssueInfo("Drift Tengoku · 2006-11", null), issueInfo("<p>no title</p>", "https://driftmagarchive.com/drift-tengoku/2006-11/"))
    }

    @Test fun readsRightToLeft() {
        val all = spreads(6) // [0] [1,2] [3,4] [5]
        assertEquals(0 to null, sides(all[0], 0)) // cover alone on the left
        assertEquals(2 to 1, sides(all[1], 1)) // (left, right): earlier page on the right
        assertEquals(4 to 3, sides(all[2], 2))
        assertEquals(null to 5, sides(all[3], 3)) // last odd page alone on the right
    }

    @Test fun playlistIsFiveIssuesUnlessCustom() {
        assertEquals(15, issuePlaylist(DEFAULT_ISSUE).size)
        assertEquals(DEFAULT_ISSUE, issuePlaylist(DEFAULT_ISSUE).first())
        assertEquals(listOf("https://driftmagarchive.com/x/"), issuePlaylist("https://driftmagarchive.com/x/"))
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
        assertEquals("drive", Visualizers.step("magazine", 1).id)
        assertEquals("aurora", Visualizers.step("magazine", -1).id)
        assertEquals("magazine", Visualizers.byId("gone").id)
    }

    @Test
    fun dimLabelNamesTheLevelAndTheArchiveHasItsFullName() {
        assertEquals(0, dimLevel("off"))
        assertEquals(1, dimLevel(null))
        assertEquals(3, dimLevel("high"))
        assertEquals("Drift Mag Archive", Visualizers.byId("magazine").name)
    }

    @Test
    fun dimDefaultsToLowAndGrowsWithTheSetting() {
        assertEquals(dimAlpha("low"), dimAlpha(null), 0f)
        assertEquals(0f, dimAlpha("off"), 0f)
        assertTrue(dimAlpha("low") < dimAlpha("medium") && dimAlpha("medium") < dimAlpha("high"))
    }

    @Test
    fun aLonePageIsCentred() {
        assertEquals(0f, singleShift(1, 2, 1000f), 0f)
        assertTrue(singleShift(0, null, 1000f) > 0f) // the cover (left) moves right
        assertEquals(-singleShift(0, null, 1000f), singleShift(null, 5, 1000f), 0f)
        val o = FloatArray(3)
        sheetPose(o, 0, -1, 0f, 0f, 1000f, 600f, shift = 100f)
        val base = FloatArray(3).also { sheetPose(it, 0, -1, 0f, 0f, 1000f, 600f) }
        assertEquals(base[1] + 100f, o[1], 1e-3f)
    }

    @Test
    fun nestedIssueFoldersParse() {
        val html = """<meta property="og:image" content="https://driftmagarchive.com/media/issues/hyper-rev/2007-05-x-v1/pages/0001.webp?release=issues-hyper-rev-2007-05-x-v1">
            <a href="/hyper-rev/2007-05-x/page-1/">1</a><a href="/hyper-rev/2007-05-x/page-219/">219</a>"""
        val urls = pageUrls(html)
        assertEquals(219, urls.size)
        assertEquals("https://driftmagarchive.com/media/issues/hyper-rev/2007-05-x-v1/pages/0219.webp?release=issues-hyper-rev-2007-05-x-v1", urls.last())
    }

    @Test fun retryBacksOffFromFiveSecondsToFiveMinutes() {
        assertEquals(5_000L, retryDelayMs(1))
        assertEquals(10_000L, retryDelayMs(2))
        assertEquals(300_000L, retryDelayMs(7))
        assertEquals(300_000L, retryDelayMs(500))
    }

    @Test fun pageCountIsCapped() {
        val html = img("a-v1", "0001") + link(99999999)
        assertEquals(MAX_PAGES, pageUrls(html).size)
    }
}
