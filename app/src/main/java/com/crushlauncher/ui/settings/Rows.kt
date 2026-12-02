package com.crushlauncher.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.crushlauncher.apps.moveItem
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushDialog
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.DialogRow
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.CrushSwitch
import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.theme.tvClick
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// The three row styles of Settings: toggle (title, switch), choice (title, value; OK cycles) and action (title, ›).
// Calm: no outlines, the focused row only gets a soft fill.

private val RowShape = RoundedCornerShape(8.dp)
private val FocusFill = Color.White.copy(alpha = 0.16f)
private val CurrentFill = Color.White.copy(alpha = 0.07f)
private val RowPad = 16.dp
private val FaintText = CrushColors.TextDim.copy(alpha = 0.55f) // a hidden row, until it is focused

@Composable
internal fun RowBase(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    lifted: Boolean = false,
    selected: Boolean = false,
    fill: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    // Eased, so focus glides from row to row instead of blinking; [fill] false for rows that sit on a shared sliding fill.
    val bg by animateColorAsState(
        if (lifted) CrushColors.Accent.copy(alpha = 0.26f) else if (!fill) Color.Transparent else if (focused) FocusFill else if (selected) CurrentFill else Color.Transparent,
        CrushMotion.fade(140), label = "row-fill",
    )
    Row(
        modifier.fillMaxWidth()
            .graphicsLayer { if (lifted) { scaleX = 1.02f; scaleY = 1.02f } }
            .clip(RowShape)
            .drawBehind { drawRect(bg) }
            .onFocusChanged { focused = it.hasFocus }
            .tvClick(onClick, onLongClick)
            .heightIn(min = 40.dp)
            .padding(horizontal = RowPad, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(CrushSpace.M),
        content = content,
    )
}

@Composable
private fun RowScope.Titles(title: String, description: String?, dim: Boolean = false, faint: Boolean = false) {
    Column(Modifier.weight(1f)) {
        Text(title, fontSize = CrushType.Label, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (faint) FaintText else if (dim) CrushColors.TextDim else CrushColors.Text)
        description?.let { Text(it, fontSize = CrushType.Caption, color = CrushColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
internal fun ToggleRow(title: String, on: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, description: String? = null) =
    SegmentedRow(title, listOf("Off", "On"), if (on) 1 else 0, { onChange(it == 1) }, modifier, description) // OK flips it

@Composable
internal fun ChoiceRow(title: String, value: String, onClick: () -> Unit, modifier: Modifier = Modifier, description: String? = null) =
    RowBase(onClick, modifier) {
        Titles(title, description)
        Text(value, fontSize = CrushType.Label, color = CrushColors.TextDim, maxLines = 1)
    }

/** [value] sits before the arrow; [chevron] false for rows that act in place (Check for updates); [dim] marks a hidden row (fainter until focused). */
@Composable
internal fun ActionRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    value: String? = null,
    chevron: Boolean = true,
    enabled: Boolean = true,
    dim: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    val faint = dim && !focused
    RowBase(if (enabled) onClick else ({}), (if (enabled) modifier else modifier.focusProperties { canFocus = false }).onFocusChanged { focused = it.hasFocus }) { // a disabled row is skipped by the D-pad
        Titles(title, description, dim = !enabled || dim, faint = faint)
        value?.let { Text(it, fontSize = CrushType.Label, color = if (faint) FaintText else CrushColors.TextDim, maxLines = 1) }
        if (chevron) Text("›", fontSize = CrushType.Label, color = if (faint) FaintText else CrushColors.TextDim)
    }
}

/** A hairline between clusters of rows inside one [SettingsGroup], inset like the rows' text. */
@Composable
internal fun GroupDivider() =
    Box(Modifier.fillMaxWidth().padding(horizontal = RowPad, vertical = 4.dp).height(1.dp).background(Color.White.copy(alpha = 0.07f)))

@Composable
internal fun GroupLabel(text: String, top: Dp = 20.dp) =
    Text(text.uppercase(), fontSize = 12.sp, color = CrushColors.TextDim, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.padding(start = RowPad, top = top, bottom = CrushSpace.Xs))

@Composable
internal fun Note(text: String) =
    Text(text, fontSize = CrushType.Caption, color = CrushColors.TextDim.copy(alpha = 0.6f), modifier = Modifier.padding(horizontal = RowPad, vertical = CrushSpace.S))

/**
 * A choice stored in a pref ([choices]: label to stored value; [indexOf] maps the stored text to the current index). Up to 4 short
 * (10 characters or fewer) labels show as a [SegmentedRow]; anything else opens a list dialog on OK.
 */
@Composable
internal fun PrefChoice(
    title: String, key: String, choices: List<Pair<String, String>>, modifier: Modifier = Modifier,
    description: String? = null, default: Int = 0, indexOf: (String?) -> Int = { s -> choices.indexOfFirst { it.second == s }.takeIf { it >= 0 } ?: default },
) {
    val prefs = rememberPrefs()
    val scope = rememberCoroutineScope()
    var listing by remember { mutableStateOf(false) }
    val current = indexOf(prefs.string(key, "").collectAsState("").value).coerceIn(0, choices.lastIndex)
    fun set(i: Int) { scope.launch { prefs.setString(key, choices[i].second) } }
    if (choices.size <= 4 && choices.all { it.first.length <= 10 }) {
        SegmentedRow(title, choices.map { it.first }, current, ::set, modifier, description)
        return
    }
    ChoiceRow(title, choices[current].first, { listing = true }, modifier, description)
    if (listing) CrushDialog(title, { listing = false }, autoFocus = false) {
        val now = remember { FocusRequester() }
        LaunchedEffect(Unit) { awaitFrame(); runCatching { now.requestFocus() } }
        choices.forEachIndexed { i, (label, _) ->
            DialogRow(if (i == current) "$label  ✓" else label, if (i == current) Modifier.focusRequester(now) else Modifier) { set(i); listing = false }
        }
    }
}

/** The page heading of a section (SettingsScreen adds it) and of its sub-screens, so level 1 and 2 look alike. */
@Composable
internal fun SectionTitle(text: String) =
    Text(text, fontSize = CrushType.Heading, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = RowPad, top = CrushSpace.S, bottom = CrushSpace.S))

/** Set by SettingsScreen; a sub-screen reports itself open so the section title steps aside. */
internal val LocalSubOpen = compositionLocalOf<(Boolean) -> Unit> { {} }

/**
 * A subtle panel for related rows, with an optional small [label] above it. Groups sit ~22 dp apart, rows 2 dp, so the grouping
 * reads at a glance.
 */
@Composable
internal fun SettingsGroup(label: String?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().padding(top = 22.dp)) {
        label?.let { GroupLabel(it, top = 0.dp) }
        Column(
            // Lighter than the pane behind it (itself a faint white panel), plus a hairline, so the group reads on a TV.
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.04f))
                .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(12.dp)).padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp), content = content,
        )
    }
}

