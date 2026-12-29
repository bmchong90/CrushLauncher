package com.crushlauncher.ui.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityAlertsTest {
    @Test fun compactIconFinishesScrollingBeforeTheCapsuleWidens() {
        assertEquals(0f, islandSwapSlide(0f), 0f)
        assertEquals(1f, islandSwapSlide(ISLAND_SWAP_MS.toFloat()), 0f)
        assertEquals(0f, islandReopenProgress(ISLAND_SWAP_MS.toFloat()), 0f)
        for (ms in 0L..ISLAND_SWAP_MS + ISLAND_COMPACT_MS) {
            val progress = islandReopenProgress(ms.toFloat())
            if (ms <= ISLAND_SWAP_MS) assertEquals(0f, progress, 0f)
            if (progress > 0f) assertEquals(1f, islandSwapSlide(ms.toFloat()), 0f)
        }
        assertEquals(1f, islandReopenProgress((ISLAND_SWAP_MS + ISLAND_COMPACT_MS).toFloat()), 0f)
    }

    @Test fun everyNamedSourceHasAnIconAndAnExpandedWordmark() {
        val named = ActivitySource.entries.filterNot { it == ActivitySource.Other }
        for (source in named) {
            assertTrue(sourceIcon(source) != null)
            assertTrue(sourceWordmark(source) != null)
        }
    }

    @Test fun previewOnlySlidesVerticallyOnceTheHeaderIsAtFullWidth() {
        assertEquals(0f, islandDetailWidth(0f), 0f)
        assertEquals(1f, islandDetailWidth(ISLAND_HEADER_PHASE), 0f)
        assertEquals(0f, islandDetailHeight(ISLAND_HEADER_PHASE), 0f)
        assertEquals(1f, islandDetailHeight(1f), 0f)
        // Opening and closing traverse the same timeline in opposite directions.
        for (i in 0..1000) {
            val progress = i / 1000f
            if (islandDetailHeight(progress) > 0f) assertEquals(1f, islandDetailWidth(progress), 0f)
            assertTrue(30f + (250f - 30f) * islandExpansion(progress) <= ISLAND_WINDOW_WIDTH_DP)
        }
    }

    @Test fun compactLabelsFadeBeforeTheIslandCloses() {
        assertEquals(1f, islandLabelAlpha(0f), 0f)
        assertEquals(0f, islandTuck(0f), 0f)
        assertEquals(0f, islandLabelAlpha(0.34f), 0f)
        assertTrue(islandTuck(0.34f) < 0.15f)
        assertEquals(1f, islandTuck(1f), 0f)
        for (i in 1..100) {
            val before = (i - 1) / 100f
            val after = i / 100f
            assertTrue(islandLabelAlpha(after) <= islandLabelAlpha(before))
            assertTrue(islandTuck(after) in 0f..1.025f)
        }
    }

    @Test fun islandOvershootsOnceAndSettlesWithinTheOverlayWindow() {
        assertEquals(0f, islandSettle(-0.1f), 0f)
        assertEquals(1f, islandSettle(1.1f), 0f)
        val widths = (0..1000).map { 30f + 220f * islandExpansion(it / 1000f) }
        val peak = widths.max()
        assertTrue(peak in 262f..265f)
        assertTrue(peak < ISLAND_WINDOW_WIDTH_DP)
        val turn = widths.indexOf(peak)
        assertTrue(turn in 810..850)
        widths.zipWithNext().forEachIndexed { index, (a, b) ->
            assertTrue(if (index < turn) b >= a - 0.0001f else b <= a + 0.0001f)
        }
        assertTrue(islandTuck(0.82f) > 1f)
    }

    @Test fun springStartsAndFinishesAtRestEvenForInterruptedOrReversedMotion() {
        for (spring in listOf(18f, 20f, 22f, 24f)) {
            assertEquals(0f, islandSettle(0f, spring), 0f)
            assertTrue(islandSettle(0.01f, spring) < 0.00005f)
            assertTrue(islandSettle(0.99f, spring) in 1f..1.00002f)
            assertEquals(1f, islandSettle(1f, spring), 0f)
        }
    }

    @Test fun checkFinishesBeforeOneSmallDonePulse() {
        val end = (CHECK_DRAW_MS + DONE_PULSE_MS).toFloat()
        assertEquals(0f, checkProgress(0f), 0f)
        assertEquals(1f, checkProgress(CHECK_DRAW_MS.toFloat()), 0f)
        assertEquals(1f, checkProgress(end), 0f)
        for (ms in 0..CHECK_DRAW_MS) {
            assertEquals(1f, doneScale(ms.toFloat()), 0f)
            assertTrue(checkProgress(ms.toFloat()) <= checkProgress(ms + 1f))
        }
        assertEquals(1.09f, doneScale(CHECK_DRAW_MS + DONE_PULSE_MS * 0.38f), 0.001f)
        assertEquals(0.985f, doneScale(CHECK_DRAW_MS + DONE_PULSE_MS * 0.78f), 0.001f)
        assertEquals(1f, doneScale(end), 0.0001f)
        assertEquals(1f, doneScale(ISLAND_HOLD_MS.toFloat()), 0.0001f)
    }

    @Test fun restoringOverlayRequiresEnabledModePermissionAndPairing() {
        fun enabled(mode: String, on: String = "1", host: String = "hub.local",
                    token: String = "a".repeat(32), allowed: Boolean = true) =
            overlayEnabled(on, mode, host, token, allowed)
        assertTrue(enabled("smart"))
        assertTrue(enabled("live"))
        assertTrue(!enabled("off"))
        assertTrue(!enabled("unknown"))
        assertTrue(!enabled("smart", on = "0"))
        assertTrue(!enabled("smart", host = ""))
        assertTrue(!enabled("smart", token = ""))
        assertTrue(!enabled("smart", allowed = false))
    }

    @Test fun readingTimeScalesWithTheQuestionAndVisibleAnswers() {
        val prompt = "Which layout should I use for the news reader?"
        val answers = listOf("Compact list", "Large thumbnails")
        val short = previewHoldMs("Continue?", emptyList())
        val medium = previewHoldMs(prompt, emptyList())
        val full = previewHoldMs(prompt, answers)
        assertEquals(6000L, short)
        assertTrue(medium > short)
        assertTrue(full > medium)
        assertTrue(full > previewHoldMs(prompt, listOf("List", "Grid")))
        assertEquals(full, previewHoldMs(prompt, answers + "Hidden option"))
        assertEquals(15000L, previewHoldMs("many words ".repeat(25), answers))
        assertTrue(previewHoldMs("長い質問".repeat(16), emptyList()) > short)
    }

    @Test fun requestOutlineRunsTwiceThenStaysQuiet() {
        for (start in listOf(0L, REQUEST_PULSE_MS)) {
            assertEquals(0f, requestOutlineAlpha(start), 0f)
            assertEquals(0.68f, requestOutlineAlpha(start + 809), 0.001f)
            assertEquals(0f, requestOutlineAlpha(start + 2300), 0f)
        }
        assertEquals(0f, requestOutlineAlpha(2 * REQUEST_PULSE_MS + 809), 0f)
    }

    @Test fun pollingAndOtherSourcesDoNotRestartAnExistingRequest() {
        val first = ActivitySource.T3 to "same"
        val second = ActivitySource.Codex to "same"
        var times = requestStartTimes(setOf(first), emptyMap(), 0L)
        times = requestStartTimes(setOf(second, first), times, 4000L)
        assertEquals(mapOf(first to 0L, second to 4000L), times)
        times = requestStartTimes(setOf(second), times, 8000L)
        times = requestStartTimes(setOf(first, second), times, 12000L)
        assertEquals(mapOf(first to 12000L, second to 4000L), times)
    }

    @Test fun quickMenuKeepsExistingOverlayPreferences() {
        assertEquals(OverlayMode.Smart, OverlayMode.stored("smart"))
        assertEquals(OverlayMode.Always, OverlayMode.stored("live"))
        assertEquals(OverlayMode.Hidden, OverlayMode.stored("off"))
        assertEquals(OverlayMode.Smart, OverlayMode.stored(""))
    }

    @Test fun islandClosesToAFullCircleBeforeShrinking() {
        assertEquals(1f, islandExpansion(1f), 0f)
        assertEquals(0f, islandScale(0f), 0f)
        var held = 0
        for (step in 100 downTo 0) {
            val reveal = step / 100f
            val width = islandExpansion(reveal)
            val scale = islandScale(reveal)
            assertTrue(width == 0f || scale == 1f)
            if (width == 0f && scale == 1f) held++
        }
        assertTrue(held * ISLAND_EXIT_MS / 100 >= 100)
    }

    private val work = ClaudeSession("a", "Private project", ClaudeState.Working, null, emptyList(), source = ActivitySource.Codex)
    private val done = work.copy(state = ClaudeState.Done)
    private val ask = work.copy(state = ClaudeState.NeedsInput)
    private val t3 = work.copy(source = ActivitySource.T3)

    @Test fun alwaysOnKeepsOneCompactIconPerWorkingSourceInStableOrder() {
        val alerts = ActivityAlerts(emptyList())
        val claude = work.copy(source = ActivitySource.Claude)
        val sessions = listOf(t3, claude, work, work.copy(id = "second"))
        val expanded = alerts.update(sessions, true, 0L)
        assertEquals(listOf("2 working", "1 working", "1 working"), expanded.map { it.label })
        val stack = listOf(ActivitySource.Codex, ActivitySource.Claude, ActivitySource.T3)
        assertEquals(stack, compactWorkSources(expanded))
        assertEquals(stack, compactWorkSources(alerts.update(sessions.dropLast(1).reversed(), true, 4000L)))
        assertEquals(stack.take(2), compactWorkSources(alerts.update(listOf(work, claude), true, 8000L)))
        assertTrue(compactWorkSources(alerts.update(listOf(work, work.copy(id = "b")), true, 12000L)).isEmpty())
        assertTrue(alerts.update(sessions, false, 16000L).isEmpty())
    }

    @Test fun requestsAndCompletionsKeepTheirOwnTurnsThenReturnToTheStack() {
        val sessions = listOf(work, t3, work.copy(source = ActivitySource.Claude))
        val alerts = ActivityAlerts(sessions)
        val questions = alerts.update(sessions.map { it.copy(state = ClaudeState.NeedsInput) }, true, 0L)
        assertEquals(3, questions.size)
        assertTrue(compactWorkSources(questions).isEmpty())
        val finished = alerts.update(sessions.map { it.copy(state = ClaudeState.Done) }, true, 4000L)
        assertEquals(3, finished.size)
        assertTrue(compactWorkSources(finished).isEmpty())
        assertEquals(3, compactWorkSources(alerts.update(sessions, true, 12000L)).size)
    }

    @Test fun onlyStructuredPendingQuestionsCanAppearAndTheModeLimitsDetail() {
        val data = """{"sessions":[{"id":"s","source":"codex","state":"needs_input",
            "decision":{"id":"q","question":"Which layout?","options":["List","Grid","Third"]}},
            {"id":"t","state":"working","decision":{"id":"x","question":"Private"}}]}"""
        val sessions = requireNotNull(parseClaudeStatus(data)).sessions
        assertEquals(null, sessions.last().decision)
        fun preview(mode: String) = ActivityAlerts(emptyList(), mode).update(sessions, false, 0L).single().preview
        assertEquals(listOf("List", "Grid"), preview("choices")?.options)
        assertEquals("Which layout?", preview("question")?.question)
        assertEquals(emptyList<String>(), preview("question")?.options)
        assertEquals(null, preview("status"))
        assertEquals(null, preview("invalid"))
    }

    @Test fun aSecondRequestOnTheSameSourceKeepsItsOwnPreviewAcrossPolls() {
        val alerts = ActivityAlerts(emptyList(), "choices")
        val a = ask.copy(decision = ActivityDecision("one", "First question"))
        val b = ask.copy(id = "b", decision = ActivityDecision("two", "Second question"))
        alerts.update(listOf(a), false, 0L)
        val newest = alerts.update(listOf(a, b), false, 4000L)
        assertEquals("two", newest.single().preview?.id)
        assertEquals(newest, alerts.update(listOf(b, a), false, 8000L))
        assertEquals(null, alerts.newRequest)
        alerts.update(listOf(b.copy(decision = ActivityDecision("three", "Next question"))), false, 12000L)
        assertEquals(ActivitySource.Codex, alerts.newRequest)
    }

    @Test fun islandOnlyPulsesForNewDecisionsEvenWhenTheCountStaysTheSame() {
        val alerts = ActivityAlerts(listOf(ask))
        val other = t3.copy(state = ClaudeState.NeedsInput)
        fun check(time: Long, expected: ActivitySource?, vararg sessions: ClaudeSession) {
            alerts.update(sessions.toList(), true, time)
            assertEquals(expected, alerts.newRequest)
        }
        check(0, ActivitySource.Codex, ask)
        check(4000, null, ask.copy(activity = "Updated"))
        check(8000, ActivitySource.T3, ask, other)
        check(12000, null, other, ask)
        check(16000, null, ask)
        check(20000, ActivitySource.Codex, ask.copy(id = "replacement"))
        check(24000, null, work)
        check(28000, null, done)
        check(32000, ActivitySource.Codex, ask)
    }

    @Test fun smartIsQuietExceptForNewCompletions() {
        val alerts = ActivityAlerts(listOf(done))
        assertTrue(alerts.update(listOf(done), false, 0L).isEmpty())
        assertTrue(alerts.update(listOf(work), false, 1L).isEmpty())
        assertEquals("Done", alerts.update(listOf(done), false, 2L).single().label)
        assertEquals("Done", alerts.update(emptyList(), false, 2L + COMPLETION_MS - 1).single().label)
        assertTrue(alerts.update(listOf(done), false, 2L + COMPLETION_MS).isEmpty())
    }

    @Test fun decisionsStayFirstAndGroupBySourceUntilResolved() {
        val alerts = ActivityAlerts(emptyList())
        val sessions = listOf(t3.copy(state = ClaudeState.NeedsInput), ask, ask.copy(id = "b"), work.copy(id = "c"))
        val first = alerts.update(sessions, true, 0L)
        assertEquals(listOf(ActivitySource.Codex, ActivitySource.T3), first.map { it.source })
        assertEquals(listOf("2 need input", "Needs input"), first.map { it.label })
        assertEquals(first, alerts.update(sessions.reversed(), false, 500000L))
        assertTrue(alerts.update(listOf(work), false, 500001L).isEmpty())
    }

    @Test fun liveReturnsToRunningAfterTheCompletionAndOnRestart() {
        val alerts = ActivityAlerts(listOf(work, t3))
        assertEquals("Done", alerts.update(listOf(done, t3), true, 0L).single().label)
        assertEquals(ActivitySource.T3, alerts.update(listOf(t3), true, COMPLETION_MS).single().source)
        assertEquals("1 working", alerts.update(listOf(work), true, 9000L).single().label)
        assertEquals("Done", alerts.update(listOf(done), true, 10000L).single().label)
        assertEquals("1 working", alerts.update(listOf(work), true, 11000L).single().label)
    }

    @Test fun subagentsAndOtherSourcesCannotTriggerFalseCompletions() {
        val alerts = ActivityAlerts(listOf(work))
        assertTrue(alerts.update(listOf(t3.copy(state = ClaudeState.Done)), false, 0L).isEmpty())
        val withAgent = done.copy(agents = listOf(ClaudeAgent("test", true)))
        assertEquals("1 working", alerts.update(listOf(withAgent), true, 1L).single().label)
        assertEquals("Done", alerts.update(listOf(done), false, 2L).single().label)
    }
}
