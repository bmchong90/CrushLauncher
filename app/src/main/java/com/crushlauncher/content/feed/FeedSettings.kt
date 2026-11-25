package com.crushlauncher.content.feed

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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.Switch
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
    val addFocus = remember { FocusRequester() }

    fun save(list: List<FeedSource>) = scope.launch { prefs.setString("feed.sources", encodeSources(list)) }
    fun move(i: Int, d: Int) {
        if (i + d in sources.indices) save(sources.toMutableList().apply { add(i + d, removeAt(i)) })
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Switch(checked = on, onCheckedChange = { v -> scope.launch { prefs.setString("feed.enabled", v.toString()) } })
            Text("Show the news feed on Home", fontSize = 16.sp)
        }

        Spacer(Modifier.height(8.dp))
        Text("Sources", fontSize = 22.sp)
        // Up/Down stay on screen (no-ops at the ends) and rows are keyed, so focus follows a moved source.
        sources.forEachIndexed { i, s ->
            key(s.id) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${s.name} (${s.type})", fontSize = 16.sp, modifier = Modifier.width(300.dp), maxLines = 1)
                    Button(onClick = { move(i, -1) }) { Text("Up", fontSize = 14.sp) }
                    Button(onClick = { move(i, 1) }) { Text("Down", fontSize = 14.sp) }
                    Button(onClick = {
                        save(sources - s)
                        runCatching { addFocus.requestFocus() } // this row is about to vanish
                    }) { Text("Remove", fontSize = 14.sp) }
                }
            }
        }
        if (sources.isEmpty()) Text("No sources", fontSize = 14.sp)

        Spacer(Modifier.height(8.dp))
        Text("Add source", fontSize = 22.sp)
        Button(onClick = { type = FEED_TYPES[(FEED_TYPES.indexOf(type) + 1) % FEED_TYPES.size]; status = "" }) {
            Text("Type: $type (press to change)", fontSize = 14.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Field(name, { name = it }, "Name", Modifier.width(200.dp))
            Field(value, { value = it }, HINTS.getValue(type), Modifier.width(360.dp))
            Button(onClick = {
                val v = value.trim()
                if (v.isEmpty() || (type == "rss" && !v.startsWith("http"))) {
                    status = "Enter a value" + if (type == "rss") " starting with http" else ""
                    return@Button
                }
                save(sources + FeedSource(UUID.randomUUID().toString(), name.trim().ifEmpty { v }, type, v))
                name = ""; value = ""; status = "Added"
            }, modifier = Modifier.focusRequester(addFocus)) { Text("Add", fontSize = 14.sp) }
        }
        if (status.isNotEmpty()) Text(status, fontSize = 14.sp)
        Button(onClick = { save(DEFAULT_FEED_SOURCES) }) { Text("Reset to defaults", fontSize = 14.sp) }
    }
}