/**
 * Title (and [description]) on the left, every option as a small pill on the right, the [selected] one filled. One focus stop:
 * OK steps to the next option (wrapping). LEFT/RIGHT only move focus, like every other row: when they changed the value,
 * LEFT back to the menu flipped settings by accident.
 */
@Composable
internal fun SegmentedRow(
    title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier, description: String? = null,
) {
    var focused by remember { mutableStateOf(false) }
    RowBase(
        onClick = { onSelect((selected + 1) % options.size) },
        modifier = modifier.onFocusChanged { focused = it.hasFocus },
    ) {
        Titles(title, description)
        Row(Modifier.semantics { stateDescription = options.getOrElse(selected) { "" } }, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            options.forEachIndexed { i, label ->
                val on = i == selected
                // Focused: the live pill takes a soft accent, so LEFT/RIGHT clearly acts on it.
                val fill by animateColorAsState(
                    if (!on) Color.Transparent else if (focused) CrushColors.Accent.copy(alpha = 0.34f) else CrushColors.SurfaceHigh,
                    CrushMotion.fade(160), label = "seg",
                )
                Text(
                    label, fontSize = CrushType.Label, maxLines = 1, color = if (on) CrushColors.Text else CrushColors.TextDim,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(fill).padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
        }
    }
}

/** [SegmentedRow] over a pref: [options] are label to stored value; a missing or unknown stored value shows [default]. */
@Composable
internal fun PrefSegmented(
    title: String, key: String, options: List<Pair<String, String>>, default: String,
    modifier: Modifier = Modifier, description: String? = null,
) {
    val prefs = rememberPrefs()
    val scope = rememberCoroutineScope()
    val stored = prefs.string(key, default).collectAsState(default).value
    val current = options.indexOfFirst { it.second == stored }.takeIf { it >= 0 } ?: options.indexOfFirst { it.second == default }.coerceAtLeast(0)
    SegmentedRow(title, options.map { it.first }, current, { i -> scope.launch { prefs.setString(key, options[i].second) } }, modifier, description)
}

/** One-level navigation inside a section: [current] is the open sub-screen id, null for the section's own page. */
internal class SubNav(initial: String?) {
    var current by mutableStateOf(initial)
        private set
    val back = FocusRequester()
    private val openers = mutableMapOf<String, FocusRequester>()
    private var last: String? = initial

    fun req(id: String) = openers.getOrPut(id) { FocusRequester() }
    fun open(id: String) { last = id; current = id }
    fun close() { current = null }
    suspend fun restore() { awaitFrame(); last?.let { runCatching { req(it).requestFocus() } } }
}

internal val LocalInitialSub = compositionLocalOf<String?> { null }

@Composable
internal fun rememberSubNav(): SubNav {
    val initial = LocalInitialSub.current
    return remember { SubNav(initial) }
}

/** The section's page, or the sub-screen [sub] draws; when a sub-screen closes, focus returns to the row that opened it. */
@Composable
internal fun SubHost(nav: SubNav, sub: @Composable (String) -> Unit, main: @Composable () -> Unit) {
    val id = nav.current
    LaunchedEffect(id) { if (id == null) nav.restore() }
    val subOpen = LocalSubOpen.current
    val open = id != null
    DisposableEffect(open) { if (open) subOpen(true); onDispose { if (open) subOpen(false) } } // the sub-screen's heading replaces the section's own title
    // Deeper pages come in from the right, BACK brings the page before back from the left; the old one only fades.
    AnimatedContent(
        id,
        transitionSpec = {
            val way = if (targetState != null) 1 else -1
            (fadeIn(CrushMotion.fade(260)) + slideInHorizontally(CrushMotion.fade(320)) { it / 14 * way }) togetherWith fadeOut(CrushMotion.fade(90)) using SizeTransform(clip = false)
        },
        label = "sub-screen",
    ) { shown -> // a page may be several rows, not one: keep them stacked as the page around them would
        Column(verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs / 2)) { if (shown == null) main() else sub(shown) }
    }
}

@Composable
internal fun SubNav.Link(id: String, title: String, value: String? = null, description: String? = null, dim: Boolean = false) =
    ActionRow(title, { open(id) }, Modifier.focusRequester(req(id)), description, value, dim = dim)

/** BACK steps out. [showTitle] false when a nested page below draws the heading instead. [back] is the page's content group: focusing it lands on the first row that is there, so rows that vanish can hand focus to it. */
@Composable
internal fun SubNav.Screen(title: String, showTitle: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(enabled = current != null) { close() } // not while it slides out, or a quick second BACK is lost on it
    LaunchedEffect(Unit) { awaitFrame(); runCatching { back.requestFocus() } }
    Column {
        if (showTitle) SectionTitle(title)
        Column(Modifier.focusRequester(back).focusGroup(), verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs / 2), content = content)
    }
}

