package com.crushlauncher.ui.setup

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.tv.material3.Text
import com.crushlauncher.content.tvprovider.KEY_ASKED
import com.crushlauncher.content.tvprovider.READ_TV_LISTINGS
import com.crushlauncher.content.tvprovider.hasTvListings
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.theme.CrushButton
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushListItem
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.CrushSwitch
import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.theme.overallIndex
import com.crushlauncher.media.hasListenerAccess
import com.crushlauncher.media.openNotificationAccess
import com.crushlauncher.update.Updater
import com.crushlauncher.media.openNotificationAccess
import com.crushlauncher.ui.widgets.CityPicker
import com.crushlauncher.ui.widgets.DEFAULT_TICKERS
import com.crushlauncher.ui.widgets.Ticker
import com.crushlauncher.ui.widgets.parseTickers
import com.crushlauncher.ui.widgets.defaultUnit
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** First-run setup: a few short, skippable screens. Preferences are written as you go; Done only sets "setup.done". */
@Composable
fun SetupScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableStateOf(SetupStep.Location) }
    fun finish() { scope.launch { prefs.setString("setup.done", "true"); onDone() } }
    fun next() { stepAfter(SETUP_STEPS, step)?.let { step = it } ?: finish() }
    // "false" means setup was re-run from Settings (a first run is unset): there, Back on step 1 leaves setup. On a first run it does nothing.
    val rerun = prefs.string("setup.done", "").collectAsState("").value == "false"
    BackHandler { if (step != SETUP_STEPS.first()) step = stepBefore(SETUP_STEPS, step) else if (rerun) finish() }

    val first = step == SETUP_STEPS.first()
    val last = step == SETUP_STEPS.last()
    Box(Modifier.fillMaxSize().background(CrushColors.Background), contentAlignment = Alignment.Center) {
        run {
            Column(Modifier.width(560.dp).padding(CrushSpace.L), verticalArrangement = Arrangement.spacedBy(CrushSpace.M)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CrushSpace.M)) {
                    if (!first) CrushButton(onClick = { step = stepBefore(SETUP_STEPS, step) }) { Text("‹  Back", fontSize = CrushType.Label) }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        SETUP_STEPS.forEach {
                            Box(Modifier.size(6.dp).background(if (it == step) CrushColors.Accent else CrushColors.Hairline, CircleShape))
                        }
                            Text("Step ${SETUP_STEPS.indexOf(step) + 1} of ${SETUP_STEPS.size}", fontSize = CrushType.Caption, color = CrushColors.TextDim, modifier = Modifier.padding(start = CrushSpace.S))
                    }
                }
                val nextButton = remember { FocusRequester() }
                val citySearch = remember { FocusRequester() }
                AnimatedContent(
                    step,
                    transitionSpec = { fadeIn(tween(CrushMotion.ScreenMs)) togetherWith fadeOut(tween(CrushMotion.ScreenMs / 2)) },
                    label = "setupStep",
                ) { s ->
                    val start = remember { FocusRequester() }
                    var focusIn by remember { mutableStateOf(false) }
                    // Step 1 starts on the city Search button (the field would pop up the TV keyboard); the music and stocks steps start on the chosen option.
                    // A step with nothing to focus (Listings once access is allowed) falls back to Next.
                    LaunchedEffect(Unit) {
                        runCatching { (if (s == SetupStep.Location) citySearch else start).requestFocus() }
                        awaitFrame()
                        if (!focusIn) runCatching { nextButton.requestFocus() }
                    }
                    Column(
                        Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()).onFocusChanged { focusIn = it.hasFocus }
                            .then(if (s == SetupStep.Music || s == SetupStep.Stocks) Modifier else Modifier.focusRequester(start)).focusGroup(),
                        verticalArrangement = Arrangement.spacedBy(CrushSpace.S),
                    ) {
                        when (s) {
                            SetupStep.Location -> LocationStep(citySearch)
                            SetupStep.Stocks -> StocksStep(start)
                            SetupStep.Listings -> ListingsStep()
                            SetupStep.Music -> MusicStep(start)
                            SetupStep.Extras -> ExtrasStep()
                            SetupStep.Look -> LookStep()
                        }
                    }
                }
                // Filled only while focused: an always-filled Next read as "focused" even when focus was on a choice above.
                var nextFocused by remember { mutableStateOf(false) }
                Row(horizontalArrangement = Arrangement.spacedBy(CrushSpace.S)) {
                    CrushButton(
                        onClick = ::next,
                        Modifier.focusRequester(nextButton).onFocusChanged { nextFocused = it.isFocused },
                        primary = nextFocused,
                    ) {
                        if (last) {
                            // Done gets a filled badge at body size so it reads as the finish, not another step.
                            Text(
                                "Done", fontSize = CrushType.Body, color = CrushColors.OnAccent, maxLines = 1,
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(CrushColors.Accent).padding(horizontal = 14.dp, vertical = 2.dp),
                            )
                        } else Text("Next  ›", fontSize = CrushType.Label)
                    }
                }
            }
        }
    }
}

