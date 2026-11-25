package com.crushlauncher.ui.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.tv.material3.LocalTextStyle
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.crushlauncher.apps.AppArt
import com.crushlauncher.apps.loadAppArt
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.lerp
import com.crushlauncher.ui.theme.Bezel
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.grain
import com.crushlauncher.ui.theme.CrushDims
import com.crushlauncher.ui.theme.CrushType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

data class HeroState(
    val title: String,
    val subtitle: String? = null,
    val description: String? = null,
    val backdropUrl: String? = null,
    val appPackage: String? = null,
)

private val sideScrim = Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.8f), 0.65f to Color.Black.copy(alpha = 0.4f), 1f to Color.Black.copy(alpha = 0.15f))
private val baseScrim = Brush.verticalGradient(0.3f to Color.Transparent, 0.9f to Color.Black.copy(alpha = 0.6f))
private val textShadow = Shadow(Color.Black.copy(alpha = 0.7f), blurRadius = 8f)
private val bottomMask = Brush.verticalGradient(0f to Color.Transparent, 0.1f to Color.Black, 0.4f to Color.Black, 1f to Color.Transparent)
private val leftMask = Brush.horizontalGradient(0f to Color.Transparent, 0.55f to Color.Black, 1f to Color.Black)

/** Fades whatever is drawn inside to nothing at the top, bottom and left edges, so it dissolves into the page behind. */
private fun Modifier.dissolve() = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(bottomMask, blendMode = BlendMode.DstIn)
        drawRect(leftMask, blendMode = BlendMode.DstIn)
    }

/** The focused item's banner. Previews are debounced so a fast scroll never flickers or loads every image. */
@Composable
fun Hero(stateProvider: () -> HeroState?, modifier: Modifier) {
    val state = stateProvider()
    var shown by remember { mutableStateOf(state) }
    LaunchedEffect(state) {
        if (shown != null && state != shown) delay(120)
        shown = state
    }
    Box(modifier) {
        Crossfade(targetState = shown, animationSpec = CrushMotion.fade(260), label = "hero") { s ->
            if (s != null) Box(Modifier.fillMaxSize()) {
                when {
                    s.backdropUrl != null -> Box(Modifier.fillMaxSize().dissolve()) {
                        AsyncImage(
                            ImageRequest.Builder(LocalContext.current).data(s.backdropUrl).crossfade(false).build(),
                            null,
                            Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                            alignment = Alignment.CenterEnd,
                        )
                        // Darkens inside the dissolving layer, so bright art and text baked into it never fight the title.
                        Box(Modifier.fillMaxSize().background(sideScrim))
                        Box(Modifier.fillMaxSize().background(baseScrim))
                    }
                    s.appPackage != null -> AppArtHero(s.appPackage)
                }
                HeroText(s, Modifier.align(Alignment.BottomStart))
            }
        }
    }
}

/** Eyebrow, a tight two-line title and a short description; a change fades in with an 8 dp rise. */
@Composable
private fun HeroText(s: HeroState, modifier: Modifier) {
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, CrushMotion.fade(260)) }
    Column(
        modifier.fillMaxWidth(0.52f).padding(start = CrushDims.ScreenPadding, bottom = CrushSpace.S)
            .graphicsLayer { alpha = enter.value; translationY = (1f - enter.value) * 8.dp.toPx() },
        verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs),
    ) {
        s.subtitle?.let { Text(it.uppercase(), style = CrushType.Eyebrow.copy(shadow = textShadow), color = CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        Text(s.title, style = CrushType.Hero.copy(shadow = textShadow), maxLines = 2, overflow = TextOverflow.Ellipsis)
        s.description?.let {
            Text(it, style = LocalTextStyle.current.copy(fontSize = CrushType.Label, color = CrushColors.TextDim, shadow = textShadow), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A soft radial wash in the app's own colour behind a double-bezel with its banner or icon on the right. */
@Composable
private fun AppArtHero(pkg: String) {
    val context = LocalContext.current
    val art by produceState<AppArt?>(null, pkg) {
        value = withContext(Dispatchers.IO) { loadAppArt(context, pkg, width = 480) }
    }
    val a = art
    val color = a?.color ?: CrushColors.SurfaceHigh
    Box(Modifier.fillMaxSize()) {
        // Radial falloff plus a static noise tile: no visible bands.
        Box(
            Modifier.fillMaxSize().dissolve()
                .drawBehind {
                    drawRect(Brush.radialGradient(listOf(color.copy(alpha = 0.5f), color.copy(alpha = 0.16f), Color.Transparent), Offset(size.width * 0.8f, size.height * 0.55f), size.width * 0.7f))
                }
                .grain(0.06f),
        )
        if (a != null) {
            Bezel(Modifier.align(Alignment.CenterEnd).padding(end = CrushDims.ScreenPadding).size(width = 252.dp, height = 147.dp), radius = 22.dp, core = lerp(CrushColors.Surface, color, 0.5f)) {
                if (a.isBanner) Image(a.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Image(a.image, null, Modifier.align(Alignment.Center).size(72.dp))
            }
        }
    }
}
