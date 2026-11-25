package com.crushlauncher.media

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import com.crushlauncher.ui.theme.CrushFocus
import com.crushlauncher.ui.widgets.StripGrid
import com.crushlauncher.ui.widgets.onLine
import com.crushlauncher.ui.widgets.onLineCentered
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushIcons
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.widgets.LocalStrip
import com.crushlauncher.ui.widgets.StripIcon
import com.crushlauncher.ui.widgets.StripStop
import com.crushlauncher.ui.widgets.stripExtra

/**
 * The music stop of the live strip. No source or not ready: a placeholder that opens the Music settings. Ready with
 * nothing playing: a quiet line. Playing: cover, title and wave; expanded, also artist, progress and the player buttons.
 */
@Composable
fun NowPlayingWidget(onOpenPlayer: () -> Unit) {
    val context = LocalContext.current
    val show by remember { Prefs(context).string("music.showWidget", "true") }.collectAsState("true")
    if (show != "true") return
    MusicActive()
    val strip = LocalStrip.current
    val source by Music.source.collectAsState()
    val ready by Music.ready.collectAsState()
    val s = Music.nowPlaying.collectAsState().value
    val setup = source == MusicSource.Off || !ready
    val expanded = strip.expanded
    val keys = Modifier.onKeyEvent { e ->
        val k = e.key
        if (e.type == KeyEventType.KeyDown && (k == Key.MediaPlayPause || k == Key.MediaPlay || k == Key.MediaPause)) { Music.toggle(); true } else false
    }
    val position by rememberPositionMs(s)
    var groupFocused by remember { mutableStateOf(false) }
    val hint by animateFloatAsState(if (groupFocused) 1f else 0f, CrushMotion.fade(), label = "setup-hint")
    // One stop in one place for every state, so expanding it while it has focus does not lose that focus.
    Column(
        Modifier.widthIn(max = if (expanded) 250.dp else 180.dp).onFocusChanged { strip.inMusic = it.hasFocus; groupFocused = it.hasFocus }.focusGroup(),
    ) {
        StripStop("music", if (setup) ({ strip.openSection("spotify") }) else onOpenPlayer, keys) {
            when {
                setup -> if (expanded) Column {
                    Spacer(Modifier.height(StripGrid.Top.height)) // the top line stays empty so the icon sits on the main line
                    Box(Modifier.onLineCentered(StripGrid.Main)) { SetupIcon() }
                    // Always laid out and only faded in on focus, so nothing moves; the group is as wide as this caption.
                    Text("Set up music", Modifier.onLine(StripGrid.Bottom).graphicsLayer { alpha = hint }, fontSize = CrushType.Label, color = CrushColors.TextDim, maxLines = 1)
                } else Row(verticalAlignment = Alignment.CenterVertically) { SetupIcon() }
                s == null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(CrushIcons.Note, null, Modifier.size(20.dp), tint = CrushColors.TextDim)
                    Text("Nothing playing", fontSize = CrushType.Label, color = CrushColors.TextDim, maxLines = 1)
                }
                !expanded -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    s.artUrl?.let { AsyncImage(it, null, Modifier.size(28.dp).clip(RoundedCornerShape(50)), contentScale = ContentScale.Crop) }
                    Text(
                        "${s.title} · ${s.artists}",
                        fontSize = CrushType.Label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Bars(s.isPlaying)
                }
                else -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(52.dp).clip(CrushFocus.TileShape)) {
                        s.artUrl?.let { AsyncImage(it, null, Modifier.size(52.dp), contentScale = ContentScale.Crop) }
                            ?: Icon(CrushIcons.Note, null, Modifier.align(Alignment.Center).size(22.dp), tint = CrushColors.TextDim)
                    }
                    Column(Modifier.weight(1f, fill = false)) {
                        Text(s.artists, Modifier.onLine(StripGrid.Top), fontSize = CrushType.Caption, color = CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(s.title, Modifier.weight(1f, fill = false).onLine(StripGrid.Main), fontSize = CrushType.Body, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Box(Modifier.onLineCentered(StripGrid.Main)) { Bars(s.isPlaying) }
                        }
                    }
                }
            }
        }
        // The stop above pads 6 dp below its two lines; pulling the buttons up by that puts them on the grid's bottom line.
        if (!setup && s != null && expanded) Row(Modifier.stripExtra(strip).offset(y = (-6).dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            val b = StripGrid.Bottom.height
            StripIcon("music.prev", CrushIcons.Previous, "Previous", Music::previous, track = false, size = b)
            StripIcon("music.play", if (s.isPlaying) CrushIcons.Pause else CrushIcons.Play, if (s.isPlaying) "Pause" else "Play", Music::toggle, track = false, size = b)
            StripIcon("music.next", CrushIcons.Next, "Next", Music::next, track = false, size = b)
            if (s.durationMs > 0) {
                Row(Modifier.weight(1f).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(formatTime(position), style = CrushType.Tabular, fontSize = CrushType.Caption, color = CrushColors.TextDim, maxLines = 1)
                    Box(Modifier.weight(1f).height(2.dp).background(Color.White.copy(alpha = 0.18f), RoundedCornerShape(1.dp))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth((position.toFloat() / s.durationMs).coerceIn(0f, 1f)).background(CrushColors.Accent, RoundedCornerShape(1.dp)))
                    }
                    Text(formatTime(s.durationMs), style = CrushType.Tabular, fontSize = CrushType.Caption, color = CrushColors.TextDim, maxLines = 1)
                }
            }
        }
    }
}

private const val BARS = 4

/** The placeholder's note icon with its accent dot. */
@Composable
private fun SetupIcon() {
    Box(Modifier.size(20.dp)) {
        Icon(CrushIcons.Note, null, Modifier.fillMaxSize(), tint = CrushColors.TextDim)
        Box(Modifier.size(6.dp).align(Alignment.TopEnd).offset(x = 1.dp, y = (-1).dp).background(CrushColors.Accent, CircleShape))
    }
}

/** Small wave motif; only moves while [playing]. */
@Composable
private fun Bars(playing: Boolean) {
    val heights = if (playing) {
        val t = rememberInfiniteTransition(label = "bars")
        List(BARS) { i ->
            t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(380 + i * 140, easing = LinearEasing), RepeatMode.Reverse), label = "bar$i")
        }
    } else null
    Canvas(Modifier.size(width = 20.dp, height = 16.dp)) {
        val w = size.width / (BARS * 2 - 1)
        for (i in 0 until BARS) {
            val h = size.height * (heights?.get(i)?.value ?: 0.3f)
            drawRoundRect(CrushColors.TextDim, Offset(i * 2 * w, size.height - h), Size(w, h), CornerRadius(w / 2))
        }
    }
}
