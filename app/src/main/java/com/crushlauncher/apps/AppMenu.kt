package com.crushlauncher.apps

import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.theme.CrushButton

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.crushlauncher.ui.theme.Bezel
import com.crushlauncher.ui.theme.reveal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.crushlauncher.ui.theme.ScaledDialog
import androidx.tv.material3.Text
import com.crushlauncher.data.AppRow
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.dpadLeavesField
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushSpace
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
internal fun MenuButton(text: String, modifier: Modifier = Modifier, primary: Boolean = false, onClick: () -> Unit) {
    val order = LocalReveal.current
    val index = remember { order[0]++ } // composition order within the dialog
    CrushButton(onClick, modifier.fillMaxWidth().reveal(index), primary = primary) {
        Text(text, fontSize = CrushType.Body, fontWeight = FontWeight.Medium)
    }
}

private val LocalReveal = compositionLocalOf { IntArray(1) }

/** Dialog shell: a double bezel, a header (optional [icon] and the title), then [content] in a column. Back dismisses. */
@Composable
internal fun MenuDialog(title: String, onDismiss: () -> Unit, icon: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
    ScaledDialog(onDismissRequest = onDismiss) {
        Bezel(Modifier.width(380.dp), radius = 24.dp) {
            CompositionLocalProvider(LocalReveal provides remember { IntArray(1) }) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(CrushSpace.L), verticalArrangement = Arrangement.spacedBy(CrushSpace.S)) {
                    Row(Modifier.padding(bottom = CrushSpace.S), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CrushSpace.M)) {
                        icon?.invoke()
                        Text(title, fontSize = CrushType.Heading, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    content()
                }
            }
        }
    }
}

@Composable
internal fun ConfirmDialog(question: String, onYes: () -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    MenuDialog(question, onDismiss) {
        // Focus lands on "No" so a stray center press does not destroy data.
        MenuButton("No", Modifier.focusRequester(first), primary = true, onClick = onDismiss)
        MenuButton("Yes") { onYes(); onDismiss() }
    }
}

/** Asks for a name; blank input is ignored. */
@Composable
internal fun NameDialog(title: String, initial: String, onName: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { field.requestFocus() } }
    fun save() { if (text.isNotBlank()) { onName(text.trim()); onDismiss() } }
    MenuDialog(title, onDismiss) {
        BasicTextField(
            text, { text = it }, singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }), // the TV keyboard's check key saves
            textStyle = androidx.tv.material3.LocalTextStyle.current.copy(color = CrushColors.Text, fontSize = CrushType.Body),
            cursorBrush = SolidColor(CrushColors.Text),
            modifier = Modifier.fillMaxWidth().background(CrushColors.Background, RoundedCornerShape(6.dp))
                .padding(12.dp).focusRequester(field).dpadLeavesField(),
        )
        MenuButton("Save", onClick = ::save)
    }
}

private enum class Mode { Main, Rows }

@Composable
fun AppMenu(app: AppEntry, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val favorites by prefs.favorites.collectAsState(emptyList())
    val rows by prefs.appRows.collectAsState(emptyList())
    val pkg = app.packageName
    val isSystem = remember(pkg) {
        runCatching { context.packageManager.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_SYSTEM != 0 }
            .getOrDefault(true)
    }
    var mode by remember { mutableStateOf(Mode.Main) }
    var newRow by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    LaunchedEffect(mode) { runCatching { first.requestFocus() } }

    fun start(intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        onDismiss()
    }
    // Re-read the stored list so rapid repeated presses never act on a stale snapshot.
    fun editFavorites(f: (List<String>) -> List<String>) {
        scope.launch { prefs.setFavorites(f(prefs.favorites.first())) }
    }

    if (newRow) {
        NameDialog("New row", "", onName = { name ->
            scope.launch {
                prefs.setAppRows(prefs.appRows.first() + AppRow(UUID.randomUUID().toString(), name, listOf(pkg)))
            }
        }, onDismiss = { newRow = false })
        return
    }

    val idx = favorites.indexOf(pkg)
    if (mode == Mode.Rows) {
        MenuDialog("Add to row", { mode = Mode.Main }) {
            rows.forEachIndexed { i, row ->
                val mark = if (pkg in row.packages) "[x] " else "[ ] "
                MenuButton(mark + row.name, if (i == 0) Modifier.focusRequester(first) else Modifier) {
                    scope.launch { prefs.setAppRows(toggleInRow(prefs.appRows.first(), row.id, pkg)) }
                }
            }
            MenuButton("New row", if (rows.isEmpty()) Modifier.focusRequester(first) else Modifier) { newRow = true }
            MenuButton("Back") { mode = Mode.Main }
        }
        return
    }

    val art by produceState<AppArt?>(null, pkg) { value = withContext(Dispatchers.IO) { loadAppArt(context, pkg, app.launchIntent) } }
    MenuDialog(app.label, onDismiss, icon = {
        art?.let { Image(it.image, null, Modifier.height(36.dp).aspectRatio(it.image.width.toFloat() / it.image.height).clip(RoundedCornerShape(8.dp))) }
    }) {
        MenuButton(if (idx >= 0) "Remove from favorites" else "Add to favorites", Modifier.focusRequester(first), primary = true) {
            editFavorites { toggleFavorite(it, pkg) }
        }
        if (idx >= 0) {
            MenuButton(if (idx > 0) "Move left" else "Move left (already first)") { editFavorites { moveLeft(it, pkg) } }
            MenuButton(if (idx < favorites.lastIndex) "Move right" else "Move right (already last)") {
                editFavorites { moveRight(it, pkg) }
            }
        }
        MenuButton("Add to row") { mode = Mode.Rows }
        MenuButton("Hide app") {
            scope.launch { prefs.setHidden(prefs.hidden.first() + pkg); onDismiss() }
        }
        MenuButton("App info") {
            start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
        }
        if (!isSystem) MenuButton("Uninstall") { start(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))) }
    }
}
