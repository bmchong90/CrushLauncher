package com.crushlauncher.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.crushlauncher.apps.moveItem
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushDialog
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

@Composable
internal fun RowBase(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    lifted: Boolean = false,
    selected: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth()
            .graphicsLayer { if (lifted) { scaleX = 1.02f; scaleY = 1.02f } }
            .clip(RowShape)
            .background(if (lifted) CrushColors.Accent.copy(alpha = 0.26f) else if (focused) FocusFill else if (selected) CurrentFill else Color.Transparent)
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
private fun RowScope.Titles(title: String, description: String?, dim: Boolean = false) {
    Column(Modifier.weight(1f)) {
        Text(title, fontSize = CrushType.Label, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (dim) CrushColors.TextDim else CrushColors.Text)
        description?.let { Text(it, fontSize = CrushType.Caption, color = CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
internal fun ToggleRow(title: String, on: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, description: String? = null) =
    RowBase({ onChange(!on) }, modifier) {
        Titles(title, description)
        CrushSwitch(checked = on, onCheckedChange = null)
    }

@Composable
internal fun ChoiceRow(title: String, value: String, onClick: () -> Unit, modifier: Modifier = Modifier, description: String? = null) =
    RowBase(onClick, modifier) {
        Titles(title, description)
        Text(value, fontSize = CrushType.Label, color = CrushColors.TextDim, maxLines = 1)
    }

/** [value] sits before the arrow; [chevron] false for rows that act in place (Check for updates). */
@Composable
internal fun ActionRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    value: String? = null,
    chevron: Boolean = true,
    enabled: Boolean = true,
) = RowBase(if (enabled) onClick else ({}), modifier) {
    Titles(title, description, dim = !enabled)
    value?.let { Text(it, fontSize = CrushType.Label, color = CrushColors.TextDim, maxLines = 1) }
    if (chevron) Text("›", fontSize = CrushType.Label, color = CrushColors.TextDim)
}

@Composable
internal fun GroupLabel(text: String) =
    Text(text.uppercase(), fontSize = 12.sp, color = CrushColors.TextDim, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.padding(start = RowPad, top = 20.dp, bottom = CrushSpace.Xs))

@Composable
internal fun Note(text: String) =
    Text(text, fontSize = CrushType.Label, color = CrushColors.TextDim, modifier = Modifier.padding(horizontal = RowPad, vertical = CrushSpace.Xs))

/** A choice stored in a pref: OK cycles 2-3 [choices] (label to stored value), or opens a small list for more; [indexOf] maps the stored text to the current index. */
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
    ChoiceRow(title, choices[current].first, { if (choices.size > 3) listing = true else set((current + 1) % choices.size) }, modifier, description)
    if (listing) CrushDialog(title, { listing = false }, autoFocus = false) {
        val now = remember { FocusRequester() }
        LaunchedEffect(Unit) { awaitFrame(); runCatching { now.requestFocus() } }
        choices.forEachIndexed { i, (label, _) ->
            DialogRow(if (i == current) "$label  ✓" else label, if (i == current) Modifier.focusRequester(now) else Modifier) { set(i); listing = false }
        }
    }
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
    if (id == null) main() else sub(id)
}

@Composable
internal fun SubNav.Link(id: String, title: String, value: String? = null, description: String? = null) =
    ActionRow(title, { open(id) }, Modifier.focusRequester(req(id)), description, value)

/** BACK steps out. [back] is the page's content group: focusing it lands on the first row that is there, so rows that vanish can hand focus to it. */
@Composable
internal fun SubNav.Screen(title: String, content: @Composable ColumnScope.() -> Unit) {
    BackHandler { close() }
    LaunchedEffect(Unit) { awaitFrame(); runCatching { back.requestFocus() } }
    Column {
        Text(title, fontSize = CrushType.Heading, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = RowPad, top = CrushSpace.S, bottom = CrushSpace.S))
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
