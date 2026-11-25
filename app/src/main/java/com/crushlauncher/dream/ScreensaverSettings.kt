package com.crushlauncher.dream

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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Button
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

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Screensaver", fontSize = 20.sp)
        Screensavers.all.forEach { s ->
            Button(onClick = { scope.launch { prefs.setString("screensaver.id", s.id) } }) {
                Text(if (s.id == active.id) "✓ ${s.name}" else s.name, fontSize = 16.sp)
            }
        }
        Button(onClick = { previewing = true }) { Text("Preview", fontSize = 16.sp) }
        Button(onClick = {
            fun open(action: String) = context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            try {
                open(Settings.ACTION_DREAM_SETTINGS)
            } catch (_: ActivityNotFoundException) {
                runCatching { open(Settings.ACTION_SETTINGS) }
            }
        }) { Text("Open system screensaver settings", fontSize = 16.sp) }
        Text("Choose CrushLauncher there once as the system screen saver.", fontSize = 14.sp)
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
            ) { active.content() }
        }
    }
}