@Composable
private fun Heading(title: String, line: String) {
    Text(title, fontSize = CrushType.Heading)
    Text(line, fontSize = CrushType.Label, color = CrushColors.TextDim)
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
        Text(label, fontSize = CrushType.Label, modifier = Modifier.width(150.dp))
        options.forEach { (text, value) ->
            CrushButton(onClick = { onPick(value) }, primary = value == current) { Text(text, fontSize = CrushType.Label) }
        }
    }
}

@Composable
private fun LocationStep(searchFocus: FocusRequester) {
    val (city, setCity) = pref("weather.city", "")
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val (unit, setUnit) = pref("weather.unit", defaultUnit())
    val (h24, setH24) = pref("clock.24h", "false")
    Heading("Where are you?", if (city.isBlank()) "For the weather on Home. Optional." else "Weather: $city")
    CityPicker(searchFocus = searchFocus, onPicked = { c ->
        scope.launch {
            prefs.setString("weather.city", c.name)
            prefs.setString("weather.lat", c.lat.toString())
            prefs.setString("weather.lon", c.lon.toString())
        }
    })
    PillChoice("Temperature", listOf("°C" to "C", "°F" to "F"), unit, setUnit)
    PillChoice("Clock", listOf("12 h" to "false", "24 h" to "true"), h24, setH24)
}

@Composable
private fun StocksStep(start: FocusRequester) {
    val (show, setShow) = pref("tickers.show", "-")
    val (raw, setRaw) = pref("tickers.symbols", "")
    Heading("Stocks in the top bar?", "Prices next to the clock. Optional.")
    val options = listOf("Show them" to "true", "Not now" to "false")
    val focusOn = if (show == "false") "false" else "true"
    options.forEach { (label, value) ->
        CrushListItem(
            selected = show == value,
            onClick = { setShow(value) },
            headlineContent = { Text(label, fontSize = CrushType.Label) },
            modifier = if (focusOn == value) Modifier.focusRequester(start) else Modifier,
            trailingContent = { if (show == value) Text("Selected", fontSize = CrushType.Label) },
        )
    }
    // Under the choices, not after the list: the step scrolls, and a note at the end was out of view.
    Text("Change or hide them later in Settings > Home > Top bar > Stocks.", fontSize = CrushType.Label, color = CrushColors.TextDim)
    if (show == "true") {
        val chosen = parseTickers(raw)
        (DEFAULT_TICKERS + SETUP_PICKS + chosen).distinctBy { it.symbol }.forEach { t ->
            val on = chosen.any { it.symbol == t.symbol }
            CrushListItem(
                selected = on,
                onClick = { setRaw(Json.encodeToString(if (on) chosen.filter { it.symbol != t.symbol } else chosen + t)) },
                headlineContent = { Text("${t.label} (${t.symbol})", fontSize = CrushType.Label) },
                trailingContent = { if (on) Text("Shown", fontSize = CrushType.Label) },
            )
        }
    }
}

/** A few popular extras to pick from in setup (more can be searched in Settings); more than fit turn the bar's stocks into a slow ticker. */
private val SETUP_PICKS = listOf(
    Ticker("ETH-USD", "ETH"),
    Ticker("^DJI", "Dow"),
    Ticker("AAPL", "Apple"),
    Ticker("NVDA", "Nvidia"),
    Ticker("MSFT", "Microsoft"),
    Ticker("TSLA", "Tesla"),
)

@Composable
private fun ListingsStep() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    var granted by remember { mutableStateOf(hasTvListings(context)) }
    var denied by remember { mutableStateOf(false) }
    var clickedAt by remember { mutableStateOf(0L) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = hasTvListings(context) } // back from system Settings
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        denied = !it
        // The system skips the prompt silently once denied twice: fall back to app details, as Settings does.
        if (!it && System.currentTimeMillis() - clickedAt < 600) runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
    Heading("Shows and videos", "Lets Home show what you were watching and app picks.")
    if (granted) Text("Access allowed ✓", fontSize = CrushType.Label, color = CrushColors.Up)
    else {
        if (denied) Text("Not allowed. Try again or press Next to skip.", fontSize = CrushType.Label, color = CrushColors.TextDim)
        CrushButton(onClick = {
            clickedAt = System.currentTimeMillis()
            scope.launch { prefs.setString(KEY_ASKED, "1") } // so Home does not ask a second time
            runCatching { launcher.launch(READ_TV_LISTINGS) }
        }) { Text("Allow access", fontSize = CrushType.Label) }
    }
}

