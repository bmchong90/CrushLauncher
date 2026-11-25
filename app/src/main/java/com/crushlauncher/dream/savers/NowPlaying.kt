package com.crushlauncher.dream.savers

import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.CrushType

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.crushlauncher.ui.theme.Bezel
import com.crushlauncher.media.rememberAudioLevels
import kotlinx.coroutines.delay

/** Album art and title drifting slowly (burn-in safe) over the visualizer; the drifting clock when nothing plays. */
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

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) { now = System.currentTimeMillis(); delay(1000) }
    }
    val spec = tween<Float>(1000, easing = LinearEasing)
    val drift = driftAt(now)
    val x by animateFloatAsState(drift.x, spec, label = "x")
    val y by animateFloatAsState(drift.y, spec, label = "y")

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Visualizer(Modifier.fillMaxSize().alpha(0.8f), levels, colors)
        Layout(
            content = {
                Row(horizontalArrangement = Arrangement.spacedBy(CrushSpace.L), verticalAlignment = Alignment.CenterVertically) {
                    Bezel(Modifier.size(224.dp), radius = 22.dp, core = Color.Black) {
                        AsyncImage(s.artUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                    Column(Modifier.widthIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs)) {
                        Text("NOW PLAYING", style = CrushType.Eyebrow, color = CrushColors.TextDim)
                        Text(s.title, style = CrushType.Hero.copy(fontSize = 28.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(s.artists, fontSize = CrushType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) { measurables, constraints ->
            val p = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
            layout(constraints.maxWidth, constraints.maxHeight) {
                p.place(((constraints.maxWidth - p.width) * x).toInt(), ((constraints.maxHeight - p.height) * y).toInt())
            }
        }
    }
}
