package com.crushlauncher.ui.widgets

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

const val PREF_CLAUDE_ON = "claude.on"
const val PREF_CLAUDE_HOST = "claude.host"
const val PREF_CLAUDE_TOKEN = "claude.token"

private const val TAG = "ClaudeData"
private const val CLAUDE_EVERY_MS = 4_000L
private const val CAP_TEXT = 120
private const val CAP_SESSIONS = 32
private const val CAP_AGENTS = 6
private const val CAP_TASKS = 8
private const val CAP_TASK_TEXT = 60
private const val DONE_HOLD_MS = 10_000L

private val IPV4 = Regex("""(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})""")
private val HOSTNAME = Regex("""[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?(\.[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?)*""")
private val TOKEN = Regex("""[A-Za-z0-9_-]{16,128}""")

/** "ip:port" or "host:port" (port optional, 1-65535), trimmed; null when it is anything else. */
fun validateClaudeHost(raw: String): String? {
    val s = raw.trim()
    val host = s.substringBefore(':')
    val port = if (':' in s) s.substringAfter(':') else null
    if (port != null && (port.isEmpty() || port.length > 5 || !port.all(Char::isDigit) || port.toInt() !in 1..65535)) return null
    val ip = IPV4.matchEntire(host)
    val ok = if (ip != null) ip.groupValues.drop(1).all { it.toInt() <= 255 } else host.length <= 253 && HOSTNAME.matches(host)
    return if (ok) s else null
}

fun validateClaudeToken(raw: String): String? = raw.trim().takeIf { TOKEN.matches(it) }

enum class ActivitySource(val wire: String, val label: String) {
    Codex("codex", "Codex"), Claude("claude", "Claude Code"), T3("t3", "T3 Code"), ChatGPT("chatgpt", "ChatGPT"), Other("other", "Other");

    companion object {
        fun parse(value: String?) = if (value.isNullOrBlank()) Claude else entries.firstOrNull { it.wire.equals(value, true) } ?: Other
    }
}

internal fun activityOrder(sessions: List<ClaudeSession>) =
    sessions.sortedWith(compareBy({ it.source.ordinal }, { it.state.ordinal }))

/** One status response from the activity hub. */
data class ClaudeStatus(val sessions: List<ClaudeSession>, val allDone: Boolean)

/** "25s", "1m 25s", "1h 2m": Claude Code's turn timer. */
fun formatElapsed(ms: Long): String {
    val t = ms.coerceAtLeast(0) / 1000
    return when { t < 60 -> "${t}s"; t < 3600 -> "${t / 60}m ${t % 60}s"; else -> "${t / 3600}h ${t / 60 % 60}m" }
}

/** Null for anything that is not the hub's JSON object; unknown states read as Idle. [now] is the local clock (elapsedRealtime) that startedAt is put on. */
fun parseClaudeStatus(json: String, now: Long = 0L): ClaudeStatus? = runCatching {
    val root = Json.parseToJsonElement(json).jsonObject
    fun JsonObject.str(k: String) = (get(k) as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content?.take(CAP_TEXT)
    val sessions = (root["sessions"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.take(CAP_SESSIONS).mapIndexed { index, s ->
        ClaudeSession(
            id = s.str("id")?.ifBlank { null } ?: "unknown-$index",
            source = ActivitySource.parse(s.str("source")),
            title = s.str("title")?.ifBlank { null } ?: s.str("project")?.ifBlank { null } ?: "Untitled session",
            state = when (s.str("state")) {
                "needs_input" -> ClaudeState.NeedsInput
                "working" -> ClaudeState.Working
                "done" -> ClaudeState.Done
                else -> ClaudeState.Idle
            },
            activity = s.str("activity"),
            decision = (s["decision"] as? JsonObject)?.takeIf { s.str("state") == "needs_input" }?.let { d ->
                val question = d.str("question")?.trim()?.takeIf { it.isNotEmpty() }?.take(96)
                val options = (d["options"] as? JsonArray).orEmpty().take(2).mapNotNull {
                    (it as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { value -> value.isString }
                        ?.content?.trim()?.takeIf { label -> label.isNotEmpty() }?.take(38)
                }
                d.str("id")?.takeIf { it.isNotBlank() }?.let { ActivityDecision(it, question, options) }
            },
            git = ClaudeGit.entries.firstOrNull { it.name.equals(s.str("git"), ignoreCase = true) },
            // the hub sends a duration, not a timestamp, so PC and TV clocks never need to agree
            startedAt = (s["elapsedMs"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toLongOrNull()?.takeIf { it in 0..86_400_000 }?.let { now - it },
            agents = (s["agents"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.take(CAP_AGENTS)
                .map { ClaudeAgent(it.str("type") ?: "", it.str("status") == "running") },
            tasks = (s["tasks"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { t ->
                t.str("text")?.take(CAP_TASK_TEXT)?.ifBlank { null }?.let { text ->
                    ClaudeTask(text, when (t.str("status")) {
                        "active" -> ClaudeTaskStatus.Active
                        "done" -> ClaudeTaskStatus.Done
                        else -> ClaudeTaskStatus.Pending
                    })
                }
            }.take(CAP_TASKS),
        )
    }
    val distinct = sessions.distinctBy { it.source to it.id }
    ClaudeStatus(distinct, root["allDone"]?.jsonPrimitive?.booleanOrNull == true &&
        distinct.none { it.state == ClaudeState.Working || it.state == ClaudeState.NeedsInput || it.agents.any { a -> a.running } })
}.getOrNull()

/** Hold the completion summary briefly, including sessions that have task lists. */
class DoneGate(private val now: () -> Long, private val holdMs: Long = DONE_HOLD_MS) {
    private var doneSince = -1L
    fun apply(s: ClaudeStatus): List<ClaudeSession> {
        if (!s.allDone || s.sessions.isEmpty()) { doneSince = -1L; return s.sessions }
        if (doneSince < 0) doneSince = now()
        return if (now() - doneSince >= holdMs) emptyList() else s.sessions
    }
}

/** Process-level feed from the PC hub; the panel shows [sessions]. */
object ClaudeData {
    private val _sessions = MutableStateFlow<List<ClaudeSession>>(emptyList())
    val sessions: StateFlow<List<ClaudeSession>> = _sessions
    private val _online = MutableStateFlow(false)
    val online: StateFlow<Boolean> = _online
    private val gate = DoneGate({ android.os.SystemClock.elapsedRealtime() })
    private var fails = 0

    /** One poll. Does nothing (and clears the panel) unless [on] and both [host] and [token] are valid. */
    suspend fun refresh(on: Boolean, host: String, token: String) {
        val h = validateClaudeHost(host)
        val t = validateClaudeToken(token)
        if (!on || h == null || t == null) { fails = 0; _online.value = false; _sessions.value = emptyList(); return }
        val status = try {
            withContext(Dispatchers.IO) { parseClaudeStatus(httpGet("http://$h/status", bearer = t, timeoutMs = 3_000), android.os.SystemClock.elapsedRealtime()) }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w(TAG, "hub poll failed: ${e.message}")
            null
        }
        if (status == null) {
            if (++fails >= 2) { _online.value = false; _sessions.value = emptyList() }
            return
        }
        fails = 0
        _online.value = true
        _sessions.value = gate.apply(status)
    }
}

const val CLAUDE_POLL_MS = CLAUDE_EVERY_MS
