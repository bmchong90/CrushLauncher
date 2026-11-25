package com.crushlauncher.ui.home

import coil.size.Scale
import coil.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushDims
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.LocalSizes
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** What sits under the focused card: a title, one dim meta line, a short description. Any part may be missing. */
data class Details(val title: String, val meta: String?, val body: String?)

private val BELOW = CrushSpace.L // air between the active row and the next one
private val SMALL = 11.sp // meta and description
private const val LINE = 1.25f // every details text uses this line height, so the block's height can be worked out
private fun TextUnit.line() = (value * LINE).sp

/**
 * The details block of a row. It opens while the row is [active] and has something to show, and closes otherwise; the height is
 * read in layout, so the animation never recomposes anything. The block is as tall as its three lines at the current
 * text sizes whatever is missing, so moving between cards never shifts the rows below. A new card's text cross-fades
 * after a short pause, so holding RIGHT does not flicker.
 */
@Composable
fun RowDetails(active: Boolean, details: () -> Details?) {
    val d = details()
    val open = animateFloatAsState(if (active && d != null) 1f else 0f, CrushMotion.snap(), label = "details")
    var shown by remember { mutableStateOf<Details?>(null) }
    LaunchedEffect(d) { // a row that closes keeps its last text while it collapses
        if (d != null) { if (shown != null) delay(80); shown = d }
    }
    val title = LocalSizes.current.title * 0.7f // quieter than a headline: the card itself is the subject
    val height = with(LocalDensity.current) { (title.value * LINE + SMALL.value * LINE * 3).sp.toDp() } + CrushSpace.Xs + CrushSpace.S + BELOW
    Column(
        Modifier.fillMaxWidth()
            .clipToBounds() // before the layout, so it clips to the animated size
            .layout { m, c ->
                val p = m.measure(c)
                val h = (p.height * open.value).roundToInt()
                layout(p.width, h) { p.place(0, 0) }
            }
            .graphicsLayer { alpha = open.value }
            .height(height).padding(start = CrushDims.ScreenPadding, top = CrushSpace.S),
    ) {
        Crossfade(shown, Modifier.fillMaxWidth(0.6f), animationSpec = tween(130, easing = CrushMotion.Ease), label = "details-text") { s ->
            if (s != null) Column(verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs / 2)) {
                Text(s.title, fontSize = title, lineHeight = title.line(), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                s.meta?.let { Text(it, fontSize = SMALL, lineHeight = SMALL.line(), color = CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                s.body?.let { Text(it, fontSize = SMALL, lineHeight = SMALL.line(), color = CrushColors.TextDim, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

/** The focused card of a row goes to the left keyline and the row scrolls under it. */
@OptIn(ExperimentalFoundationApi::class)
private class KeylineSpec(private val px: Float, private val card: Float) : BringIntoViewSpec {
    override val scrollAnimationSpec get() = CrushMotion.snap<Float>()
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = offset + (size - card) / 2 - px // by the centre: the bounds grow with the focus scale
}

/** A row of cards that keeps the focused one at the screen padding; the end padding lets even the last card get there. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun KeylineRow(cardWidth: Dp, modifier: Modifier = Modifier, active: Boolean = false, content: LazyListScope.() -> Unit) {
    val edge = with(LocalDensity.current) { CrushDims.ScreenPadding.toPx() }
    val card = with(LocalDensity.current) { cardWidth.toPx() }
    val spec = remember(edge, card) { KeylineSpec(edge, card) }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
        BoxWithConstraints(Modifier.activeRow(active)) {
            LazyRow(
                modifier = modifier,
                contentPadding = PaddingValues(start = CrushDims.ScreenPadding, end = (maxWidth - CrushDims.ScreenPadding - cardWidth).coerceAtLeast(CrushDims.ScreenPadding), top = CrushSpace.S, bottom = CrushSpace.S),
                horizontalArrangement = Arrangement.spacedBy(CrushSpace.M),
                content = content,
            )
        }
    }
}

const val ACTIVE_ROW = 1.14f

/**
 * The active row's cards are larger than the others': scaled as a layer (nothing inside is laid out per frame) around the
 * left keyline. It is measured narrower by the same factor, so its right end still meets the screen edge.
 */
@Composable
fun Modifier.activeRow(active: Boolean): Modifier {
    val s = animateFloatAsState(if (active) ACTIVE_ROW else 1f, CrushMotion.snap(), label = "active-row")
    return layout { m, c ->
        val left = CrushDims.ScreenPadding.roundToPx()
        val w = if (active) left + ((c.maxWidth - left) / ACTIVE_ROW).roundToInt() else c.maxWidth
        val p = m.measure(c.copy(minWidth = w, maxWidth = w))
        layout(c.maxWidth, (p.height * s.value).roundToInt()) {
            p.placeWithLayer(0, 0) { scaleX = s.value; scaleY = s.value; transformOrigin = TransformOrigin(left.toFloat() / w, 0f) }
        }
    }
}

/** Decoded larger than the card is laid out, so the active row's and the focused card's scale stay sharp. */
@Composable
fun rememberCardImage(url: String?): ImageRequest {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { (LocalSizes.current.card * 1.4f * ACTIVE_ROW).roundToPx() }
    return remember(url, px) { ImageRequest.Builder(context).data(url).size(px, px * 9 / 16).scale(Scale.FILL).build() }
}
