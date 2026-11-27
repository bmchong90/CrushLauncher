package com.crushlauncher.content.feed

import androidx.activity.compose.BackHandler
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
import com.crushlauncher.ui.settings.ChoiceRow
import com.crushlauncher.ui.settings.SettingsGroup
import com.crushlauncher.ui.settings.ToggleRow
import com.crushlauncher.ui.settings.rememberPrefs
import com.crushlauncher.ui.settings.SegmentedRow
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

private val TYPE_LABELS = listOf("RSS", "Bluesky", "Reddit") // same order as FEED_TYPES

private fun categoryOf(s: FeedSource) = s.category.ifEmpty { OTHER }

/** The on/off switch for the whole feed is on the News row; here each category (and each source) can also be hidden. */
@Composable
internal fun FeedSourcesScreen(nav: SubNav, back: String? = null) {
    val prefs = rememberPrefs()
    val scope = rememberCoroutineScope()
    val sources = parseSources(prefs.string("feed.sources", DEFAULT_SOURCES_JSON).collectAsState(DEFAULT_SOURCES_JSON).value, all = true)
    var type by remember { mutableStateOf("rss") }
    var category by remember { mutableStateOf(OTHER) }
    var name by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }

    fun save(list: List<FeedSource>) = scope.launch { prefs.setString("feed.sources", encodeSources(list)) }

    val used = sources.map(::categoryOf).distinct()
    val groups = (FEED_CATEGORIES.filter { it in used } + used.filter { it !in FEED_CATEGORIES && it != OTHER } + listOfNotNull(OTHER.takeIf { it in used }))

    nav.Screen("News sources") {
        if (back != null) BackHandler { nav.open(back) } // registered after Screen's own, so it wins
        if (sources.isEmpty()) Note("No sources")
        groups.forEach { cat ->
            val members = sources.filter { categoryOf(it) == cat }
            SettingsGroup(cat) {
                ToggleRow("Show", members.any { it.enabled }, { on -> save(sources.map { if (categoryOf(it) == cat) it.copy(enabled = on) else it }) })
                ReorderList(
                    members, { it.id }, { "${it.name} (${it.type})" + if (it.enabled) "" else " - off" },
                    { new -> val next = new.iterator(); save(sources.map { if (categoryOf(it) == cat) next.next() else it }) }, // keeps the other groups where they are
                    menu = { s ->
                        listOf(
                            (if (s.enabled) "Hide" else "Show") to { save(sources.map { if (it.id == s.id) it.copy(enabled = !it.enabled) else it }) },
                            "Remove" to { save(sources - s) },
                        )
                    },
                    fallback = nav.back,
                )
            }
        }
        Note("OK picks a source up to move it. Hold OK to hide or remove it.")
        GroupLabel("Add source")
        SegmentedRow("Type", TYPE_LABELS, FEED_TYPES.indexOf(type).coerceAtLeast(0), { type = FEED_TYPES[it]; status = "" })
        val choices = FEED_CATEGORIES + OTHER
        ChoiceRow("Category", category, { category = choices[(choices.indexOf(category) + 1) % choices.size] })
        CrushField(name, { name = it }, "Name", Modifier.fillMaxWidth())
        CrushField(value, { value = it }, HINTS.getValue(type), Modifier.fillMaxWidth())
        ActionRow("Add", {
            val v = value.trim()
            if (v.isEmpty() || (type == "rss" && !v.startsWith("https://"))) {
                status = "Enter a value" + if (type == "rss") " starting with https://" else ""
                return@ActionRow
            }
            save(sources + FeedSource(UUID.randomUUID().toString(), name.trim().ifEmpty { v }, type, v, if (category == OTHER) "" else category))
            name = ""; value = ""; status = "Added"
        }, chevron = false)
        if (status.isNotEmpty()) Note(status)
        ActionRow("Reset to defaults", { save(DEFAULT_FEED_SOURCES) }, chevron = false)
    }
}
