package com.crushlauncher.ui.home

import android.content.Context
import androidx.compose.runtime.Immutable
import coil.size.Scale
import coil.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.lazy.LazyListPrefetchStrategy
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.DisposableEffect
import kotlin.math.abs
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import com.crushlauncher.apps.rememberAppIcon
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
data class Details(val title: String, val meta: String?, val body: String?, val appPackage: String? = null)

/** The lines a row's details can need beyond the title: one meta line, up to [body] description lines (one at most: the block stays short). */
data class DetailShape(val meta: Boolean, val body: Int)

fun detailLines(items: List<Details>) = DetailShape(items.any { !it.meta.isNullOrEmpty() }, if (items.any { !it.body.isNullOrEmpty() }) 1 else 0)

private val BELOW = 20.dp // air under the details text, before the next row
private val ABOVE = CrushSpace.Xs // default gap above the text, for rows whose cards do not scale much (the feed)
private val ICON = 34.dp
const val ROW_BOTTOM_PAD = 14 // dp of the KeylineRow under its cards
private val SMALL = 12.sp // meta and description
private const val LINE = 1.25f // every details text uses this line height, so the block's height can be worked out
private fun TextUnit.line() = (value * LINE).sp

/**
 * The details block of a row. It opens while the row is [active] and has something to show, and closes otherwise; the height is
 * read in layout, so the animation never recomposes anything. The block is as tall as the lines the row's [shape] needs at the
 * current text sizes whatever a card is missing, so moving between cards never shifts the rows below. A new card's text cross-fades
 * after a short pause, so holding RIGHT does not flicker.
 */
@Composable
fun RowDetails(active: Boolean, shape: DetailShape, top: Dp = ABOVE, details: () -> Details?) {
    // Only the active row has the block composed (a closing one a moment longer, to collapse): the others reserve nothing and cost nothing.
    var present by remember { mutableStateOf(active) }
    if (active) present = true
    LaunchedEffect(active) { if (!active) { delay(400); present = false } }
    if (present) DetailsBlock(active, shape, top, details)
}

