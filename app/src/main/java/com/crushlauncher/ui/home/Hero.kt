package com.crushlauncher.ui.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import com.crushlauncher.ui.theme.LocalSizes
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushDims
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.CrushType
import kotlinx.coroutines.delay

data class HeroState(
    val title: String,
    val subtitle: String? = null,
    val description: String? = null,
    val backdropUrl: String? = null,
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

/**
 * The preview banner: art on the right dissolving into the page, the text on the left. Previews are debounced so a
 * fast scroll never flickers or loads every image. [dots] is (position, count) of the rotating highlights, and
 * [overlay] sits above everything (the focus target of the highlights). A null state draws nothing.
 */
@Composable
fun Hero(stateProvider: () -> HeroState?, modifier: Modifier, dots: Pair<Int, Int>? = null, overlay: (@Composable BoxScope.() -> Unit)? = null) {
    val state = stateProvider()
    var shown by remember { mutableStateOf(state) }
    LaunchedEffect(state) {
        if (shown != null && state != shown) delay(120)
        shown = state
    }
    Box(modifier) {
        Crossfade(targetState = shown, animationSpec = CrushMotion.fade(260), label = "hero") { s ->
            if (s != null) Box(Modifier.fillMaxSize()) {
                if (s.backdropUrl != null) Box(Modifier.fillMaxSize().dissolve()) {
                    AsyncImage(
                        ImageRequest.Builder(LocalContext.current).data(s.backdropUrl).crossfade(false).build(),
                        null,
                        Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        alignment = BiasAlignment(1f, -0.5f), // keeps heads in frame
                    )
                    // Darkens inside the dissolving layer, so bright art and text baked into it never fight the title.
                    Box(Modifier.fillMaxSize().background(sideScrim))
                    Box(Modifier.fillMaxSize().background(baseScrim))
                }
                HeroText(s, Modifier.align(Alignment.BottomStart))
            }
        }
        if (dots != null && dots.second > 1) Dots(dots.first, dots.second, Modifier.align(Alignment.BottomEnd).padding(end = CrushDims.ScreenPadding, bottom = CrushSpace.M))
        overlay?.invoke(this)
    }
}

/** Quiet position marks: the current one is a short pill. */
@Composable
private fun Dots(at: Int, count: Int, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { i ->
            val w by animateDpAsState(if (i == at) 16.dp else 5.dp, CrushMotion.snap(), label = "dot")
            Box(Modifier.width(w).height(5.dp).background(Color.White.copy(alpha = if (i == at) 0.8f else 0.3f), CircleShape))
        }
    }
}

/** Eyebrow, a tight two-line title and a short description; a change fades in with an 8 dp rise. */
@Composable
private fun HeroText(s: HeroState, modifier: Modifier) {
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, CrushMotion.fade(260)) }
    Column(
        modifier.fillMaxWidth(0.6f).padding(start = CrushDims.ScreenPadding, bottom = CrushSpace.L)
            .graphicsLayer { alpha = enter.value; translationY = (1f - enter.value) * 8.dp.toPx() },
        verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs),
    ) {
        s.subtitle?.let { Text(it.uppercase(), style = CrushType.Eyebrow.copy(shadow = textShadow), color = CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        // The title has its own size setting, so the text scale is divided back out.
        val sizes = LocalSizes.current
        Text(s.title, style = CrushType.Hero.copy(fontSize = sizes.title / sizes.textScale, shadow = textShadow), maxLines = 2, overflow = TextOverflow.Ellipsis)
        s.description?.let {
            Text(it, style = LocalTextStyle.current.copy(fontSize = CrushType.Label, color = CrushColors.TextDim, shadow = textShadow), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
