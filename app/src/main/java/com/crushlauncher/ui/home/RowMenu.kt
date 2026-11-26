package com.crushlauncher.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.crushlauncher.apps.ConfirmDialog
import com.crushlauncher.apps.NameDialog
import com.crushlauncher.apps.deleteRow
import com.crushlauncher.apps.moveItem
import com.crushlauncher.apps.moveRow
import com.crushlauncher.apps.renameRow
import com.crushlauncher.content.tvprovider.KEY_WATCH_NEXT
import com.crushlauncher.content.tvprovider.saveAppEnabled
import com.crushlauncher.content.tvprovider.saveChannelOverride
import com.crushlauncher.content.tvprovider.saveOrder
import com.crushlauncher.content.tvprovider.settingsFlow
import com.crushlauncher.data.AppRow
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.theme.CARD_DP
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushDims
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.CrushSizes
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.LocalSizes
import com.crushlauncher.ui.theme.sizeIndex
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class RowKind { Favorites, Recent, Custom, Channel, WatchNext, Feed }

enum class RowAct { Size, Style, AllApps, MoveUp, MoveDown, Rename, Delete, Details, HideRow, TurnOffApp, Settings }

/** What a row's menu offers, in order. Only what applies: apps rows have a style, content rows have details and a source app. */
fun rowActions(kind: RowKind): List<RowAct> = when (kind) {
    RowKind.Favorites -> listOf(RowAct.Size, RowAct.Style, RowAct.AllApps)
    RowKind.Recent -> listOf(RowAct.Size, RowAct.Style, RowAct.AllApps, RowAct.HideRow)
    RowKind.Custom -> listOf(RowAct.Size, RowAct.Style, RowAct.AllApps, RowAct.MoveUp, RowAct.MoveDown, RowAct.Rename, RowAct.Delete)
    RowKind.Channel -> listOf(RowAct.Size, RowAct.Details, RowAct.MoveUp, RowAct.MoveDown, RowAct.HideRow, RowAct.TurnOffApp, RowAct.Settings)
    RowKind.WatchNext -> listOf(RowAct.Size, RowAct.Details, RowAct.HideRow, RowAct.Settings)
    RowKind.Feed -> listOf(RowAct.Size, RowAct.Details, RowAct.HideRow, RowAct.Settings)
}

/** The next value in [values], wrapping round: one OK press steps a setting. An unknown current value counts as the first. */
fun <T> stepValue(values: List<T>, current: T): T = values[(values.indexOf(current).coerceAtLeast(0) + 1) % values.size]

/** Top of a block [height] tall, centred on [center] and kept [margin] clear of both screen edges (the top edge wins if it cannot fit). */
fun barTop(center: Float, height: Float, screen: Float, margin: Float): Float =
    (center - height / 2).coerceIn(margin, maxOf(margin, screen - margin - height))

internal val SizeValues = listOf("", "small", "medium", "large")
internal val StyleValues = listOf("", "cards", "icons")

private fun valueLabel(raw: String) = if (raw.isEmpty()) "Default" else raw.replaceFirstChar { it.uppercase() }

/** How far Home slides right to free room for the bar. */
val BarWidth = 190.dp

/** Where the middle of a row's cards is, below the row's top: for the hint and the bar. */
fun cardsMid(card: Dp): Dp = 29.dp + card * (9f / 32f * ACTIVE_ROW)

/** [title] heads the bar; for a content row [iconPkg] is the app "Turn off" acts on. */
class RowInfo(val id: String, val kind: RowKind, val title: String, val iconPkg: String? = null)

/** Which of the row's entry points (first item, or the feed's first chip and first card) has focus: where LEFT opens the menu, and the hint shows. */
class RowStart {
    val requester = FocusRequester()
    val card = FocusRequester() // the feed's first headline card: a second way into the menu
    var focusedBy by mutableStateOf<FocusRequester?>(null)
    var last = requester // the entry point that had focus last: where focus returns when the menu closes
    val focused get() = focusedBy != null
}

/** Marks an entry point of the row: the first item, or another one given as [r]. */
@Composable
fun Modifier.rowStart(s: RowStart, r: FocusRequester = s.requester): Modifier {
    DisposableEffect(s, r) { onDispose { if (s.focusedBy === r) s.focusedBy = null } } // a scrolled-away item reports no focus change
    return focusRequester(r).onFocusChanged {
        if (it.hasFocus) { s.focusedBy = r; s.last = r } else if (s.focusedBy === r) s.focusedBy = null
    }
}

