package com.crushlauncher.ui.settings

import com.crushlauncher.ui.theme.CrushDims
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.CrushType

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import com.crushlauncher.ui.theme.Bezel
import androidx.tv.material3.Text
import com.crushlauncher.apps.AppEntry
import kotlinx.coroutines.android.awaitFrame

data class SettingsSection(val id: String, val title: String, val content: @Composable () -> Unit)

/** Old shortcut ids (from Home) to the section that holds them now, and the sub-screen to open there. */
internal fun resolveSection(id: String?): Pair<String?, String?> = when (id) {
    null -> null to null
    "livestrip", "apps" -> "home" to null
    "tickers", "rows", "feed" -> "home" to id
    "city" -> "general" to "city"
    "appearance" -> "look" to null
    "spotify" -> "music" to null
    else -> id to null
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SettingsScreen(
    allApps: List<AppEntry>,
    initialSectionId: String? = null,
    sections: List<SettingsSection> = defaultSections(allApps),
    onBack: () -> Unit,
) {
    val (sectionId, initialSub) = remember { resolveSection(initialSectionId) }
    val initial = sections.indexOfFirst { it.id == sectionId }.coerceAtLeast(0)
    var selected by remember { mutableIntStateOf(initial) }
    var inContent by remember { mutableStateOf(false) }
    var pendingSub by remember { mutableStateOf(initialSub) } // opens once, only for the section that was asked for
    val titles = remember(sections.size) { List(sections.size) { FocusRequester() } }
    val content = remember { FocusRequester() }
    val index = selected.coerceIn(0, (sections.size - 1).coerceAtLeast(0))

    BackHandler(onBack = onBack)
    // Registered later, so it wins while focus is in the content pane (a sub-screen's own handler wins over this one).
    BackHandler(enabled = inContent) { runCatching { titles[index].requestFocus() } }
    LaunchedEffect(index) { if (index != initial) pendingSub = null }
    LaunchedEffect(Unit) {
        awaitFrame()
        runCatching { if (initialSub != null) content.requestFocus() else titles[initial].requestFocus() }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = CrushDims.ScreenPadding, vertical = CrushSpace.L)) {
        Text("Settings", fontSize = CrushType.Title, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(CrushSpace.M))
        Row(Modifier.fillMaxSize()) {
            // Compact rows so every section fits at 1080p; the rail scrolls with focus if more are added.
            Column(Modifier.fillMaxWidth(0.24f).fillMaxHeight().focusGroup().verticalScroll(rememberScrollState())) {
                RowBase(
                    onClick = onBack,
                    modifier = Modifier.focusProperties { right = content },
                ) { Text("‹ Back", fontSize = CrushType.Body) }
                sections.forEachIndexed { i, s ->
                    RowBase(
                        onClick = { runCatching { content.requestFocus() } },
                        selected = i == index,
                        modifier = Modifier
                            .focusRequester(titles[i])
                            .focusProperties { right = content }
                            .onFocusChanged { if (it.isFocused) selected = i },
                    ) { Text(s.title, fontSize = CrushType.Body) }
                }
            }
            Spacer(Modifier.width(32.dp))
            Bezel(Modifier.fillMaxSize(), radius = 24.dp) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .onFocusChanged { inContent = it.hasFocus }
                        .focusRequester(content)
                        .focusProperties { exit = { if (it == FocusDirection.Left) titles[index] else FocusRequester.Default } }
                        .focusGroup()
                        .verticalScroll(rememberScrollState())
                        .padding(CrushSpace.M),
                ) {
                    key(index) {
                        CompositionLocalProvider(LocalInitialSub provides (if (index == initial) pendingSub else null)) {
                            sections.getOrNull(index)?.content?.invoke()
                        }
                    }
                }
            }
        }
    }
}
