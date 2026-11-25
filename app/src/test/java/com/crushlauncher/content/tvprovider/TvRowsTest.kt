package com.crushlauncher.content.tvprovider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvRowsTest {
    private val labels = mapOf("yt" to "YouTube", "nf" to "Netflix", GOOGLE_PROMO_PACKAGE to "Promos")
    private fun ch(id: Long, pkg: String, name: String = "c$id", b: Boolean = true) = TvChannel(id, pkg, name, b)
    private fun pp(id: Long, ch: Long, pkg: String, w: Int = 0) =
        TvProgram(TABLE_PREVIEW, id, ch, pkg, "p$id", weight = w)
    private fun wn(id: Long, eng: Long, pos: Long = 0, dur: Long = 0) =
        TvProgram(TABLE_WATCH_NEXT, id, pkg = "yt", title = "w$id", lastEngagement = eng, position = pos, duration = dur)

    private fun rows(c: List<TvChannel>, p: List<TvProgram>, s: ChannelPrefs = ChannelPrefs()) =
        buildRows(c, p, labels, s) { null }

    @Test fun aspectCodesMapToRatios() {
        assertEquals(16f / 9, ratioOf(0), 0f)
        assertEquals(1.5f, ratioOf(1), 0f)
        assertEquals(4f / 3, ratioOf(2), 0f)
        assertEquals(1f, ratioOf(3), 0f)
        assertEquals(2f / 3, ratioOf(4), 0f)
        assertEquals(1f / 1.441f, ratioOf(5), 0f)
        assertEquals(16f / 9, ratioOf(99), 0f)
    }

    @Test fun itemCarriesTheProgramsRatio() {
        val p = TvProgram(TABLE_PREVIEW, 1, 1, "yt", "p", ratio = 1f)
        assertEquals(1f, rows(listOf(ch(1, "yt")), listOf(p)).single().items.single().ratio, 0f)
    }

    @Test fun defaultEnabledRule() {
        val s = ChannelPrefs()
        assertTrue(isChannelEnabled(ch(1, "yt", b = true), 2, s))
        assertFalse(isChannelEnabled(ch(1, "yt", b = false), 2, s))
        assertTrue(isChannelEnabled(ch(1, "yt", b = false), 1, s))
    }

    @Test fun overridesWin() {
        assertTrue(isChannelEnabled(ch(1, "yt", b = false), 2, ChannelPrefs(enabled = setOf(1))))
        assertFalse(isChannelEnabled(ch(1, "yt", b = true), 1, ChannelPrefs(disabled = setOf(1))))
    }

    @Test fun googlePromosExcluded() {
        val c = ch(1, GOOGLE_PROMO_PACKAGE)
        assertFalse(isChannelEnabled(c, 1, ChannelPrefs(enabled = setOf(1))))
        assertTrue(rows(listOf(c), listOf(pp(1, 1, GOOGLE_PROMO_PACKAGE))).isEmpty())
    }

    @Test fun watchNextFirstAndByEngagementWithProgress() {
        val r = rows(emptyList(), listOf(wn(1, 10, 50, 200), wn(2, 20))).single()
        assertEquals("Continue watching", r.title)
        assertEquals(listOf("tv:watch_next_program:2", "tv:watch_next_program:1"), r.items.map { it.id })
        assertNull(r.items[0].progress)
        assertEquals(0.25f, r.items[1].progress!!, 0f)
    }

    @Test fun orderingAndWeightAndEmptySkipped() {
        val c = listOf(ch(1, "yt"), ch(2, "nf"), ch(3, "nf", b = false), ch(4, "yt"))
        val p = listOf(pp(1, 1, "yt", 1), pp(2, 1, "yt", 5), pp(3, 2, "nf"))
        val r = rows(c, p)
        assertEquals(listOf("Netflix", "YouTube · c1"), r.map { it.title }) // by label; ch4 has no programs
        assertEquals(listOf("tv:preview_program:2", "tv:preview_program:1"), r[1].items.map { it.id })
        val saved = rows(c, p, ChannelPrefs(order = listOf(1, 2)))
        assertEquals(listOf("YouTube · c1", "Netflix"), saved.map { it.title })
    }

    @Test fun titleAddsChannelNameOnlyWithSeveralEnabled() {
        assertEquals("YouTube · c1", rowTitle("YouTube", "c1", 2))
        assertEquals("YouTube", rowTitle("YouTube", "c1", 1))
        val c = listOf(ch(1, "yt"), ch(2, "yt"))
        val r = rows(c, listOf(pp(1, 1, "yt"), pp(2, 2, "yt")))
        assertEquals(listOf("YouTube · c1", "YouTube · c2"), r.map { it.title })
    }

    @Test fun hiddenItemsLeftOut() {
        val r = rows(listOf(ch(1, "yt")), listOf(pp(1, 1, "yt"), pp(2, 1, "yt")), ChannelPrefs(hiddenItems = setOf("tv:preview_program:1")))
        assertEquals(listOf("tv:preview_program:2"), r.single().items.map { it.id })
    }

    @Test fun progressAndSubtitleAndMoveAndCap() {
        assertNull(progressOf(0, 100))
        assertEquals(1f, progressOf(500, 100)!!, 0f)
        assertEquals("S1 E2 · Pilot", subtitleOf(wn(1, 0).copy(season = "1", episode = "2", episodeTitle = "Pilot"), "YouTube"))
        assertEquals("YouTube", subtitleOf(wn(1, 0), "YouTube"))
        assertEquals(listOf(2L, 1L, 3L), com.crushlauncher.apps.moveItem(listOf(1L, 2L, 3L), 2L, -1))
        assertEquals(listOf(1L, 2L, 3L), com.crushlauncher.apps.moveItem(listOf(1L, 2L, 3L), 1L, -1))
        val one = listOf(wn(1, 0))
        fun rowsWith(s: ChannelPrefs) = buildRows(emptyList(), one, emptyMap(), s) { null }.size
        assertEquals(1, rowsWith(ChannelPrefs()))
        assertEquals(0, rowsWith(ChannelPrefs(watchNext = false)))
        assertEquals(0, rowsWith(ChannelPrefs(disabledApps = setOf(one[0].pkg))))
        assertEquals(emptyList<Any>(), buildRows(emptyList(), listOf(wn(1, 0).copy(browsable = false)), emptyMap(), ChannelPrefs()) { null })
        assertEquals(200, capHidden((1..250).map { "$it" }).size)
    }

    @Test fun timeLabelCoversStartedUnstartedAndDone() {
        val min = 60_000L
        assertEquals("1 h 48 min", timeLabel(0, 108 * min))
        assertEquals("2 h", timeLabel(0, 120 * min))
        assertEquals("32 min left", timeLabel(10 * min, 42 * min))
        assertEquals("1 h 5 min left", timeLabel(5 * min, 70 * min))
        assertEquals("1 min left", timeLabel(42 * min - 20_000, 42 * min)) // near the end never says 0
        assertNull(timeLabel(0, 0))
        assertNull(timeLabel(10 * min, 0))
        assertNull(timeLabel(42 * min, 42 * min))
    }

    @Test fun metaLineDropsTheAppNameTheRowAlreadySays() {
        assertEquals("YouTube · 32 min left", metaLine("YouTube", "32 min left", "Continue watching"))
        assertEquals("32 min left", metaLine("YouTube", "32 min left", "YouTube"))
        assertEquals("32 min left", metaLine("YouTube", "32 min left", "YouTube · Trending"))
        assertEquals("S1 E2 · Pilot", metaLine("S1 E2 · Pilot", null, "Netflix"))
        assertNull(metaLine("Netflix", null, "Netflix"))
    }
}
