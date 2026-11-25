package com.crushlauncher.media

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.Surface
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushDims

@Composable
fun PlayerScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val levels = rememberAudioLevels()
    val link by Spotify.link.collectAsState()
    val np by Spotify.nowPlaying.collectAsState()
    val picker by Spotify.picker.collectAsState()
    val notice by Spotify.notice.collectAsState()
    val colors by Spotify.palette.collectAsState()
    val playFocus = remember { FocusRequester() }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (link != Link.NotLinked) {
            Visualizer(Modifier.fillMaxSize().alpha(0.85f), levels, colors)
        }
        if (link == Link.NotLinked) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Spotify is not linked", fontSize = 28.sp)
                Text("On your PC, run scripts\\spotify-login.ps1 with your Spotify client id.", fontSize = 18.sp)
                Text("The steps are in the Spotify section of the setup guide. Press Back to return.", fontSize = 18.sp)
            }
            return@Box
        }
        Column(Modifier.fillMaxSize().padding(CrushDims.ScreenPadding), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(40.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(280.dp).clip(RoundedCornerShape(12.dp)).background(CrushColors.Surface)) {
                    np?.artUrl?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(np?.title ?: "Nothing playing", fontSize = 36.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    np?.let {
                        Text(it.artists, fontSize = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (it.album.isNotEmpty()) Text(it.album, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Progress(np)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = { Spotify.previous() }) { Text("Previous", fontSize = 16.sp) }
                        Button(onClick = { Spotify.toggle() }, modifier = Modifier.focusRequester(playFocus)) {
                            Text(if (np?.isPlaying == true) "Pause" else "Play", fontSize = 16.sp)
                        }
                        Button(onClick = { Spotify.next() }) { Text("Next", fontSize = 16.sp) }
                    }
                    val status = notice ?: (link as? Link.Error)?.message ?: np?.deviceName?.let { "Playing on $it" }
                    if (status != null) Text(status, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (picker.isNotEmpty()) {
                LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(picker, key = { it.uri }) { item ->
                        Surface(
                            onClick = { Spotify.playContext(item.uri) },
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                            colors = ClickableSurfaceDefaults.colors(containerColor = Color(0x66000000), focusedContainerColor = Color(0xFF2C2C36)),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
                        ) {
                            Column(Modifier.width(132.dp).padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(Modifier.size(120.dp).clip(RoundedCornerShape(6.dp)).background(CrushColors.Surface)) {
                                    item.imageUrl?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                                }
                                Text(item.name, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(link == Link.NotLinked) { runCatching { playFocus.requestFocus() } } // the button only exists once linked
}

@Composable
private fun Progress(np: NowPlayingState?) {
    val pos by rememberPositionMs(np)
    val dur = np?.durationMs ?: 0L
    val fraction = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x33FFFFFF))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(Color.White))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(pos), fontSize = 14.sp)
            Text(formatTime(dur), fontSize = 14.sp)
        }
    }
}
