package com.crushlauncher.content.feed

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.settings.ActionRow
import com.crushlauncher.ui.settings.rememberPrefs
import com.crushlauncher.ui.settings.ChoiceRow
import com.crushlauncher.ui.settings.GroupLabel
import com.crushlauncher.ui.settings.Note
import com.crushlauncher.ui.settings.ReorderList
import com.crushlauncher.ui.settings.Screen
import com.crushlauncher.ui.settings.SubNav
import com.crushlauncher.ui.theme.CrushField
import kotlinx.coroutines.launch
import java.util.UUID

private val HINTS = mapOf(
    "rss" to "Feed URL, https://...",
    "bluesky" to "Handle, e.g. bsky.app, or whats-hot",
    "reddit" to "Subreddit, e.g. worldnews",
)

/** Settings sub-screen: the feed sources (reorderable) and an Add form. The on/off switch lives on the Home page. */
@Composable
internal fun FeedSourcesScreen(nav: SubNav) {
    val prefs = rememberPrefs()
    val scope = rememberCoroutineScope()
    val sources = parseSources(prefs.string("feed.sources", DEFAULT_SOURCES_JSON).collectAsState(DEFAULT_SOURCES_JSON).value)
    var type by remember { mutableStateOf("rss") }
    var name by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }

    fun save(list: List<FeedSource>) = scope.launch { prefs.setString("feed.sources", encodeSources(list)) }

    nav.Screen("Feed sources") {
        if (sources.isEmpty()) Note("No sources")
        ReorderList(
            sources, { it.id }, { "${it.name} (${it.type})" }, { save(it) },
            menu = { s -> listOf("Remove" to { save(sources - s) }) },
            fallback = nav.back,
        )
        Note("OK picks a source up to move it. Hold OK to remove it.")
        GroupLabel("Add source")
        ChoiceRow("Type", type, { type = FEED_TYPES[(FEED_TYPES.indexOf(type) + 1) % FEED_TYPES.size]; status = "" })
        CrushField(name, { name = it }, "Name", Modifier.fillMaxWidth())
        CrushField(value, { value = it }, HINTS.getValue(type), Modifier.fillMaxWidth())
        ActionRow("Add", {
            val v = value.trim()
            if (v.isEmpty() || (type == "rss" && !v.startsWith("https://"))) {
                status = "Enter a value" + if (type == "rss") " starting with https://" else ""
                return@ActionRow
            }
            save(sources + FeedSource(UUID.randomUUID().toString(), name.trim().ifEmpty { v }, type, v))
            name = ""; value = ""; status = "Added"
        }, chevron = false)
        if (status.isNotEmpty()) Note(status)
        ActionRow("Reset to defaults", { save(DEFAULT_FEED_SOURCES) }, chevron = false)
    }
}
