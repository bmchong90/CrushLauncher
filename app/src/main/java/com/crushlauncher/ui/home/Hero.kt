package com.crushlauncher.ui.home

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.crushlauncher.apps.AppArt
import com.crushlauncher.apps.loadAppArt
import com.crushlauncher.media.MusicBackdrop
import com.crushlauncher.ui.settings.WallpaperBackground
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushDims
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class HeroState(
    val title: String,
    val subtitle: String? = null,
    val description: String? = null,
    val backdropUrl: String? = null,
    val appPackage: String? = null,
)

@Composable
fun Hero(state: HeroState?, wallpaper: String, modifier: Modifier) {
    Box(modifier) {
        // Base layer: shows through when there is no art or the art fails to load.
        WallpaperBackground(wallpaper, Modifier.fillMaxSize())
        MusicBackdrop() // over the wallpaper, under artwork: it must not tint posters or the text scrim
        Crossfade(targetState = state, label = "hero") { s ->
            Box(Modifier.fillMaxSize()) {
                if (s?.backdropUrl != null) {
                    AsyncImage(s.backdropUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else if (s?.appPackage != null) {
                    val context = LocalContext.current
                    val art by produceState<AppArt?>(null, s.appPackage) {
                        value = withContext(Dispatchers.IO) { loadAppArt(context, s.appPackage) }
                    }
                    art?.takeIf { it.isBanner }?.let {
                        Image(it.image, null, Modifier.fillMaxSize().alpha(0.5f), contentScale = ContentScale.Crop)
                    }
                }
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(Color.Transparent, CrushColors.Scrim)),
                    ),
                )
                if (s != null) {
                    Column(
                        Modifier.align(Alignment.BottomStart).fillMaxWidth(0.6f)
                            .padding(start = CrushDims.ScreenPadding, bottom = 12.dp),
                    ) {
                        Text(s.title, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        s.subtitle?.let { Text(it, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        s.description?.let {
                            Text(it, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
