package com.crushlauncher.ui.widgets

const val PREF_ACTIVITY_OVERLAY = "activity.overlay"
internal const val PREF_DECISION_PREVIEW = "activity.decisionPreview"
private val readingWords = Regex("\\S+")

/** Allow time to notice the island, read the visible text and scan each answer. */
internal fun previewHoldMs(question: String, choices: List<String>): Long {
    val lines = listOf(question) + choices.take(2)
    val reading = lines.sumOf { line ->
        // Character count also accounts for long labels and languages without word spaces.
        maxOf(readingWords.findAll(line).count() * 300L, line.codePointCount(0, line.length) * 50L)
    }
    return (4500L + reading + (lines.size - 1) * 600L).coerceIn(6000L, 15000L)
}

data class ActivityDecision(val id: String, val question: String?, val options: List<String> = emptyList()) {
    fun forPreview(mode: String): ActivityDecision? = when {
        question.isNullOrBlank() -> null
        mode == "choices" -> this
        mode == "question" -> copy(options = emptyList())
        else -> null
    }
}
internal enum class OverlayMode(val label: String, val value: String, val detail: String) {
    Smart("Smart", "smart", "Decisions and brief completions"),
    Always("Always on", "live", "Also show work in progress"),
    Hidden("Hidden", "off", "Only show activity on Home");

    companion object {
        fun stored(value: String) = entries.firstOrNull { it.value == value } ?: Smart
    }
}

internal fun overlayEnabled(on: String, mode: String, host: String, token: String, allowed: Boolean) =
    allowed && on == "1" && (mode == OverlayMode.Smart.value || mode == OverlayMode.Always.value) &&
        validateClaudeHost(host) != null && validateClaudeToken(token) != null

internal const val COMPLETION_MS = 8_000L

/** Outside Home, only a filtered, structured decision may carry additional text. */
internal data class ActivityAlert(val source: ActivitySource, val state: ClaudeState, val count: Int, val preview: ActivityDecision? = null) {
    val label: String get() = when (state) {
        ClaudeState.NeedsInput -> if (count == 1) "Needs input" else "$count need input"
        ClaudeState.Done -> if (count == 1) "Done" else "$count done"
        ClaudeState.Working -> "$count working"
        ClaudeState.Idle -> ""
    }
}

private fun ClaudeSession.active() = state == ClaudeState.Working || state == ClaudeState.NeedsInput || agents.any { it.running }
private fun ClaudeSession.identity() = source to id
private fun ClaudeSession.requestIdentity() = Triple(source, id, decision?.id)

/** Keep a baseline across background polls. Never replay earlier completions on leaving Home. */
internal class ActivityAlerts(initial: List<ClaudeSession>, private val previewMode: String = "status") {
    // Keep identities here so the overlay only receives the source to highlight.
    private var pending = emptySet<Triple<ActivitySource, String, String?>>()
    private var showing = emptyMap<ActivitySource, Triple<ActivitySource, String, String?>>()
    var newRequest: ActivitySource? = null
        private set
    private var active = initial.filter { it.active() }.map { it.identity() }.toSet()
    private var completion = emptyList<ActivityAlert>()
    private var completedKeys = emptySet<Pair<ActivitySource, String>>()
    private var expires = 0L

    fun update(sessions: List<ClaudeSession>, live: Boolean, now: Long): List<ActivityAlert> {
        val requests = sessions.filter { it.state == ClaudeState.NeedsInput }
        val incoming = requests.firstOrNull { it.requestIdentity() !in pending }
        newRequest = incoming?.source
        pending = requests.map { it.requestIdentity() }.toSet()
        val working = sessions.filter { it.active() }
        val finished = sessions.filter { it.state == ClaudeState.Done && !it.active() && it.identity() in active }
        active = working.map { it.identity() }.toSet()
        if (requests.isNotEmpty()) {
            completion = emptyList()
            val bySource = requests.groupBy { it.source }.mapValues { (source, group) ->
                incoming?.takeIf { it.source == source }
                    ?: group.firstOrNull { it.requestIdentity() == showing[source] }
                    ?: group.first()
            }
            showing = bySource.mapValues { it.value.requestIdentity() }
            return requests.alert(ClaudeState.NeedsInput).map { alert ->
                val request = bySource.getValue(alert.source)
                alert.copy(preview = request.decision?.forPreview(previewMode))
            }
        }
        showing = emptyMap()
        if (finished.isNotEmpty()) {
            completion = finished.alert(ClaudeState.Done)
            completedKeys = finished.map { it.identity() }.toSet()
            expires = now + COMPLETION_MS
        }
        if (now >= expires || active.any { it in completedKeys }) completion = emptyList()
        if (completion.isNotEmpty()) return completion
        return if (live && working.isNotEmpty()) working.alert(ClaudeState.Working) else emptyList()
    }

    private fun List<ClaudeSession>.alert(state: ClaudeState) =
        groupingBy { it.source }.eachCount().entries.sortedBy { it.key.ordinal }
            .map { (source, count) -> ActivityAlert(source, state, count) }
}
