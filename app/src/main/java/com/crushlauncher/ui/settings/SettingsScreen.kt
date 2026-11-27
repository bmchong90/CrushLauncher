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
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.Text
import com.crushlauncher.apps.AppEntry
import kotlinx.coroutines.android.awaitFrame

data class SettingsSection(val id: String, val title: String, val content: @Composable () -> Unit)

/** Old shortcut ids (from Home) to the section that holds them now, and the sub-screen to open there. */
internal fun resolveSection(id: String?): Pair<String?, String?> = when (id) {
    null -> null to null
    "livestrip", "apps" -> "home" to null
    "tickers", "rows", "rows/add", "feed" -> "home" to id
    "updates" -> "system" to null
    "city" -> "home" to "city"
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
    var subs by remember { mutableIntStateOf(0) } // open sub-screens; they nest (Rows > Add row)
    val subOpen = subs > 0
    val scroll = rememberScrollState()
    var pendingSub by remember { mutableStateOf(initialSub) } // opens once, only for the section that was asked for
    val titles = remember(sections.size) { List(sections.size) { FocusRequester() } }
    val content = remember { FocusRequester() }
    val index = selected.coerceIn(0, (sections.size - 1).coerceAtLeast(0))

    BackHandler(onBack = onBack)
    // Registered later, so it wins while focus is in the content pane (a sub-screen's own handler wins over this one).
    BackHandler(enabled = inContent) { runCatching { titles[index].requestFocus() } }
    LaunchedEffect(index) { if (index != initial) pendingSub = null }
    // A new page starts at its title; BACK's focus restore scrolls to the row you left, after this.
    LaunchedEffect(index, subs) { scroll.scrollTo(0) }
    LaunchedEffect(Unit) {
        awaitFrame()
        runCatching { if (initialSub != null) content.requestFocus() else titles[initial].requestFocus() }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = CrushDims.ScreenPadding, vertical = CrushSpace.L)) {
        Text("Settings", fontSize = CrushType.Heading, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = CrushSpace.M))
        Spacer(Modifier.height(CrushSpace.M))
        Row(Modifier.fillMaxSize()) {
            // Compact rows so every section fits at 1080p; the rail scrolls with focus if more are added.
            Column(Modifier.fillMaxWidth(0.24f).fillMaxHeight().focusGroup().verticalScroll(rememberScrollState())) {
                sections.forEachIndexed { i, s ->
                    RowBase(
                        onClick = { runCatching { content.requestFocus() } },
                        selected = inContent && i == index, // a quiet "you are here" mark only while focus is in the page; never beside a focused rail row
                        modifier = Modifier
                            .focusRequester(titles[i])
                            .focusProperties { right = content }
                            .onFocusChanged { if (it.isFocused) selected = i },
                    ) { Text(s.title, fontSize = CrushType.Label) }
                }
            }
            Spacer(Modifier.width(CrushSpace.L))
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.04f))) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .onFocusChanged { inContent = it.hasFocus }
                        .focusRequester(content)
                        .focusProperties { exit = { if (it == FocusDirection.Left) titles[index] else FocusRequester.Default } }
                        .focusGroup()
                        .verticalScroll(scroll)
                        .padding(CrushSpace.M),
                ) {
                    key(index) {
                        // Re-entering from the rail returns to the row you left; per section, so a stale pinned row never outlives its page.
                        Box(Modifier.focusRestorer()) {
                            CompositionLocalProvider(
                                LocalInitialSub provides (if (index == initial) pendingSub else null),
                                LocalSubOpen provides { subs += if (it) 1 else -1 },
                            ) {
                                Column {
                                    if (!subOpen) sections.getOrNull(index)?.let { SectionTitle(it.title) }
                                    sections.getOrNull(index)?.content?.invoke()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