@Composable
private fun MusicStep(start: FocusRequester) {
    val (saved, setSource) = pref("music.source", "-")
    val source = if (saved == "-") "device" else saved // nothing chosen yet means any app
    Heading("Music", "Show what is playing on Home.")
    val options = listOf("Any app on this TV" to "device", "Not now" to "", "Advanced: Spotify account" to "spotify")
    options.forEach { (label, value) ->
        CrushListItem(
            selected = source == value,
            onClick = { setSource(value) },
            headlineContent = { Text(label, fontSize = CrushType.Label) },
            modifier = if (source == value) Modifier.focusRequester(start) else Modifier,
            trailingContent = { if (source == value) Text("Selected", fontSize = CrushType.Label) },
        )
    }
    val context = LocalContext.current
    var noScreen by remember { mutableStateOf(false) }
    var access by remember { mutableStateOf(hasListenerAccess(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { access = hasListenerAccess(context) }
    val dim = CrushColors.TextDim
    when (source) {
        "spotify" -> Text("Needs linking from a computer; the steps are in the setup guide in the README.", fontSize = CrushType.Label, color = dim)
        "device" -> when {
            access -> Text("Can see what is playing ✓", fontSize = CrushType.Label, color = CrushColors.Up)
            noScreen -> Text("To show music from any app, this TV needs a one-time setting from a computer (see the setup guide in the README).", fontSize = CrushType.Label, color = dim)
            else -> CrushButton(onClick = { noScreen = !openNotificationAccess(context) }) { Text("Allow access to see what's playing", fontSize = CrushType.Label) }
        }
    }
    Text("You can do this later in Settings > Music.", fontSize = CrushType.Label, color = dim)
}

@Composable
private fun ExtrasStep() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val (reactive, setReactive) = pref("music.reactive", "false")
    val (auto, setAuto) = pref(Updater.PREF_AUTO, "true")
    var denied by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) scope.launch { prefs.setString("music.reactive", "true") }
    }
    Heading("Two good extras", "We recommend both. Turn either off anytime in Settings.")
    CrushListItem(
        selected = reactive == "true",
        onClick = {
            val granted = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            when {
                reactive == "true" -> setReactive("false")
                granted -> setReactive("true")
                else -> permission.launch(Manifest.permission.RECORD_AUDIO)
            }
        },
        headlineContent = { Text("Visuals that move with your music", fontSize = CrushType.Label) },
        supportingContent = {
            Text(
                if (reactive == "true") "On. The glow and visuals now pulse to whatever is playing."
                else "The glow and visuals pulse to whatever is playing. Android will then ask about the microphone: choose Allow. " +
                    "Crush never records; it only reads the TV's own sound level.",
                fontSize = CrushType.Caption, color = CrushColors.TextDim,
            )
        },
        trailingContent = { CrushSwitch(reactive == "true", null) },
    )
    if (denied && reactive != "true") Text("Not allowed this time. Select it again to get the prompt back.", fontSize = CrushType.Label, color = CrushColors.TextDim)
    CrushListItem(
        selected = auto == "true",
        onClick = { setAuto(if (auto == "true") "false" else "true") },
        headlineContent = { Text("Stay up to date automatically", fontSize = CrushType.Label) },
        supportingContent = { Text("New versions download on their own. Android asks you before each install.", fontSize = CrushType.Caption, color = CrushColors.TextDim) },
        trailingContent = { CrushSwitch(auto == "true", null) },
    )
}

@Composable
private fun LookStep() {
    val (style, setStyle) = pref("apps.style", "icons")
    val (overall, setOverall) = pref("size.overall", "")
    Heading("Look", "Applies now. Change anytime in Settings.")
    PillChoice("App rows", listOf("Cards" to "cards", "Icons" to "icons"), style, setStyle)
    // Settings keeps the finer 70/80/90/100 steps; a stored 90 shows here as Large.
    val current = when (overallIndex(overall)) { 0 -> "70"; 1 -> "80"; else -> "100" }
    PillChoice("Size", listOf("Small" to "70", "Default" to "80", "Large" to "100"), current, setOverall)
}
