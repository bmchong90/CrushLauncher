package com.crushlauncher.ui.settings

import com.crushlauncher.BuildConfig
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushDims
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.CrushType

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.crushlauncher.apps.AppEntry
import kotlinx.coroutines.android.awaitFrame

data class SettingsSection(val id: String, val title: String, val icon: ImageVector? = null, val content: @Composable () -> Unit)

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

private val RailFocus = Color.White.copy(alpha = 0.16f) // as a focused row
private val RailHere = Color.White.copy(alpha = 0.07f) // the open section, while focus is in its page

@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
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
    var inRail by remember { mutableStateOf(false) }
    var subs by remember { mutableIntStateOf(0) } // open sub-screens; they nest (Rows > Add row)
    val subOpen = subs > 0
    val scroll = rememberScrollState()
    var pendingSub by remember { mutableStateOf(initialSub) } // opens once, only for the section that was asked for
    val titles = remember(sections.size) { List(sections.size) { FocusRequester() } }
    val content = remember { FocusRequester() }
    val index = selected.coerceIn(0, (sections.size - 1).coerceAtLeast(0))
    val density = LocalDensity.current
    val margin = remember(density) { MarginSpec(with(density) { 96.dp.toPx() }) }
    val rise = with(density) { 14.dp.roundToPx() }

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

    // One sliding highlight behind the rail instead of a fill per row: it glides to the focused section.
    var railRowH by remember { mutableIntStateOf(0) }
    val railY by animateFloatAsState(index * railRowH.toFloat(), CrushMotion.snap(), label = "rail-y")
    val railFill by animateColorAsState(if (inRail) RailFocus else if (inContent) RailHere else Color.Transparent, CrushMotion.fade(160), label = "rail-fill")

    Column(
        Modifier.fillMaxSize()
            .padding(horizontal = CrushDims.ScreenPadding, vertical = CrushSpace.L),
    ) {
        Text("Settings", fontSize = CrushType.Heading, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = CrushSpace.M))
        Spacer(Modifier.height(CrushSpace.M))
        Row(Modifier.fillMaxSize()) {
            // Compact rows so every section fits at 1080p; the rail scrolls with focus if more are added.
            Column(Modifier.fillMaxWidth(0.24f).fillMaxHeight()) {
                Column(
                    Modifier.fillMaxWidth().weight(1f)
                        .onFocusChanged { inRail = it.hasFocus }
                        .focusGroup()
                        .verticalScroll(rememberScrollState())
                        .drawBehind {
                            if (railRowH > 0) drawRoundRect(railFill, Offset(0f, railY), Size(size.width, railRowH.toFloat()), CornerRadius(8.dp.toPx()))
                        },
                ) {
                    sections.forEachIndexed { i, s ->
                        val lit = i == index && (inRail || inContent)
                        val ink by animateColorAsState(if (lit) CrushColors.Text else CrushColors.TextDim, CrushMotion.fade(160), label = "rail-ink")
                        RowBase(
                            onClick = { runCatching { content.requestFocus() } },
                            fill = false,
                            modifier = Modifier
                                .then(if (i == 0) Modifier.onSizeChanged { railRowH = it.height } else Modifier)
                                .focusRequester(titles[i])
                                .focusProperties { right = content }
                                .onFocusChanged { if (it.isFocused) selected = i },
                        ) {
                            s.icon?.let { Icon(it, null, Modifier.size(18.dp), tint = ink) }
                            Text(s.title, fontSize = CrushType.Label, color = ink)
                        }
                    }
                }
                Text(
                    text = "v${BuildConfig.VERSION_NAME}",
                    modifier = Modifier.padding(start = CrushSpace.M, top = CrushSpace.M, bottom = CrushSpace.S),
                    fontSize = CrushType.Caption,
                    color = CrushColors.TextDim,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(CrushSpace.L))
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.04f))) {
                // Focus scrolls the page only as far as keeps the focused row clear of the faded edges.
                CompositionLocalProvider(LocalBringIntoViewSpec provides margin) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .onFocusChanged { inContent = it.hasFocus }
                            .focusRequester(content)
                            .focusProperties { exit = { if (it == FocusDirection.Left) titles[index] else FocusRequester.Default } }
                            .focusGroup()
                            .fadeEdges(scroll, 28.dp)
                            .verticalScroll(scroll)
                            .padding(CrushSpace.M),
                    ) {
                        // A new section rises in softly; the old one just fades, quickly.
                        AnimatedContent(
                            index,
                            transitionSpec = {
                                (fadeIn(CrushMotion.fade(260)) + slideInVertically(CrushMotion.fade(340)) { rise }) togetherWith
                                    fadeOut(CrushMotion.fade(90)) using SizeTransform(clip = false)
                            },
                            contentAlignment = Alignment.TopStart,
                            label = "section",
                        ) { i ->
                            val leaving = transition.targetState == EnterExitState.PostExit
                            // Focus never lands in the page that is fading out.
                            Box(Modifier.focusProperties { enter = { if (leaving) FocusRequester.Cancel else FocusRequester.Default } }.focusGroup()) {
                                // Re-entering from the rail returns to the row you left; per section, so a stale pinned row never outlives its page.
                                Box(Modifier.focusRestorer()) {
                                    CompositionLocalProvider(
                                        LocalInitialSub provides (if (i == initial) pendingSub else null),
                                        LocalSubOpen provides { subs += if (it) 1 else -1 },
                                    ) {
                                        Column {
                                            AnimatedVisibility(
                                                !subOpen,
                                                enter = fadeIn(CrushMotion.fade()) + expandVertically(CrushMotion.snap()),
                                                exit = fadeOut(CrushMotion.fade(90)) + shrinkVertically(CrushMotion.snap()),
                                            ) { sections.getOrNull(i)?.let { SectionTitle(it.title) } }
                                            sections.getOrNull(i)?.content?.invoke()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Keeps the focused row at least [margin] px inside the pane (less if the row is too tall for that), scrolling with a soft spring. */
@OptIn(ExperimentalFoundationApi::class)
private class MarginSpec(private val margin: Float) : BringIntoViewSpec {
    override val scrollAnimationSpec get() = spring<Float>(dampingRatio = 1f, stiffness = 380f)
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val m = minOf(margin, (containerSize - size) / 2).coerceAtLeast(0f)
        return when {
            offset < m -> offset - m
            offset + size > containerSize - m -> offset + size - (containerSize - m)
            else -> 0f
        }
    }
}

/** Rows fade out at the pane's top and bottom edges instead of being cut, each edge only while there is more to scroll that way. */
private fun Modifier.fadeEdges(scroll: ScrollState, edge: Dp) = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val e = edge.toPx()
        val top = (scroll.value / e).coerceIn(0f, 1f)
        val bottom = ((scroll.maxValue - scroll.value) / e).coerceIn(0f, 1f)
        if (top > 0f) drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = top), 1f to Color.Transparent, endY = e), size = Size(size.width, e), blendMode = BlendMode.DstOut)
        if (bottom > 0f) drawRect(
            Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black.copy(alpha = bottom), startY = size.height - e, endY = size.height),
            Offset(0f, size.height - e), Size(size.width, e), blendMode = BlendMode.DstOut,
        )
    }
