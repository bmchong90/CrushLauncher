package com.crushlauncher.ui.setup

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.crushlauncher.content.tvprovider.KEY_ASKED
import com.crushlauncher.content.tvprovider.READ_TV_LISTINGS
import com.crushlauncher.content.tvprovider.hasTvListings
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.theme.Bezel
import com.crushlauncher.ui.theme.CrushButton
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushListItem
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.theme.overallIndex
import com.crushlauncher.ui.widgets.CityPicker
import com.crushlauncher.ui.widgets.defaultUnit
import kotlinx.coroutines.launch

/** First-run setup: four short, skippable screens. Preferences are written as you go; Done (or Skip setup) only sets "setup.done". */
@Composable
fun SetupScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableStateOf(SetupStep.Location) }
    fun finish() { scope.launch { prefs.setString("setup.done", "true"); onDone() } }
    fun next() { stepAfter(SETUP_STEPS, step)?.let { step = it } ?: finish() }
    // On the first step Back does nothing: leaving the launcher mid-setup would be a dead end.
    BackHandler { step = stepBefore(SETUP_STEPS, step) }

    val first = step == SETUP_STEPS.first()
    val last = step == SETUP_STEPS.last()
    Box(Modifier.fillMaxSize().background(CrushColors.Background), contentAlignment = Alignment.Center) {
        Bezel(Modifier.width(680.dp)) {
            Column(Modifier.padding(CrushSpace.L), verticalArrangement = Arrangement.spacedBy(CrushSpace.M)) {
                Row(horizontalArrangement = Arrangement.spacedBy(CrushSpace.S), verticalAlignment = Alignment.CenterVertically) {
                    SETUP_STEPS.forEach {
                        Box(Modifier.size(8.dp).background(if (it == step) CrushColors.Accent else CrushColors.Hairline, CircleShape))
                    }
                }
                AnimatedContent(
                    step,
                    transitionSpec = { fadeIn(tween(CrushMotion.ScreenMs)) togetherWith fadeOut(tween(CrushMotion.ScreenMs / 2)) },
                    label = "setupStep",
                ) { s ->
                    val start = remember { FocusRequester() }
                    LaunchedEffect(Unit) { runCatching { start.requestFocus() } } // lands on the step's first control
                    Column(
                        Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()).focusRequester(start).focusGroup(),
                        verticalArrangement = Arrangement.spacedBy(CrushSpace.S),
                    ) {
                        when (s) {
                            SetupStep.Location -> LocationStep()
                            SetupStep.Listings -> ListingsStep()
                            SetupStep.Music -> MusicStep()
                            SetupStep.Look -> LookStep()
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(CrushSpace.S)) {
                    if (first) CrushButton(onClick = ::finish) { Text("Skip setup", fontSize = CrushType.Label) }
                    else CrushButton(onClick = { step = stepBefore(SETUP_STEPS, step) }) { Text("Back", fontSize = CrushType.Label) }
                    if (!first && !last) CrushButton(onClick = ::next) { Text("Skip", fontSize = CrushType.Label) }
                    CrushButton(onClick = ::next, primary = true) { Text(if (last) "Done" else "Next", fontSize = CrushType.Label) }
                }
            }
        }
    }
}

@Composable
private fun Heading(title: String, line: String) {
    Text(title, fontSize = CrushType.Title)
    Text(line, fontSize = CrushType.Body, color = CrushColors.TextDim)
}

/** Reads a pref and writes it back; the same keys Settings uses. */
@Composable
private fun pref(key: String, default: String): Pair<String, (String) -> Unit> {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val value =prefs.string(key, default).collectAsState(default).value
    return value to { v -> scope.launch { prefs.setString(key, v) } }
}

/** A label and a few pill buttons; the current one is filled. */
@Composable
private fun PillChoice(label: String, options: List<Pair<String, String>>, current: String, onPick: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CrushSpace.S)) {
        Text(label, fontSize = CrushType.Body, modifier = Modifier.width(150.dp))
        options.forEach { (text, value) ->
            CrushButton(onClick = { onPick(value) }, primary = value == current) { Text(text, fontSize = CrushType.Label) }
        }
    }
}

@Composable
private fun LocationStep() {
    val (city, setCity) = pref("weather.city", "")
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val (unit, setUnit) = pref("weather.unit", defaultUnit())
    val (h24, setH24) = pref("clock.24h", "false")
    Heading("Where are you?", if (city.isBlank()) "For the weather on Home. You can skip this." else "Weather city: $city")
    CityPicker(onPicked = { c ->
        scope.launch {
            prefs.setString("weather.city", c.name)
            prefs.setString("weather.lat", c.lat.toString())
            prefs.setString("weather.lon", c.lon.toString())
        }
    })
    PillChoice("Temperature", listOf("°F" to "F", "°C" to "C"), unit, setUnit)
    PillChoice("Clock", listOf("12 h" to "false", "24 h" to "true"), h24, setH24)
}

@Composable
private fun ListingsStep() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    var granted by remember { mutableStateOf(hasTvListings(context)) }
    var clickedAt by remember { mutableStateOf(0L) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        // The system skips the prompt silently once denied twice: fall back to app details, as Settings does.
        if (!it && System.currentTimeMillis() - clickedAt < 600) runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
    Heading("Shows and videos", "Lets Home list what you were watching and what your apps recommend.")
    if (granted) Text("Done", fontSize = CrushType.Body, color = CrushColors.Up)
    else CrushButton(onClick = {
        clickedAt = System.currentTimeMillis()
        scope.launch { prefs.setString(KEY_ASKED, "1") } // so Home does not ask a second time
        runCatching { launcher.launch(READ_TV_LISTINGS) }
    }) { Text("Allow access", fontSize = CrushType.Label) }
}

@Composable
private fun MusicStep() {
    val (source, setSource) = pref("music.source", "")
    Heading("Music", "Home can show what is playing.")
    listOf("Spotify" to "spotify", "Any app on this TV" to "device", "Not now" to "").forEach { (label, value) ->
        CrushListItem(
            selected = source == value,
            onClick = { setSource(value) },
            headlineContent = { Text(label, fontSize = CrushType.Body) },
            trailingContent = { if (source == value) Text("Selected", fontSize = CrushType.Label) },
        )
    }
    when (source) {
        "spotify" -> "Still needed: run the login script from your PC once."
        "device" -> "Still needed: allow access in Settings > Spotify of this launcher."
        else -> null
    }?.let { Text(it, fontSize = CrushType.Label, color = CrushColors.TextDim) }
}

@Composable
private fun LookStep() {
    val (style, setStyle) = pref("apps.style", "cards")
    val (overall, setOverall) = pref("size.overall", "")
    Heading("Look", "Both apply right away and can be changed later.")
    PillChoice("App rows", listOf("Cards" to "cards", "Icons" to "icons"), style, setStyle)
    val sizes = listOf("70" to "70", "80" to "80", "90" to "90", "100" to "100")
    PillChoice("Size %", sizes, sizes[overallIndex(overall)].second, setOverall)
}
