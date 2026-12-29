package com.crushlauncher.ui.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClaudeDataTest {
    private val sample = """
        {"sessions":[
          {"id":"a","title":"Launcher","project":"p","state":"needs_input","activity":"Approve?","agents":[{"id":"1","type":"Explore","status":"running"},{"id":"2","type":"x","status":"done"}],"updatedAt":1},
          {"id":"b","title":"","project":"proj","state":"weird","activity":null,"agents":[],"updatedAt":2}],
         "allDone":false,"serverTime":5}"""

    @Test fun parses() {
        val s = parseClaudeStatus(sample)!!
        assertFalse(s.allDone)
        assertEquals(ClaudeState.NeedsInput, s.sessions[0].state)
        assertEquals(listOf(ClaudeAgent("Explore", true), ClaudeAgent("x", false)), s.sessions[0].agents)
        assertEquals("proj", s.sessions[1].title) // blank title falls back to project
        assertEquals(ClaudeState.Idle, s.sessions[1].state) // unknown state
        assertNull(s.sessions[1].activity)
    }

    @Test fun tasks() {
        val long = "y".repeat(100)
        val many = (1..12).joinToString(",") { """{"text":"t$it","status":"done"}""" }
        val s = parseClaudeStatus("""{"sessions":[
          {"id":"a","state":"working","tasks":[{"text":"one","status":"done"},{"text":"two","status":"active"},{"text":"three","status":"weird"},{"text":"$long","status":"pending"},{"status":"done"},{"text":5,"status":"done"},"junk",{"text":"  ","status":"done"}]},
          {"id":"b","state":"working","tasks":[$many]},
          {"id":"c","state":"working"},
          {"id":"d","state":"working","tasks":"nope"}]}""")!!
        assertEquals(
            listOf(ClaudeTask("one", ClaudeTaskStatus.Done), ClaudeTask("two", ClaudeTaskStatus.Active), ClaudeTask("three", ClaudeTaskStatus.Pending), ClaudeTask("y".repeat(60), ClaudeTaskStatus.Pending)),
            s.sessions[0].tasks)
        assertEquals(8, s.sessions[1].tasks.size)
        assertTrue(s.sessions[2].tasks.isEmpty())
        assertTrue(s.sessions[3].tasks.isEmpty())
    }

    @Test fun git() {
        val s = parseClaudeStatus("""{"sessions":[{"id":"a","git":"merged"},{"id":"b","git":"??"},{"id":"c"}]}""")!!
        assertEquals(listOf(ClaudeGit.Merged, null, null), s.sessions.map { it.git })
    }

    @Test fun headline() {
        fun s(state: ClaudeState) = ClaudeSession("a", "a", state, null, emptyList())
        assertEquals("2 need input · 1 done", claudeHeadline(listOf(s(ClaudeState.Done), s(ClaudeState.NeedsInput), s(ClaudeState.NeedsInput))))
        assertEquals("All idle", claudeHeadline(listOf(s(ClaudeState.Idle))))
    }

    @Test fun groupsBySourceWithoutMergingEqualIds() {
        val status = parseClaudeStatus("""{"allDone":true,"sessions":[
          {"id":"same","source":"t3","state":"working"},
          {"id":"same","state":"working"},
          {"id":"same","source":"codex","state":"done"},
          {"id":"same","source":"codex","state":"done"},
          {"id":"urgent","source":"codex","state":"needs_input"},
          {"id":"other","source":"unrecognized","state":"idle"}]}""")!!
        assertFalse(status.allDone)
        val rows = activityOrder(status.sessions)
        assertEquals(listOf("Codex", "Codex", "Claude Code", "T3 Code", "Other"), rows.map { it.source.label })
        assertEquals("urgent", rows.first().id)
    }

    @Test fun activityResumesAfterAnEmptyPoll() {
        var now = 0L
        val gate = DoneGate({ now })
        val done = ClaudeStatus(listOf(ClaudeSession("1", "One", ClaudeState.Done, null, emptyList())), true)
        gate.apply(done)
        now += 15_000L
        assertTrue(gate.apply(done).isEmpty())
        gate.apply(ClaudeStatus(emptyList(), true))
        assertEquals(done.sessions, gate.apply(done))
    }

    @Test fun source() {
        val s = parseClaudeStatus("""{"sessions":[{"id":"a","source":"codex"},{"id":"b","source":"claude"},{"id":"c"},{"id":"d","source":5}]}""")!!
        assertEquals(listOf(ActivitySource.Codex, ActivitySource.Claude, ActivitySource.Claude, ActivitySource.Claude), s.sessions.map { it.source })
    }

    @Test fun badJson() {
        assertNull(parseClaudeStatus("nope"))
        assertNull(parseClaudeStatus("[1]"))
        assertNotNull(parseClaudeStatus("{}"))
    }

    @Test fun caps() {
        val long = "x".repeat(500)
        val many = (1..40).joinToString(",") { """{"id":"$it","title":"$long","state":"done","agents":[${(1..9).joinToString(",") { """{"type":"t","status":"running"}""" }}]}""" }
        val s = parseClaudeStatus("""{"sessions":[$many],"allDone":true}""")!!
        assertEquals(32, s.sessions.size)
        assertEquals(120, s.sessions[0].title.length)
        assertEquals(6, s.sessions[0].agents.size)
        assertFalse(s.allDone) // a running agent keeps the panel visible even if the session is done
    }

    @Test fun hostValidation() {
        assertEquals("192.168.1.5:47821", validateClaudeHost(" 192.168.1.5:47821 "))
        assertEquals("pc.local", validateClaudeHost("pc.local"))
        listOf("", "999.1.1.1:80", "1.2.3.4:0", "1.2.3.4:65536", "1.2.3.4:", "http://a:1", "a b", "a/b", "a:1:2", "-a.com", "a@b").forEach { assertNull(it, validateClaudeHost(it)) }
    }

    @Test fun tokenValidation() {
        assertEquals("abcdefghij_klmn-", validateClaudeToken(" abcdefghij_klmn- "))
        assertNull(validateClaudeToken("short"))
        assertNull(validateClaudeToken("a".repeat(129)))
        assertNull(validateClaudeToken("abcdefghijklmnop!"))
    }

    @Test fun autoClose() {
        var t = 0L
        val gate = DoneGate({ t })
        val a = ClaudeSession("a", "t", ClaudeState.Done, null, emptyList())
        val done = ClaudeStatus(listOf(a), true)
        assertEquals(1, gate.apply(done).size)
        t = 9_999; assertEquals(1, gate.apply(done).size)
        t = 10_000; assertTrue(gate.apply(done).isEmpty())
        val withTasks = a.copy(id = "b", tasks = listOf(ClaudeTask("x", ClaudeTaskStatus.Done)))
        assertTrue(gate.apply(ClaudeStatus(listOf(a, withTasks), true)).isEmpty()) // tasks also leave the screen
        t = 20_000; assertEquals(1, gate.apply(ClaudeStatus(listOf(a), false)).size) // new activity re-shows at once
        t = 21_000; assertEquals(1, gate.apply(done).size) // and the hold restarts
    }

    @Test fun taskOnlyChangeDiffers() {
        fun p(st: String) = parseClaudeStatus("""{"sessions":[{"id":"a","state":"working","activity":"x","tasks":[{"text":"one","status":"$st"}]}]}""")!!.sessions
        assertEquals(p("active"), p("active"))
        assertTrue(p("active") != p("done"))
    }

    @Test fun turnTimer() {
        assertEquals(listOf("0s", "59s", "1m 25s", "1h 2m"), listOf(0L, 59_999L, 85_000L, 3_720_000L).map(::formatElapsed))
        val s = parseClaudeStatus("""{"sessions":[{"id":"a","state":"working","elapsedMs":85000},{"id":"b","state":"done","elapsedMs":null},{"id":"c","elapsedMs":-5}]}""", now = 100_000)!!.sessions
        assertEquals(listOf(15_000L, null, null), s.map { it.startedAt })
    }
}
