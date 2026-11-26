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
        CrushDialog("Add to row", { mode = Mode.Main }) {
            rows.forEach { row ->
                DialogRow((if (pkg in row.packages) "✓  " else "     ") + row.name) {
                    scope.launch { prefs.setAppRows(toggleInRow(prefs.appRows.first(), row.id, pkg)) }
                }
            }
            DialogRow("New row") { newRow = true }
        }
        return
    }

    val art by produceState<AppArt?>(null, pkg) { value = withContext(Dispatchers.IO) { loadAppArt(context, pkg, app.launchIntent) } }
    CrushDialog(app.label, onDismiss, icon = {
        art?.let { Image(it.image, null, Modifier.height(36.dp).aspectRatio(it.image.width.toFloat() / it.image.height).clip(RoundedCornerShape(8.dp))) }
    }) {
        if (idx < 0) DialogRow("Add to favorites") { editFavorites { toggleFavorite(it, pkg) } }
        if (idx >= 0) {
            DialogRow(if (idx > 0) "Move left" else "Move left (already first)") { editFavorites { moveLeft(it, pkg) } }
            DialogRow(if (idx < favorites.lastIndex) "Move right" else "Move right (already last)") { editFavorites { moveRight(it, pkg) } }
        }
        DialogRow("Add to row") { mode = Mode.Rows }
        DialogRow("App info") { start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))) }
        DialogGap()
        if (idx >= 0) DialogRow("Remove from favorites", destructive = true) { editFavorites { toggleFavorite(it, pkg) } }
        DialogRow("Hide app", destructive = true) { scope.launch { prefs.setHidden(prefs.hidden.first() + pkg); onDismiss() } }
        if (!isSystem) DialogRow("Uninstall", destructive = true) { start(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))) }
    }
}