@Composable
private fun DetailsBlock(active: Boolean, shape: DetailShape, top: Dp, details: () -> Details?) {
    val d = details()
    val target = if (active && d != null) 1f else 0f
    val open = remember { Animatable(0f) }
    LaunchedEffect(target) { open.animateTo(target, CrushMotion.snap()) }
    var shown by remember { mutableStateOf<Details?>(null) }
    LaunchedEffect(d) { // a row that closes keeps its last text while it collapses
        if (d != null) { if (shown != null) delay(80); shown = d }
    }
    val title = LocalSizes.current.title * 0.72f // quieter than a headline: the card itself is the subject
    val lines = (if (shape.meta) 1 else 0) + shape.body
    val text = with(LocalDensity.current) { (title.value * LINE + SMALL.value * LINE * lines).sp.toDp() } + CrushSpace.Xs / 2 * lines // the Column's gaps
    val height = top + maxOf(text, ICON) + BELOW // fixed whatever the focused card has, so focus moving never shifts the rows below
    Column(
        Modifier.fillMaxWidth()
            .clipToBounds() // before the layout, so it clips to the animated size
            .layout { m, c ->
                val p = m.measure(c)
                val h = (p.height * open.value).roundToInt()
                layout(p.width, h) { p.place(0, 0) }
            }
            .graphicsLayer { alpha = open.value; compositingStrategy = CompositingStrategy.ModulateAlpha } // no offscreen pass while it opens
            .height(height).padding(start = CrushDims.ScreenPadding, top = top),
    ) {
        Row(Modifier.fillMaxWidth(0.6f), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(CrushSpace.S + 2.dp)) {
            // Outside the text's cross-fade: cards of one app keep the same icon, so it holds still while the text changes.
            val icon = rememberAppIcon(shown?.appPackage)
            Crossfade(icon, animationSpec = tween(130, easing = CrushMotion.Ease), label = "details-icon") { i ->
                if (i != null) Image(i, null, Modifier.size(ICON).clip(RoundedCornerShape(8.dp)))
            }
            Crossfade(shown, Modifier.weight(1f), animationSpec = tween(130, easing = CrushMotion.Ease), label = "details-text") { s ->
                if (s != null) Column(verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs / 2)) {
                    Text(s.title, fontSize = title, lineHeight = title.line(), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    s.meta?.let { Text(it, fontSize = SMALL, lineHeight = SMALL.line(), color = CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    s.body?.let { Text(it, fontSize = SMALL, lineHeight = SMALL.line(), color = CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
    }
}

/** How many of a row's first cards are composed along with the row when it is prefetched: about what fits on screen. */
const val NestedCards = 7

/** The focused card of a row goes to the left keyline and the row scrolls under it. */
@OptIn(ExperimentalFoundationApi::class)
private class KeylineSpec(private val px: Float) : BringIntoViewSpec {
    override val scrollAnimationSpec get() = CrushMotion.snap<Float>()
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = offset - px
}

/** A row of cards that keeps the focused one at the screen padding; the end padding lets even the last card get there. */
@OptIn(ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun KeylineRow(cardWidth: Dp, modifier: Modifier = Modifier, active: Boolean = false, focus: KeylineFocus? = null, content: LazyListScope.() -> Unit) {
    val edge = with(LocalDensity.current) { CrushDims.ScreenPadding.toPx() }
    val spec = remember(edge) { KeylineSpec(edge) }
    val state = rememberLazyListState(prefetchStrategy = remember { LazyListPrefetchStrategy(NestedCards) })
    focus?.state = state
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
        BoxWithConstraints(Modifier.activeRow(active)) {
            LazyRow(
                state = state,
                modifier = if (focus != null) modifier.focusProperties { enter = { focus.entry() } } else modifier,
                contentPadding = PaddingValues(start = CrushDims.ScreenPadding, end = (maxWidth - CrushDims.ScreenPadding - cardWidth).coerceAtLeast(CrushDims.ScreenPadding), top = 22.dp, bottom = ROW_BOTTOM_PAD.dp), // room for the taller focused card, and 10 dp of air under the row title
                horizontalArrangement = Arrangement.spacedBy(CrushSpace.M),
                content = content,
            )
        }
    }
}

const val ACTIVE_ROW = 1.14f

/**
 * Entering a keyline row from above or below lands on the card at the keyline: the one focused last (the row stays where it
 * was left), or the first. A geometric pick would take whichever card sits under the previous focus (a tile further right,
 * or a wider card's centre) and scroll the row sideways on a plain DOWN. Mark each card with [item].
 */
class KeylineFocus {
    internal var state: LazyListState? = null
    private val cards = HashMap<Int, FocusRequester>()
    @Composable
    fun item(index: Int): Modifier {
        val r = remember { FocusRequester() }
        DisposableEffect(index) { cards[index] = r; onDispose { if (cards[index] === r) cards.remove(index) } }
        return Modifier.focusRequester(r)
    }
    // Item offsets start at the keyline (the start padding is the keyline): the card nearest offset 0 is the one there.
    fun entry(): FocusRequester = state?.layoutInfo?.visibleItemsInfo?.minByOrNull { abs(it.offset) }?.let { cards[it.index] } ?: FocusRequester.Default
}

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
@Immutable
class CardImages(private val context: Context, private val px: Int) {
    fun request(url: String?): ImageRequest = ImageRequest.Builder(context).data(url).size(px, px * 9 / 16).scale(Scale.FILL).build()
}

/** Read once per row (three CompositionLocals), not once per card; a card remembers its own [CardImages.request]. */
@Composable
fun rememberCardImages(): CardImages {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { (LocalSizes.current.card * 1.4f * ACTIVE_ROW).roundToPx() }
    return remember(px) { CardImages(context, px) }
}
