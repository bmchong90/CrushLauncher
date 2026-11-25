package com.crushlauncher.content.feed

import com.crushlauncher.ui.home.CardImages
import com.crushlauncher.ui.home.rememberCardImages
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.crushlauncher.ui.home.rememberGlow
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.crushlauncher.ui.theme.Bezel
import com.crushlauncher.ui.theme.LocalSizes
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Brush
import com.crushlauncher.ui.theme.ScaledDialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.home.Details
import com.crushlauncher.ui.home.KeylineRow
import com.crushlauncher.ui.home.RowDetails
import com.crushlauncher.ui.home.detailLines
import com.crushlauncher.ui.theme.CrushButton
import com.crushlauncher.ui.theme.CrushCard
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushDims
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.CrushSurface
import com.crushlauncher.ui.theme.CrushType
import com.crushlauncher.ui.widgets.refreshWhileStarted
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun detailsOf(i: FeedItem) = Details(i.title, age(i), i.summary.ifEmpty { null })

internal fun age(i: FeedItem) = listOf(i.sourceName, relativeAge(i.publishedAt, System.currentTimeMillis()))
    .filter { it.isNotEmpty() }.joinToString(" · ")

/**
 * The "Feed" section of Home: source chips (focusing one selects it) over one row of headline cards.
 * While the row is [active] the focused headline's source, age and summary show under the cards.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun FeedSection(active: Boolean, details: Boolean = true, firstChip: Modifier = Modifier, firstCard: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    // null until the stored list is read: starting with the defaults would contact sources the user removed.
    val raw by remember { prefs.string("feed.sources", DEFAULT_SOURCES_JSON) }.collectAsState(null)
    val sources = remember(raw) { raw?.let(::parseSources).orEmpty() }
    val all by FeedData.items.collectAsState()
    val picked by FeedData.selected.collectAsState()
    val selected = if (sources.any { it.id == picked }) picked else FEED_ALL
    val items = if (raw == null) null else FeedData.itemsFor(selected, sources, all)
    var open by remember { mutableStateOf<FeedItem?>(null) }
    val back = remember { FocusRequester() }
    var lastClicked by remember { mutableStateOf<String?>(null) }
    var focused by remember { mutableStateOf<Details?>(null) } // read only inside RowDetails

    // Fetches only the sources whose 15 minutes are up; restarts when the source list changes.
    refreshWhileStarted(sources, 60_000L) { FeedData.refresh(sources) }

    Column {
        // The chips double as the section header; focusing one selects it.
        LazyRow(
            modifier = Modifier.focusRestorer(),
            contentPadding = PaddingValues(horizontal = CrushDims.ScreenPadding, vertical = CrushSpace.S),
            horizontalArrangement = Arrangement.spacedBy(CrushSpace.S),
        ) {
            items(listOf(FeedSource(FEED_ALL, "All", "", "")) + sources, key = { it.id }) { s ->
                val on = s.id == selected
                CrushSurface(
                    onClick = { FeedData.selected.value = s.id },
                    shape = RoundedCornerShape(50),
                    container = if (on) CrushColors.Accent.copy(alpha = 0.22f) else Color.Transparent,
                    modifier = (if (s.id == FEED_ALL) firstChip else Modifier).onFocusChanged { if (it.hasFocus) { FeedData.selected.value = s.id; focused = null } }, // the cards under a chip change
                ) {
                    Text(
                        s.name, fontSize = CrushType.Label, maxLines = 1, color = if (on) CrushColors.Text else CrushColors.TextDim,
                        modifier = Modifier.padding(horizontal = CrushSpace.M - 2.dp, vertical = CrushSpace.Xs + 1.dp),
                    )
                }
            }
        }
        when {
            items == null -> Quiet("Loading headlines…")
            items.isEmpty() -> Quiet(
                if (sources.isEmpty()) "No sources yet. Add one in Settings > Feed."
                else "No headlines right now. Check the network connection.",
            )
            // No focusRestorer here: the items change with the chip, and its pinned item then crashes Compose on re-entry.
            else -> {
                val images = rememberCardImages()
                KeylineRow(cardWidth = feedCardWidth(LocalSizes.current.card), active = active) {
                    itemsIndexed(items, key = { _, it -> it.id }, contentType = { _, _ -> "headline" }) { i, item ->
                        HeadlineCard(
                            item,
                            images,
                            (if (i == 0) firstCard else Modifier).let { if (item.id == lastClicked) it.focusRequester(back) else it },
                            onClick = { lastClicked = item.id; open = item },
                        ) {
                            focused = detailsOf(item)
                        }
                    }
                }
                RowDetails(active && details, remember(items) { detailLines(items.map(::detailsOf)) }) { focused ?: items.firstOrNull()?.let(::detailsOf) } // on a chip: the first headline, so the rows below stay put
            }
        }
    }

    open?.let { item ->
        Reader(item) {
            open = null
            // The window regains focus after the dialog closes and Compose then picks its own fallback.
            scope.launch { delay(300); runCatching { back.requestFocus() } }
        }
    }
}

@Composable
private fun Quiet(text: String) =
    Text(text, fontSize = CrushType.Label, color = CrushColors.TextDim, modifier = Modifier.padding(horizontal = CrushDims.ScreenPadding, vertical = CrushSpace.L))

private val tileFill = Brush.linearGradient(listOf(CrushColors.SurfaceHigh, CrushColors.Surface))

private fun feedCardWidth(card: Dp) = 240.dp * (card.value / 176f) // 240 x 120 at the largest card size

/** An image is shown clean (its headline is in the details under the row). Without one it is a typographic tile with an accent rule. */
@Composable
private fun HeadlineCard(item: FeedItem, images: CardImages, modifier: Modifier, onClick: () -> Unit, onFocused: () -> Unit) {
    val card = LocalSizes.current.card
    var focused by remember { mutableStateOf(false) }
    val glow = if (focused) rememberGlow(item.imageUrl) else CrushColors.Accent // the colour is only looked up for the focused card
    CrushCard(
        glow = glow,
        onClick = onClick,
        modifier = modifier.width(feedCardWidth(card)).height(feedCardWidth(card) / 2).semantics { contentDescription = item.title }.onFocusChanged { focused = it.hasFocus; if (it.hasFocus) onFocused() },
    ) {
        if (item.imageUrl != null) {
            AsyncImage(remember(item.imageUrl, images) { images.request(item.imageUrl) }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Box(Modifier.fillMaxSize().background(tileFill))
            if (card >= 160.dp) Box(Modifier.padding(start = CrushSpace.M, top = CrushSpace.M).width(20.dp).height(2.dp).background(CrushColors.Accent)) // no room for it on smaller cards
            Column(
                Modifier.align(Alignment.BottomStart).padding(CrushSpace.M - 4.dp).clearAndSetSemantics { }, // the card's description is the title
                verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs),
            ) {
                // The title takes what the source line leaves: two lines on small cards, three otherwise, never overlapping.
                Text(
                    item.title, fontSize = if (card < 130.dp) CrushType.Caption else CrushType.Label, fontWeight = FontWeight.Medium,
                    maxLines = if (card < 130.dp) 2 else 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                )
                Text(age(item), fontSize = CrushType.Caption, color = CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun Reader(item: FeedItem, onDismiss: () -> Unit) {
    val close = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { close.requestFocus() } }
    ScaledDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Bezel(Modifier.width(860.dp), radius = 28.dp) {
            Row(Modifier.padding(CrushSpace.L), horizontalArrangement = Arrangement.spacedBy(CrushSpace.L)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(CrushSpace.S + 2.dp)) {
                    item.imageUrl?.let {
                        AsyncImage(it, null, Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                    }
                    Text(age(item).uppercase(), style = CrushType.Eyebrow, color = CrushColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(item.title, style = CrushType.Hero.copy(fontSize = CrushType.Title, letterSpacing = (-0.4).sp), maxLines = 4, overflow = TextOverflow.Ellipsis)
                    if (item.summary.isNotEmpty()) Text(item.summary, fontSize = CrushType.Body, color = CrushColors.TextDim, maxLines = 8, overflow = TextOverflow.Ellipsis)
                    CrushButton(onClick = onDismiss, primary = true, modifier = Modifier.focusRequester(close)) { Text("Close", fontSize = CrushType.Label, fontWeight = FontWeight.Medium) }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(CrushSpace.S + 2.dp)) {
                    QrCode(item.url, Modifier.size(280.dp).clip(RoundedCornerShape(12.dp)))
                    Text("Scan to read on your phone", fontSize = CrushType.Label, color = CrushColors.TextDim)
                }
            }
        }
    }
}

/** Black modules on a white square with the 4-module quiet zone scanners need. */
@Composable
private fun QrCode(text: String, modifier: Modifier) {
    val matrix: BitMatrix? = remember(text) {
        runCatching {
            QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 4))
        }.getOrNull()
    }
    Canvas(modifier.background(Color.White)) {
        val m = matrix ?: return@Canvas
        val cell = kotlin.math.floor(size.minDimension / m.width)
        val origin = (size.minDimension - cell * m.width) / 2
        for (y in 0 until m.height) for (x in 0 until m.width) {
            if (m[x, y]) drawRect(Color.Black, Offset(origin + x * cell, origin + y * cell), Size(cell, cell))
        }
    }
}
