package com.crushlauncher.media

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.luminance
import kotlin.math.sin
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.crushlauncher.ui.theme.pingPongMarquee
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.util.lerp
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushFocus
import com.crushlauncher.ui.theme.CrushIcons
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.widgets.LocalStrip
import com.crushlauncher.ui.widgets.StripGrid
import com.crushlauncher.ui.widgets.StripIcon
import com.crushlauncher.ui.widgets.StripStop
import com.crushlauncher.ui.widgets.onLine
import com.crushlauncher.ui.widgets.onLineCentered
import com.crushlauncher.ui.widgets.stripExtra

/**
 * The music group of the live bar. No source or not ready: only the note icon (a "Set up music" caption fades in on
 * focus) and it opens the Music settings. Otherwise a fixed-width group: cover and title over artist on lines 1-2, the
 * player buttons on line 3 and progress with times on line 4 (both revealed when the bar is expanded). [hug]: as wide as
 * the title (between [NowPlayingWidth] and 1.6 times that) instead of fixed.
 */
@Composable
fun NowPlayingWidget(onOpenPlayer: () -> Unit, width: Dp = NowPlayingWidth, titleSize: TextUnit = CrushType.Label, ignoreShowPref: Boolean = false, hug: Boolean = false) {
    val context = LocalContext.current
    val show by remember { Prefs(context).string("music.showWidget", "true") }.collectAsState("true")
    if (show != "true" && !ignoreShowPref) return
    MusicActive()
    val strip = LocalStrip.current
    val source by Music.source.collectAsState()
    val ready by Music.ready.collectAsState()
    val s = Music.nowPlaying.collectAsState().value
    val setup = source == MusicSource.Off || !ready
    // Spotify linked but silent: the full card in an empty form, so play is one press away (Music.toggle starts Connect playback).
    val idle = s == null && !setup && source == MusicSource.Spotify
    // On the whole group, so play/pause also works while focus is on the prev/play/next buttons.
    val keys = Modifier.onKeyEvent { e ->
        val k = e.key
        if (e.type == KeyEventType.KeyDown && (k == Key.MediaPlayPause || k == Key.MediaPlay || k == Key.MediaPause)) { Music.toggle(); true } else false
    }
    val position by rememberPositionMs(s)
    var groupFocused by remember { mutableStateOf(false) }
    val hint by animateFloatAsState(if (groupFocused && !strip.asleep) 1f else 0f, CrushMotion.fade(), label = "setup-hint")
    val glow = LocalMusicGlow.current
    val glass = glow != null && !setup && (s != null || idle)
    val palette by Music.palette.collectAsState()
    val barColor = remember(palette) { palette.maxByOrNull { it.luminance() }?.takeIf { it.luminance() > 0.3f } ?: Color.White.copy(alpha = 0.9f) } // brightest palette colour, white if the palette is dark
    // Paused: the bars go grey and the progress row dims, crossfading with play.
    val rest by animateFloatAsState(if (idle || (s != null && !s.isPlaying)) 1f else 0f, CrushMotion.fade(), label = "paused") // idle is drawn as a paused card
    val art = rememberTinyArt(if (glass) s?.artUrl else null)
    Box {
    // Own layer behind the group; as tall as the visible part of the bar (compact lines 1-2, or all four lines when expanded).
    // Outer box matches the group; the card inside is shorter when compact. A layout result outside its constraints is centred, which pushed the card down when docked.
    if (glass && glow != null) Box(Modifier.matchParentSize()) {
        Box(
            Modifier.layout { m, c ->
                val h = lerp((StripGrid.Compact + 12.dp).toPx(), (StripGrid.Full + 12.dp).toPx(), strip.grow.value).roundToInt()
                val p = m.measure(Constraints.fixed(c.maxWidth, h))
                layout(c.maxWidth, h) { p.place(0, 0) }
            }.musicGlass(glow, art, rest = { rest }),
        )
    }
    Column(
        Modifier.then(if (setup) Modifier else (if (hug) Modifier.widthIn(NowPlayingWidth, NowPlayingWidth * 1.6f).width(IntrinsicSize.Max) else Modifier.width(width)).padding(horizontal = 4.dp)).then(keys).onFocusChanged { strip.inMusic = it.hasFocus; groupFocused = it.hasFocus }.focusGroup(),
    ) {
        if (setup) StripStop("music", { strip.openSection("spotify") }) {
            Column {
                Box(Modifier.height(StripGrid.Compact), contentAlignment = Alignment.CenterStart) { SetupIcon() }
                // Always laid out and only faded in on focus, so nothing moves; the group is as wide as this caption.
                Text("Set up music", Modifier.onLine(StripGrid.Line3).graphicsLayer { alpha = hint }, fontSize = CrushType.Label, color = CrushColors.TextDim, maxLines = 1)
                Box(Modifier.height(StripGrid.Line4.height))
            }
        } else {
            // Lines 3-4. Idle: inside the stop, so the whole card is one focus area.
            val playStop = remember { FocusRequester() }
            val extra = @Composable {
                // The stop above pads 6 dp below its two lines; pulling this up by that puts lines 3-4 on the grid.
                if (s != null || idle) Column(Modifier.stripExtra(strip).offset(y = (-6).dp)) {
                    val b = StripGrid.Line3.height
                    // The equalizer sits at the end of the controls' row, so the title above gets the full width.
                    Row(Modifier.fillMaxWidth().padding(start = 2.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val playing = s?.isPlaying == true
                        if (idle) IdleTransport(b, groupFocused && !strip.asleep) else {
                            StripIcon("music.prev", CrushIcons.Previous, "Previous", Music::previous, track = false, size = b)
                            StripIcon("music.play", if (playing) CrushIcons.Pause else CrushIcons.Play, if (playing) "Pause" else "Play", Music::toggle, track = false, size = b, modifier = Modifier.focusRequester(playStop))
                            StripIcon("music.next", CrushIcons.Next, "Next", Music::next, track = false, size = b)
                        }
                        Spacer(Modifier.weight(1f))
                        Bars(playing, androidx.compose.ui.graphics.lerp(barColor, CrushColors.TextDim.copy(alpha = 0.5f), rest))
                    }
                    // Lifted 4 dp so the times keep 12 dp to the card's bottom edge.
                    Row(Modifier.offset(y = (-4).dp).padding(horizontal = 8.dp).fillMaxWidth().height(StripGrid.Line4.height).graphicsLayer { alpha = 1f - 0.5f * rest }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (idle || (s != null && s.durationMs > 0)) {
                            val dur = s?.durationMs ?: 0L
                            Text(formatTime(position), style = CrushType.Tabular, fontSize = TimeSize, color = CrushColors.TextDim, maxLines = 1)
                            Box(Modifier.weight(1f).height(2.dp).background(Color.White.copy(alpha = 0.18f), RoundedCornerShape(1.dp))) {
                                Box(Modifier.fillMaxHeight().fillMaxWidth((if (dur > 0) position.toFloat() / dur else 0f).coerceIn(0f, 1f)).background(androidx.compose.ui.graphics.lerp(CrushColors.Accent, CrushColors.TextDim, rest), RoundedCornerShape(1.dp))) // grey while paused
                            }
                            Text(if (idle) "--:--" else formatTime(dur), style = CrushType.Tabular, fontSize = TimeSize, color = CrushColors.TextDim, maxLines = 1)
                        }
                    }
                }
            }
            // Idle: the same card at rest with placeholder content; OK anywhere plays. Padded inside so lines 3-4 keep their place.
            StripStop("music", if (idle) Music::toggle else onOpenPlayer, if (s != null) Modifier.focusProperties { down = playStop } else Modifier, padding = if (idle) 0.dp else 8.dp) { lit -> // DOWN from the title lands on play, not previous
                // Focused: a small full-screen mark in the card's top right says OK opens the player; the title always leaves room for it.
                val mark by animateFloatAsState(if (lit) 1f else 0f, CrushMotion.fade(150), label = "full-mark")
                if (!idle) Icon(CrushIcons.Fullscreen, "Open player", Modifier.align(Alignment.TopEnd).onLineCentered(StripGrid.Line1).size(12.dp).graphicsLayer { alpha = mark }, tint = CrushColors.TextDim)
                val titleColor = if (s == null && !idle) CrushColors.TextDim else CrushColors.Text
                Column {
                Row(Modifier.then(if (idle) Modifier.padding(horizontal = 8.dp, vertical = 6.dp) else Modifier).fillMaxWidth().height(StripGrid.Compact), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(30.dp).clip(CrushFocus.TileShape).background(if (idle) Brush.verticalGradient(listOf(CrushColors.SurfaceHigh, CrushColors.Surface)) else SolidColor(Color.White.copy(alpha = 0.06f)))) {
                        s?.artUrl?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                            ?: Icon(CrushIcons.Note, null, Modifier.align(Alignment.Center).size(18.dp), tint = CrushColors.TextDim)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(s?.title ?: "Nothing playing", Modifier.onLine(StripGrid.Line1).padding(end = 16.dp).pingPongMarquee(TextStyle(fontSize = titleSize, fontWeight = FontWeight.Medium), titleColor), fontSize = titleSize, fontWeight = FontWeight.Medium, color = titleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(s?.artists ?: if (idle) "Press play to start" else "", Modifier.onLine(StripGrid.Line2).pingPongMarquee(TextStyle(fontSize = CrushType.Caption), CrushColors.TextDim), fontSize = CrushType.Caption, color = CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (idle) extra()
                }
            }
            if (!idle) extra()
        }
    }
    }
}

/** The paused card's transport row for the idle card: dim previous and next (nothing to skip), play lights up with the card's focus. */
@Composable
private fun IdleTransport(size: Dp, lit: Boolean) {
    val fill by animateColorAsState(if (lit) CrushColors.Text else Color.Transparent, CrushMotion.fade(150), label = "idle-play")
    val glyph by animateColorAsState(if (lit) CrushColors.Background else CrushColors.Text, CrushMotion.fade(150), label = "idle-glyph")
    val scale by animateFloatAsState(if (lit) 1.08f else 1f, CrushMotion.fade(150), label = "idle-scale")
    Box(Modifier.size(size), contentAlignment = Alignment.Center) { Icon(CrushIcons.Previous, null, Modifier.size(size * 0.55f), tint = CrushColors.Text.copy(alpha = 0.35f)) }
    Box(Modifier.size(size).graphicsLayer { scaleX = scale; scaleY = scale }.background(fill, CircleShape), contentAlignment = Alignment.Center) { Icon(CrushIcons.Play, "Play music", Modifier.size(size * 0.55f), tint = glyph) }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) { Icon(CrushIcons.Next, null, Modifier.size(size * 0.55f), tint = CrushColors.Text.copy(alpha = 0.35f)) }
}

/** The group's width in the bar. */
val NowPlayingWidth = 238.dp
private val TimeSize = 11.sp
private const val BARS = 4

/** The placeholder's note icon with its accent dot. */
@Composable
private fun SetupIcon() {
    Box(Modifier.size(20.dp)) {
        Icon(CrushIcons.Note, null, Modifier.fillMaxSize(), tint = CrushColors.TextDim)
        Box(Modifier.size(6.dp).align(Alignment.TopEnd).offset(x = 1.dp, y = (-1).dp).background(CrushColors.Accent, CircleShape))
    }
}

/**
 * Equalizer bars on the glass clock (about 30 updates a second, one layer of its own). With real audio capture each bar
 * follows its own frequency band; otherwise they move gently at the song's tempo. Paused they settle to dots.
 */
@Composable
private fun Bars(playing: Boolean, color: Color) {
    val glow = LocalMusicGlow.current
    val on = animateFloatAsState(if (playing) 1f else 0f, tween(200), label = "bars")
    Canvas(Modifier.size(width = 20.dp, height = 16.dp).graphicsLayer {}) {
        val w = size.width / (BARS * 2 - 1)
        val k = on.value
        val real = if (k > 0f) glow?.bars() else null
        val t = glow?.time?.value ?: 0f
        for (i in 0 until BARS) {
            val level = if (real != null) (real[i] * 1.1f).coerceIn(0f, 1f) else 0.25f + 0.75f * (0.5f + 0.5f * sin(t * (2.6f - i * 0.45f) + i * 1.7f))
            val h = w + (size.height - w) * level * k // a dot in silence, the slot's height at most
            drawRoundRect(color, Offset(i * 2 * w, size.height - h), Size(w, h), CornerRadius(w / 2))
        }
    }
}
