package com.crushlauncher.dream

import com.crushlauncher.ui.settings.ActionRow
import com.crushlauncher.ui.settings.ChoiceRow

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import com.crushlauncher.ui.theme.LocalBaseDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import com.crushlauncher.data.Prefs
import kotlinx.coroutines.launch

@Composable
fun ScreensaverSettings() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val firstId = Screensavers.all.first().id
    val activeId by prefs.string("screensaver.id", firstId).collectAsState(firstId)
    val active = Screensavers.byId(activeId)
    var previewing by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        // Two savers: OK cycles. Past four this should open a list sub-screen.
        val next = Screensavers.all[(Screensavers.all.indexOf(active) + 1) % Screensavers.all.size]
        ChoiceRow("Screensaver", active.name, { scope.launch { prefs.setString("screensaver.id", next.id) } })
        ActionRow("Preview", { previewing = true })
        ActionRow("Set as system screensaver", {
            fun open(action: String) = context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            try {
                open(Settings.ACTION_DREAM_SETTINGS)
            } catch (_: ActivityNotFoundException) {
                runCatching { open(Settings.ACTION_SETTINGS) }
            }
        }, description = "Choose CrushLauncher there once as the system screen saver.")
    }

    if (previewing) {
        val focus = remember { FocusRequester() }
        Dialog(
            onDismissRequest = { previewing = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            LaunchedEffect(Unit) { focus.requestFocus() }
            Box(
                Modifier.fillMaxSize().background(Color.Black)
                    .focusRequester(focus)
                    .onKeyEvent { if (it.type == KeyEventType.KeyDown) { previewing = false; true } else false }
                    .focusable(),
            ) { CompositionLocalProvider(LocalBaseDensity provides LocalDensity.current) { active.content() } } // the real screensaver is not scaled: nor is its preview
        }
    }
}
