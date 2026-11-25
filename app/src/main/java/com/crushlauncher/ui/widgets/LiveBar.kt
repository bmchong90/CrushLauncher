package com.crushlauncher.ui.widgets

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.paddingFromBaseline
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Icon
import com.crushlauncher.media.Music
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushDims
import com.crushlauncher.ui.theme.CrushIcons
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.glass
import com.crushlauncher.update.UpdateBadge

private val CompactH = 64.dp
private val ExpandedH = 128.dp

/** One text line of the strip's shared grid: [baseline] is the distance from the line's top to its text baseline. */
class StripLine(val height: Dp, val baseline: Dp)

/**
 * The line metrics every group in the bar shares, so baselines match across clock, weather, music and tickers.
 * Compact: two lines. Expanded: a caption line, a main line and a bottom line. A group stacks exactly these lines,
 * so its height (and with it the top and bottom inset in the bar) is the same everywhere.
 */
object StripGrid {
    val Line1 = StripLine(24.dp, 19.dp)
    val Line2 = StripLine(18.dp, 13.dp)
    val Top = StripLine(20.dp, 14.dp)
    val Main = StripLine(40.dp, 29.dp)
    val Bottom = StripLine(28.dp, 18.dp)
}

/** Puts a text's baseline on [line]'s baseline and gives it the line's height. */
fun Modifier.onLine(line: StripLine) = paddingFromBaseline(top = line.baseline, bottom = line.height - line.baseline)

/** For a non-text item (icon, button) sharing [line]: centred on the line's height. */
fun Modifier.onLineCentered(line: StripLine) = height(line.height).wrapContentHeight(Alignment.CenterVertically)

/** The strip's shared state: expanded while focus is anywhere inside, and the last stop that had focus. */
class StripState {
    var expanded by mutableStateOf(false)
    var extra: State<Float> = mutableStateOf(0f) // 0..1, rises a moment after expanding: the extra content's alpha
    var openSection: (String) -> Unit = {}
    /** True while focus is on the music stop or its buttons: the buttons are only reachable from there, so DOWN from any other stop leaves the strip. */
    var inMusic = false
    internal var last: String? = null
    internal val stops = HashMap<String, FocusRequester>()
}

val LocalStrip = staticCompositionLocalOf { StripState() }

fun Modifier.stripExtra(strip: StripState) = graphicsLayer { alpha = strip.extra.value }

/**
 * One focus stop of the strip: a soft fill when focused, no stroke. [track] stops are what UP from the article lands on
 * (the last used one); the others (the player buttons) only exist while expanded.
 */
@Composable
fun StripStop(
    id: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    track: Boolean = true,
    padding: Dp = 8.dp,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    val strip = LocalStrip.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val fill by animateColorAsState(if (focused) Color.White.copy(alpha = 0.12f) else Color.Transparent, CrushMotion.fade(120), label = "stop")
    val requester = remember { FocusRequester() }
    if (track) DisposableEffect(id) {
        strip.stops[id] = requester
        onDispose { strip.stops.remove(id); if (strip.last == id) strip.last = null }
    }
    val gate = if (track) Modifier else Modifier.focusProperties { canFocus = strip.inMusic } // untracked: the player buttons
    Box(
        modifier.then(gate).clip(RoundedCornerShape(16.dp)).drawBehind { drawRect(fill) }
            .focusRequester(requester)
            .onFocusChanged { if (track && it.hasFocus) strip.last = id }
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(horizontal = padding, vertical = if (padding == 0.dp) 0.dp else 6.dp),
        content = { content(focused) },
    )
}

/** A round icon stop (the player buttons). [quiet] (All apps, Settings): a small dim glyph that only lights up on focus. */
@Composable
fun StripIcon(id: String, icon: ImageVector, description: String, onClick: () -> Unit, track: Boolean = true, size: Dp = 40.dp, quiet: Boolean = false) {
    StripStop(id, onClick, Modifier.size(size), track, padding = 0.dp) { focused ->
        val tint by animateColorAsState(if (!quiet || focused) CrushColors.Text else CrushColors.TextDim.copy(alpha = 0.55f), CrushMotion.fade(120), label = "icon-tint")
        Icon(icon, description, Modifier.align(Alignment.Center).size(if (quiet) 18.dp else size * 0.55f), tint = tint)
    }
}

private fun barShape(e: State<Float>) = object : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = minOf(size.height / 2, with(density) { lerp(32.dp.toPx(), 24.dp.toPx(), e.value) })
        return Outline.Rounded(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r)))
    }
}

/**
 * The glass island at the top of Home. Compact, it is one line; while focus is anywhere inside it grows to about twice
 * the height and every widget shows more. It reports only the compact height to its parent and overflows downward over
 * the empty top of the open area, so nothing below it moves. [visible] false collapses it (and the space) away.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun LiveBar(
    visible: Boolean,
    showStrip: Boolean,
    onOpenAllApps: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenSection: (String) -> Unit,
) {
    val strip = remember { StripState() }
    strip.openSection = onOpenSection
    val shown = animateFloatAsState(if (visible) 1f else 0f, CrushMotion.fade(), label = "strip-visible")
    val gone by remember { derivedStateOf { shown.value <= 0f } }
    LaunchedEffect(visible) { if (!visible) strip.expanded = false }
    if (gone && !visible) return
    val e = animateFloatAsState(if (strip.expanded) 1f else 0f, CrushMotion.snap(), label = "strip-expand")
    strip.extra = animateFloatAsState(if (strip.expanded) 1f else 0f, tween(160, delayMillis = if (strip.expanded) 60 else 0), label = "strip-extra")
    val shape = remember(e) { barShape(e) }
    CompositionLocalProvider(LocalStrip provides strip) {
        Box(
            Modifier.fillMaxWidth().zIndex(1f).graphicsLayer { alpha = shown.value }
                .padding(horizontal = CrushDims.ScreenPadding)
                .layout { m, c ->
                    val top = CrushSpace.M.roundToPx()
                    val h = lerp(CompactH.toPx(), ExpandedH.toPx(), e.value).toInt()
                    val p = m.measure(Constraints.fixed(c.maxWidth, h))
                    layout(p.width, ((top + CompactH.roundToPx()) * shown.value).toInt()) { p.place(0, top) }
                }
                .glass(shape, Color.Black.copy(alpha = 0.4f))
                .onFocusChanged { strip.expanded = it.hasFocus }
                .focusProperties {
                    enter = {
                        val id = strip.last ?: if (Music.nowPlaying.value?.isPlaying == true && Music.ready.value) "music" else "apps"
                        strip.stops[id] ?: FocusRequester.Default
                    }
                }
                .focusGroup(),
        ) {
            Row(Modifier.fillMaxSize().padding(horizontal = CrushSpace.L), verticalAlignment = Alignment.CenterVertically) {
                if (showStrip) {
                    LiveStrip(Modifier.weight(1f))
                    Spacer(Modifier.width(12.dp))
                    StripDivider()
                    Spacer(Modifier.width(12.dp))
                } else Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(CrushSpace.S), verticalAlignment = Alignment.CenterVertically) {
                    UpdateBadge(onOpenUpdates)
                    StripIcon("apps", CrushIcons.Apps, "All apps", onOpenAllApps, size = 36.dp, quiet = true)
                    StripIcon("settings", CrushIcons.Settings, "Settings", onOpenSettings, size = 36.dp, quiet = true)
                }
            }
        }
    }
}
