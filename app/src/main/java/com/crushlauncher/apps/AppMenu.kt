package com.crushlauncher.apps

import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.theme.CrushButton
import com.crushlauncher.ui.theme.CrushIcons
import androidx.compose.ui.graphics.vector.ImageVector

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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.crushlauncher.ui.theme.CrushDialog
import com.crushlauncher.ui.theme.DialogGap
import com.crushlauncher.ui.theme.DialogRow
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
internal fun ConfirmDialog(question: String, onYes: () -> Unit, onDismiss: () -> Unit) {
    // Focus lands on "No" (the first safe row), so a stray center press does not destroy data.
    CrushDialog(question, onDismiss, showBack = false) {
        DialogRow("No", onClick = onDismiss)
        DialogGap()
        DialogRow("Yes", destructive = true) { onYes(); onDismiss() }
    }
}

/** Asks for a name; blank input is ignored. */
@Composable
internal fun NameDialog(title: String, initial: String, onName: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { field.requestFocus() } }
    fun save() { if (text.isNotBlank()) { onName(text.trim()); onDismiss() } }
    CrushDialog(title, onDismiss, autoFocus = false) {
        BasicTextField(
            text, { text = it }, singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }), // the TV keyboard's check key saves
            textStyle = androidx.tv.material3.LocalTextStyle.current.copy(color = CrushColors.Text, fontSize = CrushType.Body),
            cursorBrush = SolidColor(CrushColors.Text),
            modifier = Modifier.fillMaxWidth().background(CrushColors.Background, RoundedCornerShape(6.dp))
                .padding(12.dp).focusRequester(field).dpadLeavesField(),
        )
        DialogRow("Save", onClick = ::save)
    }
}

private enum class Mode { Main, Rows }

/**
 * [onMove], when given, offers "Move": the menu closes and the tile goes into its moving state in the row it was opened from.
 * [fromRow], when given (a custom row of the user's), offers "Remove from" it.
 */
@Composable
fun AppMenu(app: AppEntry, onMove: (() -> Unit)? = null, fromRow: AppRow? = null, onDismiss: () -> Unit) {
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
    val rowReq = remember { FocusRequester() }
    val want = remember { arrayOfNulls<FocusRequester>(1) } // where focus goes once the list has changed
    // A long press opens this dialog while OK is still held: its repeats land on the first row and the release would click it.
    // After such a repeat (no fresh press first) the next click is swallowed.
    val stale = remember { BooleanArray(1) }
    val watch = Modifier.onPreviewKeyEvent { e ->
        if (e.type == KeyEventType.KeyDown && (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter)) {
            stale[0] = e.nativeKeyEvent.repeatCount > 0
        }
        false
    }
    @Composable
    fun Item(text: String, destructive: Boolean = false, req: FocusRequester? = null, icon: ImageVector? = null, onClick: () -> Unit) =
        DialogRow(text, (if (req != null) watch.focusRequester(req) else watch), destructive, icon = icon) {
            if (stale[0]) stale[0] = false else onClick()
        }
    fun start(intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        onDismiss()
    }
    // Re-read the stored list so rapid repeated presses never act on a stale snapshot.
    fun editFavorites(f: (List<String>) -> List<String>) {
        scope.launch { prefs.setFavorites(f(prefs.favorites.first())); onDismiss() } // dismiss after the write: leaving composition cancels this scope
    }

    if (newRow) {
        NameDialog("New row", "", onName = { name ->
            scope.launch {
                prefs.setAppRows(prefs.appRows.first() + AppRow(UUID.randomUUID().toString(), name, listOf(pkg)))
            }
            want[0] = rowReq; mode = Mode.Main // done: back to the main menu, on the entry we came from
        }, onDismiss = { newRow = false })
        return
    }

    val idx = favorites.indexOf(pkg)
    if (mode == Mode.Rows) {
        CrushDialog("Add to row", { want[0] = rowReq; mode = Mode.Main }) {
            rows.forEach { row ->
                Item((if (pkg in row.packages) "✓  " else "     ") + row.name) {
                    scope.launch { prefs.setAppRows(toggleInRow(prefs.appRows.first(), row.id, pkg)) }
                }
            }
            Item("New row") { newRow = true }
        }
        return
    }

    val art by produceState<AppArt?>(null, pkg) { value = withContext(Dispatchers.IO) { loadAppArt(context, pkg, app.launchIntent) } }
    CrushDialog(app.label, onDismiss, icon = {
        art?.let { Image(it.image, null, Modifier.height(36.dp).aspectRatio(it.image.width.toFloat() / it.image.height).clip(RoundedCornerShape(8.dp))) }
    }) {
        if (idx < 0) Item("Add to Apps row", icon = CrushIcons.Plus) { editFavorites { toggleFavorite(it, pkg) } }
        if (onMove != null) Item("Move", icon = CrushIcons.Move) { onDismiss(); onMove() }
        Item("Add to row", req = rowReq, icon = CrushIcons.ListPlus) { mode = Mode.Rows }
        Item("App info", icon = CrushIcons.Info) { start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))) }
        DialogGap()
        if (idx >= 0) Item("Remove from Apps row", destructive = true, icon = CrushIcons.Remove) { editFavorites { toggleFavorite(it, pkg) } }
        if (fromRow != null) Item("Remove from ${fromRow.name}", destructive = true, icon = CrushIcons.Remove) {
            scope.launch { prefs.setAppRows(toggleInRow(prefs.appRows.first(), fromRow.id, pkg)); onDismiss() }
        }
        Item("Hide", destructive = true, icon = CrushIcons.Hide) { scope.launch { prefs.setHidden(prefs.hidden.first() + pkg); onDismiss() } }
        if (!isSystem) Item("Uninstall", destructive = true, icon = CrushIcons.Trash) { start(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))) }
        LaunchedEffect(favorites) {
            val target = want[0] ?: return@LaunchedEffect
            withFrameNanos { }
            want[0] = null
            runCatching { target.requestFocus() }
        }
    }
}