/** A fresh LEFT press on the first item opens the menu; key repeats (holding LEFT to run back) never do. */
fun Modifier.rowMenuKey(s: RowStart, open: () -> Unit) = onPreviewKeyEvent { e ->
    val fresh = e.key == Key.DirectionLeft && e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0
    (fresh && s.focused).also { if (it) open() }
}

/** The row's own card size, if the row menu set one; absent = the global size. */
@Composable
fun rowSizes(raw: String): CrushSizes {
    val base = LocalSizes.current
    return if (raw.isEmpty()) base else base.copy(card = CARD_DP[sizeIndex(raw)].dp)
}

/** Three dim dots in the left margin while the row's first item has focus. */
@Composable
fun RowHint(s: RowStart, modifier: Modifier = Modifier) {
    val a = animateFloatAsState(if (s.focused) 0.5f else 0f, CrushMotion.fade(160), label = "row-hint")
    Canvas(modifier.size(4.dp, 14.dp).graphicsLayer { alpha = a.value }) {
        repeat(3) { drawCircle(CrushColors.Text, 1.5.dp.toPx(), Offset(size.width / 2, 1.5.dp.toPx() + it * 5.5.dp.toPx())) }
    }
}

/**
 * The row's menu: plain text in the space Home frees by sliding right, centred on the active row ([anchorY] is the middle of
 * its cards, in root pixels). Focus is trapped in it; BACK or RIGHT closes it. [onClose] says whether the row is gone (hidden,
 * deleted), so Home can move focus to a neighbour instead of back to the row.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun RowMenu(
    info: RowInfo, open: Boolean, anchorY: () -> Float, screenH: Int, appRows: List<AppRow>, channelRowIds: List<String>,
    onOpenAllApps: () -> Unit, onOpenSection: (String) -> Unit, modifier: Modifier = Modifier, onClose: (removed: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val id = info.id
    val size = prefs.string("row.size.$id", "").collectAsState("").value
    val style = prefs.string("row.style.$id", "").collectAsState("").value
    val details = prefs.string("row.details.$id", "true").collectAsState("true").value == "true"
    val shown by animateFloatAsState(if (open) 1f else 0f, CrushMotion.fade(160), label = "bar")
    val first = remember { FocusRequester() }
    var removed by remember { mutableStateOf(false) }
    var sub by remember { mutableStateOf<RowAct?>(null) }
    LaunchedEffect(open) { if (open) { awaitFrame(); runCatching { first.requestFocus() } } } // also when reopened while still sliding away

    fun close() { if (open) onClose(removed) }
    fun gone() { removed = true; onClose(true) }
    fun set(key: String, value: String) { scope.launch { prefs.setString(key, value) } }
    BackHandler(open) { close() }

    val channel = id.removePrefix("tv-channel-").toLongOrNull()
    val appLabel = remember(info.iconPkg) { info.iconPkg?.let { runCatching { context.packageManager.getApplicationInfo(it, 0).loadLabel(context.packageManager).toString() }.getOrNull() } }
    val pos = if (channel != null) channelRowIds.indexOf(id) else appRows.indexOfFirst { it.id == id }
    val last = if (channel != null) channelRowIds.lastIndex else appRows.lastIndex

    fun move(delta: Int) = scope.launch {
        if (channel != null) {
            val ids = channelRowIds.mapNotNull { it.removePrefix("tv-channel-").toLongOrNull() }
            saveOrder(prefs, moveItem(ids, channel, delta) + (settingsFlow(prefs).first().order - ids.toSet()))
        } else prefs.setAppRows(moveRow(prefs.appRows.first(), id, delta))
    }

    val acts = rowActions(info.kind)
    val gapAt = acts.indexOfFirst { it == RowAct.HideRow || it == RowAct.TurnOffApp || it == RowAct.Delete } // the hide/delete ones go last, set apart
    // Custom rows have Rename before Move; everything else already reads: Size, Style or Details, Move, then the gap.
    Column(
        modifier
            .layout { m, c ->
                val p = m.measure(c)
                layout(p.width, screenH) { p.place(0, barTop(anchorY(), p.height.toFloat(), screenH.toFloat(), 24.dp.toPx()).roundToInt()) }
            }
            .graphicsLayer { alpha = shown; translationX = (shown - 1f) * 24.dp.toPx() }
            .width(BarWidth).padding(start = CrushDims.ScreenPadding, end = CrushSpace.S)
            .focusProperties { exit = { FocusRequester.Cancel } } // UP and DOWN stop at the ends; the way out is RIGHT or BACK
            .focusGroup()
            .onPreviewKeyEvent { e ->
                when {
                    e.type != KeyEventType.KeyDown -> false
                    e.key == Key.DirectionRight -> { close(); true }
                    e.key == Key.DirectionLeft -> true // nothing further left
                    else -> false
                }
            },
    ) {
        Text(info.title, fontSize = 11.sp, color = CrushColors.TextDim.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = CrushSpace.S))
        BarOption("‹  Back", null, onClick = ::close, modifier = Modifier)
        acts.forEachIndexed { i, act ->
            val (text, value) = when (act) {
                RowAct.Size -> "Size" to valueLabel(size)
                RowAct.Style -> "Style" to valueLabel(style)
                RowAct.AllApps -> "All apps" to null
                RowAct.MoveUp -> "Move up" to (if (pos == 0) "first" else null)
                RowAct.MoveDown -> "Move down" to (if (pos == last) "last" else null)
                RowAct.Rename -> "Rename" to null
                RowAct.Delete -> "Delete row" to null
                RowAct.Details -> "Details" to if (details) "On" else "Off"
                RowAct.HideRow -> "Hide this row" to null
                RowAct.TurnOffApp -> "Turn off ${appLabel ?: "this app"}" to null
                RowAct.Settings -> "Row settings" to null
            }
            if (i == gapAt && i > 0) Spacer(Modifier.height(CrushSpace.S))
            BarOption(
                text, value,
                onClick = {
                    when (act) {
                        RowAct.Size -> set("row.size.$id", stepValue(SizeValues, size))
                        RowAct.Style -> set("row.style.$id", stepValue(StyleValues, style))
                        RowAct.Details -> set("row.details.$id", (!details).toString())
                        RowAct.AllApps -> { onOpenAllApps(); close() }
                        RowAct.MoveUp -> move(-1)
                        RowAct.MoveDown -> move(1)
                        RowAct.Rename, RowAct.Delete -> sub = act
                        RowAct.HideRow -> {
                            scope.launch {
                                when (info.kind) {
                                    RowKind.Recent -> prefs.setString("home.showRecents", "false")
                                    RowKind.WatchNext -> prefs.setString(KEY_WATCH_NEXT, "false")
                                    RowKind.Feed -> prefs.setString("feed.enabled", "false")
                                    else -> channel?.let { saveChannelOverride(prefs, it, false) }
                                }
                            }
                            gone()
                        }
                        RowAct.TurnOffApp -> { info.iconPkg?.let { p -> scope.launch { saveAppEnabled(prefs, p, false) } }; gone() }
                        RowAct.Settings -> { onOpenSection(if (info.kind == RowKind.Feed) "feed" else "rows"); close() }
                    }
                },
                modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
            )
        }
    }
    when (sub) {
        RowAct.Rename -> NameDialog("Rename row", info.title, { n -> scope.launch { prefs.setAppRows(renameRow(prefs.appRows.first(), id, n)) } }, { sub = null })
        RowAct.Delete -> ConfirmDialog("Delete \"${info.title}\"?", { scope.launch { prefs.setAppRows(deleteRow(prefs.appRows.first(), id)) }; gone() }, { sub = null })
        else -> {}
    }
}

/** One line of the bar: light text, the focused one full strength and nudged right. A value follows the label, dimmer. */
@Composable
private fun BarOption(text: String, value: String?, onClick: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, CrushMotion.fade(120), label = "bar-option")
    Row(
        modifier.fillMaxWidth().height(26.dp)
            .graphicsLayer { translationX = 4.dp.toPx() * f }
            .onFocusChanged { focused = it.hasFocus }
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.Normal, color = if (focused) CrushColors.Text else CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        value?.let { Text(it, fontSize = 12.sp, color = CrushColors.TextDim.copy(alpha = 0.6f), maxLines = 1, modifier = Modifier.padding(start = CrushSpace.S)) }
    }
}
