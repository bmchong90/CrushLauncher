package com.crushlauncher.dream.savers

import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.CrushType

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.crushlauncher.media.Link
import com.crushlauncher.media.Spotify
import com.crushlauncher.media.Visualizer
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.Bezel
import com.crushlauncher.media.rememberAudioLevels
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.minutes

private val SpotEvery = 4.minutes
private const val FadeMs = 1200
private const val Margin = 0.05f // of the screen per side, for overscan

/** Where the art block rests, as fractions of the free space; consecutive spots are far apart, and they cycle. */
fun saverSpot(index: Int): Pair<Float, Float> = Spots[Math.floorMod(index, Spots.size)]

private val Spots = listOf(
    0.05f to 0.10f, 0.90f to 0.85f, 0.10f to 0.80f, 0.85f to 0.15f,
    0.40f to 0.05f, 0.45f to 0.95f, 0.95f to 0.50f, 0.10f to 0.55f,
)

/**
 * Album art and title that stay still (burn-in safe: every few minutes they fade out, change place unseen and
 * fade back in) over the visualizer; the drifting clock when nothing plays.
 */
@Composable
fun NowPlayingSaver() {
    val levels = rememberAudioLevels() // also keeps Spotify polling while the saver runs
    val link by Spotify.link.collectAsState()
    val np by Spotify.nowPlaying.collectAsState()
    val colors by Spotify.palette.collectAsState()
    val s = np
    if (link != Link.Linked || s == null || !s.isPlaying) {
        DriftingClock()
        return
    }

    // One timer for the whole saver: a track change must neither restart it nor move the block.
    val visible = remember { Animatable(0f) }
    var spot by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        visible.animateTo(1f, CrushMotion.fade(FadeMs))
        while (true) {
            delay(SpotEvery)
            visible.animateTo(0f, CrushMotion.fade(FadeMs))
            spot++
            visible.animateTo(1f, CrushMotion.fade(FadeMs))
        }
    }
    val track = remember(s.trackId) { s } // keyed on the id so position polls do not cross-fade

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Visualizer(Modifier.fillMaxSize().alpha(0.8f), levels, colors)
        Layout(
            content = {
                Crossfade(track, animationSpec = CrushMotion.fade(600), label = "track") { t ->
                    Row(horizontalArrangement = Arrangement.spacedBy(CrushSpace.L), verticalAlignment = Alignment.CenterVertically) {
                        Bezel(Modifier.size(224.dp), radius = 22.dp, core = Color.Black) {
                            AsyncImage(t.artUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                        Column(Modifier.widthIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs)) {
                            Text("NOW PLAYING", style = CrushType.Eyebrow, color = CrushColors.TextDim)
                            Text(t.title, style = CrushType.Hero.copy(fontSize = 28.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(t.artists, fontSize = CrushType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = visible.value },
        ) { measurables, constraints ->
            val p = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
            val (fx, fy) = saverSpot(spot)
            val mx = (constraints.maxWidth * Margin).toInt()
            val my = (constraints.maxHeight * Margin).toInt()
            layout(constraints.maxWidth, constraints.maxHeight) {
                p.place(
                    mx + ((constraints.maxWidth - p.width - 2 * mx).coerceAtLeast(0) * fx).toInt(),
                    my + ((constraints.maxHeight - p.height - 2 * my).coerceAtLeast(0) * fy).toInt(),
                )
            }
        }
    }
}
