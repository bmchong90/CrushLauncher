package com.crushlauncher.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.crushlauncher.ui.theme.icon
import com.crushlauncher.apps.ConfirmDialog
import com.crushlauncher.apps.deleteRow
import com.crushlauncher.apps.moveItem
import com.crushlauncher.apps.moveRow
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
import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.theme.LocalSizes
import com.crushlauncher.ui.theme.sizeIndex
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class RowKind { Favorites, Recent, Custom, Channel, WatchNext, Feed }

enum class RowAct { MoveUp, MoveDown, HideRow, Delete }

/** What a row's menu offers, in order: moving it, then taking it away. Favorites has neither, so it has no menu. */
fun rowActions(kind: RowKind): List<RowAct> = when (kind) {
    RowKind.Favorites -> emptyList()
    RowKind.Custom -> listOf(RowAct.MoveUp, RowAct.MoveDown, RowAct.Delete)
    RowKind.Channel -> listOf(RowAct.MoveUp, RowAct.MoveDown, RowAct.HideRow)
    RowKind.Recent, RowKind.WatchNext, RowKind.Feed -> listOf(RowAct.HideRow)
}

/** Top of a block [height] tall, centred on [center] and kept [margin] clear of both screen edges (the top edge wins if it cannot fit). */
fun barTop(center: Float, height: Float, screen: Float, margin: Float): Float =
    (center - height / 2).coerceIn(margin, maxOf(margin, screen - margin - height))

/** How far Home slides right to free room for the bar. */
val BarWidth = 190.dp


/** [title] heads the bar; for a content row [iconPkg] is the app "Turn off" acts on. */
class RowInfo(val id: String, val kind: RowKind, val title: String, val iconPkg: String? = null)

/** Which of the row's entry points (first item, or the feed's first chip and first card) has focus: where LEFT opens the menu, and the hint shows. */
class RowStart {
    val requester = FocusRequester()
    val card = FocusRequester() // the feed's first headline card: a second way into the menu
    var focusedBy by mutableStateOf<FocusRequester?>(null)
    var last = requester // the entry point that had focus last: where focus returns when the menu closes
    val focused get() = focusedBy != null
    /** Vertical centre of the first item, in root px (-1 until placed): the hint and the menu centre on it. Read it in layout only. */
    val mid = mutableFloatStateOf(-1f)
    /** The row's top, in root px. */
    val top = mutableFloatStateOf(0f)
}

/** Marks an entry point of the row: the first item, or another one given as [r]. */
@Composable
fun Modifier.rowStart(s: RowStart, r: FocusRequester = s.requester): Modifier {
    DisposableEffect(s, r) { onDispose { if (s.focusedBy === r) s.focusedBy = null } } // a scrolled-away item reports no focus change
    return focusRequester(r).onFocusChanged {
        if (it.hasFocus) { s.focusedBy = r; s.last = r } else if (s.focusedBy === r) s.focusedBy = null
    }.then(if (r === s.requester) Modifier.onGloballyPositioned { s.mid.floatValue = it.positionInRoot().y + it.size.height / 2f } else Modifier)
}

/** A fresh LEFT press on the first item opens the menu; key repeats (holding LEFT to run back) never do, nor does any press while [blocked] (a tile is being moved). */
fun Modifier.rowMenuKey(s: RowStart, blocked: () -> Boolean = { false }, open: () -> Unit) = onPreviewKeyEvent { e ->
    val fresh = e.key == Key.DirectionLeft && e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0
    (fresh && s.focused && !blocked()).also { if (it) open() }
}

/** The row's own card size, if the row menu set one; absent = the global size. */
@Composable
fun rowSizes(raw: String): CrushSizes {
    val base = LocalSizes.current
    return if (raw.isEmpty()) base else base.copy(card = CARD_DP[sizeIndex(raw)].dp)
}