/**
 * Reorderable list. OK picks a row up (it lifts), UP/DOWN move it, OK or BACK drops it. Holding OK opens a small menu of [menu]
 * actions (remove, hide...). Rows are keyed, so focus follows the moved row.
 */
@Composable
internal fun <T : Any> ReorderList(
    items: List<T>,
    id: (T) -> Any,
    title: (T) -> String,
    onChange: (List<T>) -> Unit,
    modifier: Modifier = Modifier,
    detail: (T) -> String? = { null },
    menu: (T) -> List<Pair<String, () -> Unit>> = { emptyList() },
    fallback: FocusRequester? = null,
) {
    var lifted by remember { mutableStateOf<Any?>(null) }
    var menuFor by remember { mutableStateOf<T?>(null) }
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(items)
    val rows = remember { mutableMapOf<Any, FocusRequester>() }
    BackHandler(enabled = lifted != null) { lifted = null }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs / 2)) {
        items.forEach { item ->
            val k = id(item)
            key(k) {
                val up = lifted == k
                val hold = menu(item).takeIf { it.isNotEmpty() }
                RowBase(
                    onClick = { lifted = if (up) null else k },
                    modifier = Modifier
                        .focusRequester(rows.getOrPut(k) { FocusRequester() })
                        .onPreviewKeyEvent { e ->
                            if (!up || (e.key != Key.DirectionUp && e.key != Key.DirectionDown)) return@onPreviewKeyEvent false
                            if (e.type == KeyEventType.KeyDown) onChange(moveItem(items, item, if (e.key == Key.DirectionUp) -1 else 1))
                            true
                        },
                    // Never flip this between null and non-null while the row has focus: it drops the focus (seen on device).
                    onLongClick = if (hold != null)({ if (!up) menuFor = item }) else null,
                    lifted = up,
                ) {
                    Titles(title(item), if (up) "Up/Down to move, OK to drop" else null)
                    detail(item)?.let { Text(it, fontSize = CrushType.Label, color = CrushColors.TextDim, maxLines = 1) }
                }
            }
        }
    }
    menuFor?.let { item ->
        val at = items.indexOf(item)
        CrushDialog(title(item), { menuFor = null }) {
            menu(item).forEach { (label, act) ->
                DialogRow(label) {
                    menuFor = null
                    act()
                    scope.launch { // the dialog hands focus back late, and the row may be gone: take the one that slid into its place
                        delay(350); awaitFrame()
                        val now = latest
                        val target = if (item in now) rows[id(item)] else (now.getOrNull(at) ?: now.getOrNull(at - 1))?.let { rows[id(it)] } ?: fallback
                        runCatching { target?.requestFocus() }
                    }
                }
            }
        }
    }
}

@Composable
internal fun rememberPrefs(): Prefs {
    val context = LocalContext.current
    return remember { Prefs(context) }
}
