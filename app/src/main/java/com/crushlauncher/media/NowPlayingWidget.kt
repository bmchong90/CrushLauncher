package com.crushlauncher.media

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushSurface
import com.crushlauncher.ui.theme.CrushType

/** Compact focusable pill for the live strip. Nothing is drawn until Spotify is linked. */
@Composable
fun NowPlayingWidget(onOpenPlayer: () -> Unit) {
    val context = LocalContext.current
    val show by remember { Prefs(context).string("music.showWidget", "true") }.collectAsState("true")
    if (show != "true") return
    MusicActive()
    val link by Spotify.link.collectAsState()
    val np by Spotify.nowPlaying.collectAsState()
    if (link == Link.NotLinked) return

    CrushSurface(
        onClick = onOpenPlayer,
        shape = RoundedCornerShape(50),
        modifier = Modifier.widthIn(max = 200.dp).onKeyEvent { e ->
            val k = e.key
            if (e.type == KeyEventType.KeyDown && (k == Key.MediaPlayPause || k == Key.MediaPlay || k == Key.MediaPause)) {
                Spotify.toggle(); true
            } else false
        },
    ) {
        Row(
            Modifier.padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
        ) {
            np?.artUrl?.let {
                AsyncImage(it, null, Modifier.size(28.dp).clip(RoundedCornerShape(50)), contentScale = ContentScale.Crop)
            }
            Text(
                np?.let { "${it.title} · ${it.artists}" } ?: "Spotify · nothing playing",
                fontSize = CrushType.Label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Bars(np?.isPlaying == true)
        }
    }
}

private const val BARS = 4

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
