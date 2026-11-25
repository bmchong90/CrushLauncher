package com.crushlauncher.media

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import com.crushlauncher.ui.theme.CrushMotion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.Bezel
import com.crushlauncher.ui.theme.NoTextScale
import com.crushlauncher.ui.theme.CrushFont
import androidx.compose.ui.unit.sp
import com.crushlauncher.ui.theme.CrushDims
import com.crushlauncher.ui.theme.CrushIconButton
import com.crushlauncher.ui.theme.CrushIcons
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.CrushSurface
import com.crushlauncher.ui.theme.CrushType

/** The picker row's height (116 dp art, two caption lines, paddings); only its top ~11% shows below the fold. */
private val PickerH = 190.dp
private val shadow =Shadow(Color.Black.copy(alpha = 0.8f), blurRadius = 10f)
private fun style(size: androidx.compose.ui.unit.TextUnit, dim: Boolean = false) =
    TextStyle(fontFamily = CrushFont, fontSize = size, fontFeatureSettings = "tnum", letterSpacing = 0.sp, color = if (dim) CrushColors.TextDim else CrushColors.Text, shadow = shadow)

/** The player keeps its own sizes: the text-size setting does not apply here. */
@Composable
fun PlayerScreen(onBack: () -> Unit) = NoTextScale { PlayerContent(onBack) }

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun PlayerContent(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val levels = rememberAudioLevels()
    val source by Music.source.collectAsState()
    val ready by Music.ready.collectAsState()
    val link by Spotify.link.collectAsState()
    val np by Music.nowPlaying.collectAsState()
    val picker by Spotify.picker.collectAsState()
    val notice by Spotify.notice.collectAsState()
    val colors by Music.palette.collectAsState()
    val spotify = source == MusicSource.Spotify // the playlist row, notices and link errors are Spotify's
    val playFocus = remember { FocusRequester() }
    val firstPick = remember { FocusRequester() }

    Box(Modifier.fillMaxSize().background(CrushColors.Background)) {
        if (ready) {
            Visualizer(Modifier.fillMaxSize().alpha(0.8f), levels, colors)
        } else {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(CrushSpace.S)) {
                Text("No music source yet", fontSize = CrushType.Title)
                Text(
                    when (source) {
                        MusicSource.Spotify -> "Spotify is not linked. The steps are in the Spotify section of the setup guide."
                        MusicSource.Device -> "Allow access to what is playing in Settings, Music."
                        MusicSource.Off -> "Choose one in Settings, Music."
                    },
                    fontSize = CrushType.Body, color = CrushColors.TextDim,
                )
                Text("Press Back to return.", fontSize = CrushType.Body, color = CrushColors.TextDim)
            }
            return@Box
        }
        val hasPicker = spotify && picker.isNotEmpty()
        var inPicker by remember { mutableStateOf(false) }
        if (!hasPicker) inPicker = false
        val scroll = animateFloatAsState(if (inPicker) 1f else 0f, CrushMotion.snap(), label = "player-page")
        BackHandler(enabled = inPicker) { playFocus.requestFocus() } // Back from the picker returns to the transport first
        val peek = peekHeight(PickerH.value).dp
        // The page is one column taller than the screen, moved with a single translationY read in a layer.
        BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true).graphicsLayer { translationY = pageShift(scroll.value, (PickerH + CrushDims.ScreenPadding - peek).toPx()) }) {
            // The picker row has 8dp of content padding for focus scale, so everything else is inset the same 8dp.
            Row(Modifier.fillMaxWidth().height(this@BoxWithConstraints.maxHeight -(if (hasPicker) peek else 0.dp)).graphicsLayer { alpha = 1f - 0.4f * scroll.value }
                .padding(start = CrushDims.ScreenPadding, top = CrushDims.ScreenPadding, bottom = if (hasPicker) 48.dp else CrushDims.ScreenPadding, end = CrushDims.ScreenPadding), horizontalArrangement = Arrangement.spacedBy(CrushSpace.Xl), verticalAlignment = Alignment.CenterVertically) {
                Bezel(Modifier.size(264.dp), radius = 24.dp, core = CrushColors.Surface) {
                    np?.artUrl?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(CrushSpace.S)) {
                    Text("NOW PLAYING", style = CrushType.Eyebrow.copy(shadow = shadow), color = CrushColors.TextDim)
                    Text(np?.title ?: "Nothing playing", style = CrushType.Hero.copy(fontSize = 36.sp, shadow = shadow), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    np?.let {
                        Text(it.artists, style = style(CrushType.Heading), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (it.album.isNotEmpty()) Text(it.album, style = style(CrushType.Body, dim = true), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Progress(np)
                    Row(horizontalArrangement = Arrangement.spacedBy(CrushSpace.M), verticalAlignment = Alignment.CenterVertically) {
                        CrushIconButton(CrushIcons.Previous, "Previous", { Music.previous() }, size = 48.dp)
                        CrushIconButton(
                            if (np?.isPlaying == true) CrushIcons.Pause else CrushIcons.Play,
                            if (np?.isPlaying == true) "Pause" else "Play",
                            { Music.toggle() },
                            Modifier.focusRequester(playFocus),
                            size = 56.dp,
                        )
                        CrushIconButton(CrushIcons.Next, "Next", { Music.next() }, size = 48.dp)
                    }
                    val status = (if (spotify) notice ?: (link as? Link.Error)?.message else null) ?: np?.deviceName?.let { "Playing on $it" }
                    if (status != null) Text(status, style = style(CrushType.Label, dim = true), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (hasPicker) {
                // Coming down from the transport lands on the first item (or the last one used), not whichever is under it.
                LazyRow(Modifier.fillMaxWidth().height(PickerH).graphicsLayer { alpha = 0.35f + 0.65f * scroll.value }.onFocusChanged { inPicker = it.hasFocus }.focusRestorer { firstPick }, contentPadding = PaddingValues(start = CrushDims.ScreenPadding - CrushSpace.S + CrushSpace.S, end = CrushDims.ScreenPadding, top = CrushSpace.S, bottom = CrushSpace.S), horizontalArrangement = Arrangement.spacedBy(CrushSpace.M)) {
                    itemsIndexed(picker, key = { _, it -> it.uri }) { i, item ->
                        CrushSurface(
                            onClick = { Spotify.playContext(item.uri) },
                            container = Color.Black.copy(alpha = 0.35f),
                            modifier = if (i == 0) Modifier.focusRequester(firstPick) else Modifier,
                        ) {
                            Column(Modifier.width(128.dp).padding(CrushSpace.S - 2.dp), verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs)) {
                                Box(Modifier.size(116.dp).clip(RoundedCornerShape(6.dp)).background(CrushColors.Surface)) {
                                    item.imageUrl?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                                }
                                Text(item.name, fontSize = CrushType.Caption, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
        // A soft fade over the peeking row; gone once it has scrolled in.
        if (hasPicker) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(32.dp).graphicsLayer { alpha = 1f - scroll.value }.background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.5f)))))
        }
    }
    LaunchedEffect(ready) { runCatching { playFocus.requestFocus() } } // the button only exists once linked
}

@Composable
private fun Progress(np: NowPlayingState?) {
    val pos by rememberPositionMs(np)
    val dur = np?.durationMs ?: 0L
    val fraction = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    Column(verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs)) {
        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.2f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(CrushColors.Accent))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(pos), style = style(CrushType.Caption, dim = true))
            Text(formatTime(dur), style = style(CrushType.Caption, dim = true))
        }
    }
}