/** Three dim dots in the left margin, level with the middle of the first item, while it has focus. */
@Composable
fun RowHint(s: RowStart, modifier: Modifier = Modifier) {
    val a = animateFloatAsState(if (s.focused) 0.75f else 0f, CrushMotion.fade(160), label = "row-hint")
    Canvas(modifier.layout { m, c ->
        val p = m.measure(c)
        // Placed in layout from the measured item, so it stays centred on cards and icons of any shape.
        layout(p.width, p.height) { p.place(0, (s.mid.floatValue - s.top.floatValue - p.height / 2f).roundToInt()) }
    }.size(4.dp, 16.dp).graphicsLayer { alpha = a.value }) {
        repeat(3) { drawCircle(CrushColors.Text, 2.dp.toPx(), Offset(size.width / 2, 2.dp.toPx() + it * 6.dp.toPx())) }
    }
}

/**
 * The row's menu: a short list in the space Home frees by sliding right, centred on the active row's first item ([anchorY], root
 * px). Focus is trapped in it; RIGHT or BACK closes it and focus goes back to the row. The move entries stay listed at the ends
 * (dimmed, inert) while another can move, so the list never reshuffles under focus; with none usable they are left out. [onClose] says whether the row is gone, so Home can pick a neighbour.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun RowMenu(
    info: RowInfo, open: Boolean, anchorY: () -> Float, screenH: Int, appRows: List<AppRow>, channelRowIds: List<String>,
    modifier: Modifier = Modifier, onClose: (removed: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val id = info.id
    val shown by animateFloatAsState(if (open) 1f else 0f, CrushMotion.fade(160), label = "bar")
    var removed by remember { mutableStateOf(false) }
    val closing = remember { BooleanArray(1) } // read by the focus trap at the moment focus moves, not a frame later
    var confirmDelete by remember { mutableStateOf(false) }

    fun close() { if (open) { closing[0] = true; onClose(removed) } }
    fun gone() { removed = true; closing[0] = true; onClose(true) }
    BackHandler(open) { close() }

    val channel = id.removePrefix("tv-channel-").toLongOrNull()
    val pos = if (channel != null) channelRowIds.indexOf(id) else appRows.indexOfFirst { it.id == id }
    val last = if (channel != null) channelRowIds.lastIndex else appRows.lastIndex
    fun usable(a: RowAct) = !(a == RowAct.MoveUp && pos <= 0) && !(a == RowAct.MoveDown && pos >= last)
    // With nothing to move past (a single row of its kind) the move entries are left out, not shown dead.
    val acts = rowActions(info.kind).let { all -> if (usable(RowAct.MoveUp) || usable(RowAct.MoveDown)) all else all.filter { it != RowAct.MoveUp && it != RowAct.MoveDown } }
    val reqs = remember(info.kind) { List(acts.size) { FocusRequester() } }
    fun focusFirstUsable() = runCatching { reqs[acts.indexOfFirst(::usable).coerceAtLeast(0)].requestFocus() }
    LaunchedEffect(open) { if (open) { closing[0] = false; awaitFrame(); focusFirstUsable() } } // also when reopened while still sliding away

    fun move(delta: Int) = scope.launch {
        if (channel != null) {
            val ids = channelRowIds.mapNotNull { it.removePrefix("tv-channel-").toLongOrNull() }
            saveOrder(prefs, moveItem(ids, channel, delta) + (settingsFlow(prefs).first().order - ids.toSet()))
        } else prefs.setAppRows(moveRow(prefs.appRows.first(), id, delta))
    }

    Column(
        modifier
            .layout { m, c ->
                val p = m.measure(c)
                layout(p.width, screenH) { p.place(0, barTop(anchorY(), p.height.toFloat(), screenH.toFloat(), 24.dp.toPx()).roundToInt()) }
            }
            .graphicsLayer { alpha = shown; translationX = (shown - 1f) * 24.dp.toPx() }
            .width(BarWidth).padding(start = CrushDims.ScreenPadding - MenuInset, end = CrushSpace.S)
            // UP and DOWN stop at the ends; the way out is RIGHT or BACK. Once closing, focus must be free to go back to the row.
            .focusProperties { exit = { if (closing[0]) FocusRequester.Default else FocusRequester.Cancel } }
            .focusGroup()
            .onPreviewKeyEvent { e ->
                when {
                    e.type != KeyEventType.KeyDown -> false
                    e.key == Key.DirectionRight -> { close(); true }
                    e.key == Key.DirectionLeft -> true // nothing further left
                    else -> false
                }
            },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(info.title, fontSize = CrushType.Label, fontWeight = FontWeight.Medium, color = CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = MenuInset, bottom = CrushSpace.S))
        acts.forEachIndexed { i, act ->
            if (i > 0 && (act == RowAct.HideRow || act == RowAct.Delete)) Spacer(Modifier.height(CrushSpace.S)) // taking the row away sits apart
            val enabled = usable(act)
            val (icon, text) = when (act) {
                RowAct.MoveUp -> ArrowUp to "Move up"
                RowAct.MoveDown -> ArrowDown to "Move down"
                RowAct.HideRow -> Hide to "Hide row"
                RowAct.Delete -> Trash to "Delete row"
            }
            MenuOption(icon, text, enabled, Modifier.focusRequester(reqs[i]), ::focusFirstUsable) {
                when (act) {
                    RowAct.MoveUp -> move(-1)
                    RowAct.MoveDown -> move(1)
                    RowAct.Delete -> confirmDelete = true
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
                }
            }
        }
    }
    if (confirmDelete) ConfirmDialog("Delete \"${info.title}\"?", { scope.launch { prefs.setAppRows(deleteRow(prefs.appRows.first(), id)) }; gone() }, { confirmDelete = false })
}

private val MenuInset = 10.dp // the options' text lines up with the screen padding; their highlight reaches a little past it
private val ArrowUp = icon("arrow-up", "M12,19V5 M6.5,10.5l5.5,-5.5l5.5,5.5")
private val ArrowDown = icon("arrow-down", "M12,5v14 M6.5,13.5l5.5,5.5l5.5,-5.5")
private val Hide = icon("hide", "M3,12s3.5,-6 9,-6s9,6 9,6s-3.5,6 -9,6s-9,-6 -9,-6z", "M12,9.5a2.5,2.5 0 1,0 0.01,0z", "M4.5,4.5l15,15")
private val Trash = icon("trash", "M5,7h14 M10,7V5h4v2 M7,7l0.8,12h8.4l0.8,-12")

/** One option: a small icon and a label; the focused one gets a soft filled highlight and full-strength text. A disabled one is dim and inert. */
@Composable
private fun MenuOption(icon: ImageVector, text: String, enabled: Boolean, modifier: Modifier, onDisabled: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(enabled) { if (!enabled && focused) onDisabled() }
    val f by animateFloatAsState(if (focused) 1f else 0f, CrushMotion.fade(120), label = "menu-option")
    val ink = when { !enabled -> CrushColors.TextDim.copy(alpha = 0.5f); focused -> CrushColors.Text; else -> CrushColors.TextDim }
    Row(
        modifier.fillMaxWidth().height(30.dp)
            .drawBehind { drawRoundRect(Color.White, alpha = 0.1f * f, cornerRadius = CornerRadius(8.dp.toPx())) }
            // A disabled option is no stop, unless it holds focus (it just became disabled): then focus moves on first, so it is never lost.
            .focusProperties { canFocus = enabled || focused }
            .onFocusChanged { focused = it.hasFocus }
            .clickable(remember { MutableInteractionSource() }, null) { if (enabled) onClick() }
            .padding(horizontal = MenuInset),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(CrushSpace.S),
    ) {
        Icon(icon, null, Modifier.size(14.dp), tint = ink)
        Text(text, fontSize = CrushType.Label, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
