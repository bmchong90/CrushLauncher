package com.crushlauncher.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import com.crushlauncher.apps.ConfirmDialog
import com.crushlauncher.apps.NameDialog
import com.crushlauncher.apps.deleteRow
import com.crushlauncher.apps.moveItem
import com.crushlauncher.apps.moveRow
import com.crushlauncher.apps.renameRow
import com.crushlauncher.apps.rememberAppIcon
import com.crushlauncher.content.tvprovider.KEY_WATCH_NEXT
import com.crushlauncher.content.tvprovider.saveAppEnabled
import com.crushlauncher.content.tvprovider.saveChannelOverride
import com.crushlauncher.content.tvprovider.saveOrder
import com.crushlauncher.content.tvprovider.settingsFlow
import com.crushlauncher.data.AppRow
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.theme.CARD_DP
import com.crushlauncher.ui.theme.CrushButton
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushDims
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.CrushSizes
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.theme.LocalSizes
import com.crushlauncher.ui.theme.ScaledDialog
import com.crushlauncher.ui.theme.glass
import com.crushlauncher.ui.theme.sizeIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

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

internal val SizeValues = listOf("", "small", "medium", "large")
internal val StyleValues = listOf("", "cards", "icons")

private fun valueLabel(raw: String) = if (raw.isEmpty()) "Default" else raw.replaceFirstChar { it.uppercase() }

/** [title] and [iconPkg] head the panel; for a content row [iconPkg] is also the app "Turn off" acts on. */
class RowInfo(val id: String, val kind: RowKind, val title: String, val iconPkg: String? = null)

/** Whether the row's first item has focus: where LEFT opens the menu, and the hint shows. */
class RowStart {
    val requester = FocusRequester()
    var focused by mutableStateOf(false)
}

/** Marks the row's first item. */
@Composable
fun Modifier.rowStart(s: RowStart): Modifier {
    DisposableEffect(s) { onDispose { s.focused = false } } // a scrolled-away item reports no focus change
    return focusRequester(s.requester).onFocusChanged { s.focused = it.hasFocus }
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
 * The row's menu: a slim panel sliding in from the left edge. It is a dialog, so focus stays inside; BACK or RIGHT closes it.
 * [onClose] says whether the row is gone (hidden, deleted), so Home can move focus to a neighbour instead of back to the card.
 */
@Composable
fun RowMenu(info: RowInfo, appRows: List<AppRow>, channelRowIds: List<String>, onOpenAllApps: () -> Unit, onOpenSection: (String) -> Unit, onClose: (removed: Boolean) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val id = info.id
    val size = prefs.string("row.size.$id", "").collectAsState("").value
    val style = prefs.string("row.style.$id", "").collectAsState("").value
    val details = prefs.string("row.details.$id", "true").collectAsState("true").value == "true"
    val shown = remember { MutableTransitionState(false).apply { targetState = true } }
    val scrim by animateFloatAsState(if (shown.targetState) 0.35f else 0f, tween(200, easing = CrushMotion.Ease), label = "scrim")
    val first = remember { FocusRequester() }
    var removed by remember { mutableStateOf(false) }
    var sub by remember { mutableStateOf<RowAct?>(null) }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }

    fun close() {
        if (!shown.targetState) return
        shown.targetState = false
        scope.launch { delay(200); onClose(removed) }
    }
    fun gone() { removed = true; close() }
    fun set(key: String, value: String) { scope.launch { prefs.setString(key, value) } }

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

    ScaledDialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = scrim))) {
            AnimatedVisibility(
                visibleState = shown,
                modifier = Modifier.align(Alignment.CenterStart),
                enter = fadeIn(tween(200, easing = CrushMotion.Ease)) + slideInHorizontally(tween(200, easing = CrushMotion.Ease)) { -it },
                exit = fadeOut(tween(200, easing = CrushMotion.Ease)) + slideOutHorizontally(tween(200, easing = CrushMotion.Ease)) { -it },
            ) {
                Column(
                    Modifier.width(280.dp).fillMaxHeight()
                        .glass(RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp), CrushColors.Dialog.copy(alpha = 0.94f))
                        .onPreviewKeyEvent { e -> (e.key == Key.DirectionRight && e.type == KeyEventType.KeyDown).also { if (it) close() } }
                        .verticalScroll(rememberScrollState()).padding(CrushSpace.L),
                    verticalArrangement = Arrangement.spacedBy(CrushSpace.S),
                ) {
                    val icon = rememberAppIcon(info.iconPkg)
                    Row(Modifier.padding(bottom = CrushSpace.M), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CrushSpace.S + 2.dp)) {
                        icon?.let { Image(it, null, Modifier.size(22.dp).clip(RoundedCornerShape(5.dp))) }
                        Text(info.title, fontSize = CrushType.Heading, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    rowActions(info.kind).forEachIndexed { i, act ->
                        val (text, value) = when (act) {
                            RowAct.Size -> "Size" to valueLabel(size)
                            RowAct.Style -> "Style" to valueLabel(style)
                            RowAct.AllApps -> "All apps" to null
                            RowAct.MoveUp -> (if (pos == 0) "Move up (already first)" else "Move up") to null
                            RowAct.MoveDown -> (if (pos == last) "Move down (already last)" else "Move down") to null
                            RowAct.Rename -> "Rename" to null
                            RowAct.Delete -> "Delete row" to null
                            RowAct.Details -> "Details under the row" to if (details) "On" else "Off"
                            RowAct.HideRow -> (if (info.kind == RowKind.Feed) "Hide the feed" else "Hide this row") to null
                            RowAct.TurnOffApp -> "Turn off ${appLabel ?: "this app"}" to null
                            RowAct.Settings -> (if (info.kind == RowKind.Feed) "Feed settings" else "Content row settings") to null
                        }
                        CrushButton(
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
                            modifier = Modifier.fillMaxWidth().let { if (i == 0) it.focusRequester(first) else it },
                        ) {
                            Text(text, fontSize = CrushType.Body, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            value?.let { Text(it, fontSize = CrushType.Label, color = CrushColors.TextDim) }
                        }
                    }
                }
            }
        }
    }
    when (sub) {
        RowAct.Rename -> NameDialog("Rename row", info.title, { n -> scope.launch { prefs.setAppRows(renameRow(prefs.appRows.first(), id, n)) } }, { sub = null })
        RowAct.Delete -> ConfirmDialog("Delete \"${info.title}\"?", { scope.launch { prefs.setAppRows(deleteRow(prefs.appRows.first(), id)) }; gone() }, { sub = null })
        else -> {}
    }
}
