package com.crushlauncher.content.feed

import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.theme.CrushButton
import com.crushlauncher.ui.theme.CrushSwitch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.widgets.Field
import kotlinx.coroutines.launch
import java.util.UUID

private val HINTS = mapOf(
    "rss" to "Feed URL, https://...",
    "bluesky" to "Handle, e.g. bsky.app, or whats-hot",
    "reddit" to "Subreddit, e.g. worldnews",
)

@Composable
fun FeedSettings() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val on = prefs.string("feed.enabled", "false").collectAsState("false").value == "true"
    val sources = parseSources(prefs.string("feed.sources", DEFAULT_SOURCES_JSON).collectAsState(DEFAULT_SOURCES_JSON).value)

    var type by remember { mutableStateOf("rss") }
    var name by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    val focus = LocalFocusManager.current

    fun save(list: List<FeedSource>) = scope.launch { prefs.setString("feed.sources", encodeSources(list)) }
    fun move(i: Int, d: Int) {
        if (i + d in sources.indices) save(sources.toMutableList().apply { add(i + d, removeAt(i)) })
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CrushSwitch(checked = on, onCheckedChange = { v -> scope.launch { prefs.setString("feed.enabled", v.toString()) } })
            Text("Show the news feed on Home", fontSize = CrushType.Body)
        }

        Spacer(Modifier.height(8.dp))
        Text("Sources", fontSize = CrushType.Heading)
        // Up/Down stay on screen (no-ops at the ends) and rows are keyed, so focus follows a moved source.
        sources.forEachIndexed { i, s ->
            key(s.id) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${s.name} (${s.type})", fontSize = CrushType.Body, modifier = Modifier.width(300.dp), maxLines = 1)
                    CrushButton(onClick = { move(i, -1) }) { Text("Up", fontSize = CrushType.Label) }
                    CrushButton(onClick = { move(i, 1) }) { Text("Down", fontSize = CrushType.Label) }
                    CrushButton(onClick = {
                        focus.moveFocus(FocusDirection.Up) // this row is about to vanish; the Add form may be off screen
                        save(sources - s)
                    }) { Text("Remove", fontSize = CrushType.Label) }
                }
            }
        }
        if (sources.isEmpty()) Text("No sources", fontSize = CrushType.Label)

        Spacer(Modifier.height(8.dp))
        Text("Add source", fontSize = CrushType.Heading)
        CrushButton(onClick = { type = FEED_TYPES[(FEED_TYPES.indexOf(type) + 1) % FEED_TYPES.size]; status = "" }) {
            Text("Type: $type (press to change)", fontSize = CrushType.Label)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Field(name, { name = it }, "Name", Modifier.width(200.dp))
            Field(value, { value = it }, HINTS.getValue(type), Modifier.width(420.dp))
        }
        CrushButton(onClick = {
            val v = value.trim()
            if (v.isEmpty() || (type == "rss" && !v.startsWith("http"))) {
                status = "Enter a value" + if (type == "rss") " starting with http" else ""
                return@CrushButton
            }
            save(sources + FeedSource(UUID.randomUUID().toString(), name.trim().ifEmpty { v }, type, v))
            name = ""; value = ""; status = "Added"
        }) { Text("Add", fontSize = CrushType.Label) }
        if (status.isNotEmpty()) Text(status, fontSize = CrushType.Label)
        CrushButton(onClick = { save(DEFAULT_FEED_SOURCES) }) { Text("Reset to defaults", fontSize = CrushType.Label) }
    }
}
