package com.crushlauncher.content.tvprovider

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.tv.material3.Text
import com.crushlauncher.content.ContentItem
import com.crushlauncher.content.ContentRow
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.settings.SwitchRow
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushListItem
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.CrushSwitch
import com.crushlauncher.ui.theme.CrushType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

const val HERO_ON = "hero.highlights"
const val HERO_WATCH_NEXT = "hero.watchNext"
const val HERO_SECONDS = "hero.seconds"
const val HERO_DISABLED_APPS = "hero.disabledApps"
internal val HERO_SECOND_CHOICES = listOf(10, 20, 40, 0) // 0 = never

/** The preview area's settings. [seconds] 0 = never rotate. */
data class HeroPrefs(
    val on: Boolean = true,
    val watchNext: Boolean = false,
    val seconds: Int = 20,
    val disabledApps: Set<String> = emptySet(),
)

private val strings = ListSerializer(String.serializer())

fun heroPrefsFlow(prefs: Prefs): Flow<HeroPrefs> = combine(
    prefs.string(HERO_ON, "true"), prefs.string(HERO_WATCH_NEXT, "false"),
    prefs.string(HERO_SECONDS, "20"), prefs.string(HERO_DISABLED_APPS, "[]"),
) { on, wn, sec, off ->
    HeroPrefs(
        on == "true", wn == "true", sec.toIntOrNull()?.takeIf { it in HERO_SECOND_CHOICES } ?: 20,
        runCatching { Json.decodeFromString(strings, off) }.getOrDefault(emptyList()).toSet(),
    )
}

/**
 * What the preview area shows while no content card is focused: items with an image, from apps that are switched on.
 * Continue watching (when [watchNext]) comes first. Android TV gives no "date added" for other apps' programs, so a
 * higher preview-program _id (the tail of the item id) stands for "published more recently". Up to [perApp] per app,
 * apps interleaved round-robin so none dominates, at most [cap] in all.
 */
fun pickHighlights(rows: List<ContentRow>, watchNext: Boolean, disabledApps: Set<String>, perApp: Int = 5, cap: Int = 15): List<ContentItem> {
    fun ok(i: ContentItem) = i.imageUrl != null && i.appPackage != null && i.appPackage !in disabledApps
    val resume = if (watchNext) rows.filter { it.id == "tv-watch-next" }.flatMap { it.items }.filter(::ok).take(perApp) else emptyList()
    val published = rows.filter { it.id != "tv-watch-next" }.flatMap { it.items }.filter(::ok)
        .sortedByDescending { it.id.substringAfterLast(':').toLongOrNull() ?: 0L }
        .groupBy { it.appPackage }.values // groupBy keeps first-seen order: the app with the newest item leads
        .map { it.take(perApp) }
    val mixed = (0 until perApp).flatMap { n -> published.mapNotNull { it.getOrNull(n) } }
    return (resume + mixed).distinctBy { it.id }.take(cap)
}

@Composable
fun rememberHeroPrefs(): HeroPrefs {
    val context = LocalContext.current
    return remember { heroPrefsFlow(Prefs(context)) }.collectAsState(HeroPrefs()).value
}

/** Settings > Preview area: what the big banner shows while an app is focused. */
@Composable
fun PreviewSettings() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val hero = rememberHeroPrefs()
    val rowPrefs by remember { settingsFlow(prefs) }.collectAsState(ChannelPrefs())
    var apps by remember { mutableStateOf(emptyMap<String, String>()) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            apps = appLabels(context, readPublishers(context, readChannels(context)))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs)) {
        Text("Preview area", fontSize = CrushType.Heading)
        Text("Apps decide what they publish; you only choose which of them can appear here.", fontSize = CrushType.Label, color = CrushColors.TextDim)
        SwitchRow(HERO_ON, "Show new from my apps", "Off leaves just the wallpaper behind the rows.")
        SwitchRow(HERO_WATCH_NEXT, "Include Continue watching", "Shows what you started, ahead of the new items.", default = false)
        Text("Change every", fontSize = CrushType.Heading, modifier = Modifier.padding(top = CrushSpace.M))
        HERO_SECOND_CHOICES.forEach { s ->
            CrushListItem(
                selected = s == hero.seconds,
                onClick = { scope.launch { prefs.setString(HERO_SECONDS, s.toString()) } },
                headlineContent = { Text(if (s == 0) "Never" else "$s seconds", fontSize = CrushType.Body) },
                trailingContent = { if (s == hero.seconds) Text("Selected", fontSize = CrushType.Label) },
            )
        }
        val shown = apps.filterKeys { it !in rowPrefs.disabledApps }.entries.sortedBy { it.value.lowercase() }
        if (shown.isNotEmpty()) Text("Apps", fontSize = CrushType.Heading, modifier = Modifier.padding(top = CrushSpace.M))
        shown.forEach { (pkg, label) ->
            val on = pkg !in hero.disabledApps
            CrushListItem(
                selected = false,
                onClick = {
                    scope.launch {
                        val off = heroPrefsFlow(prefs).first().disabledApps
                        prefs.setString(HERO_DISABLED_APPS, Json.encodeToString(strings, (if (on) off + pkg else off - pkg).toList()))
                    }
                },
                headlineContent = { Text(label, fontSize = CrushType.Body) },
                trailingContent = { CrushSwitch(checked = on, onCheckedChange = null) },
            )
        }
    }
}
