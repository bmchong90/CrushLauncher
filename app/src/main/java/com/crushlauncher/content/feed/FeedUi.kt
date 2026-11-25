package com.crushlauncher.content.feed

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.home.HeroState
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushDims
import com.crushlauncher.ui.widgets.refreshWhileStarted
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun age(i: FeedItem) = listOf(i.sourceName, relativeAge(i.publishedAt, System.currentTimeMillis()))
    .filter { it.isNotEmpty() }.joinToString(" · ")

/**
 * The "Feed" section of Home: source chips (focusing one selects it) over one row of headline cards.
 * [onFocused] fires whenever focus lands anywhere in it; [onPreview] feeds the hero.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun FeedSection(onFocused: () -> Unit, onPreview: (HeroState) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val sources = parseSources(prefs.string("feed.sources", DEFAULT_SOURCES_JSON).collectAsState(DEFAULT_SOURCES_JSON).value)
    val all by FeedData.items.collectAsState()
    val picked by FeedData.selected.collectAsState()
    val selected = if (sources.any { it.id == picked }) picked else FEED_ALL
    val items = FeedData.itemsFor(selected, sources, all)
    var open by remember { mutableStateOf<FeedItem?>(null) }
    val back = remember { FocusRequester() }
    var lastClicked by remember { mutableStateOf<String?>(null) }

    // Fetches only the sources whose 15 minutes are up; restarts when the source list changes.
    refreshWhileStarted(sources, 60_000L) { FeedData.refresh(sources) }

    Column {
        Text("Feed", fontSize = 18.sp, modifier = Modifier.padding(start = CrushDims.ScreenPadding))
        LazyRow(
            modifier = Modifier.focusRestorer(),
            contentPadding = PaddingValues(horizontal = CrushDims.ScreenPadding, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(listOf(FeedSource(FEED_ALL, "All", "", "")) + sources, key = { it.id }) { s ->
                val on = s.id == selected
                Button(
                    onClick = { FeedData.selected.value = s.id },
                    colors = ButtonDefaults.colors(containerColor = if (on) CrushColors.Accent else CrushColors.Surface),
                    modifier = Modifier.onFocusChanged { if (it.hasFocus) { FeedData.selected.value = s.id; onFocused() } },
                ) { Text(s.name, fontSize = 14.sp, maxLines = 1) }
            }
        }
        when {
            items == null -> Quiet("Loading headlines…")
            items.isEmpty() -> Quiet(
                if (sources.isEmpty()) "No sources yet. Add one in Settings > Feed."
                else "No headlines right now. Check the network connection.",
            )
            // No focusRestorer here: the items change with the chip, and its pinned item then crashes Compose on re-entry.
            else -> LazyRow(
                contentPadding = PaddingValues(horizontal = CrushDims.ScreenPadding, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(items, key = { it.id }) { item ->
                    HeadlineCard(
                        item,
                        if (item.id == lastClicked) Modifier.focusRequester(back) else Modifier,
                        onClick = { lastClicked = item.id; open = item },
                    ) {
                        onFocused()
                        onPreview(HeroState(item.title, age(item), item.summary.ifEmpty { null }, item.imageUrl))
                    }
                }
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
    Text(text, fontSize = 14.sp, color = Color.Gray, modifier = Modifier.padding(horizontal = CrushDims.ScreenPadding, vertical = 24.dp))

@Composable
private fun HeadlineCard(item: FeedItem, modifier: Modifier, onClick: () -> Unit, onFocused: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = modifier.width(260.dp).height(200.dp).onFocusChanged { if (it.hasFocus) onFocused() },
        scale = CardDefaults.scale(focusedScale = 1.06f),
        border = CardDefaults.border(focusedBorder = Border(BorderStroke(3.dp, Color.White))),
    ) {
        // No image: a plain tile in a stable colour per source.
        Column(Modifier.fillMaxSize().background(Color.hsv(item.sourceId.hashCode().mod(360).toFloat(), 0.35f, 0.3f))) {
            item.imageUrl?.let {
                AsyncImage(it, null, Modifier.fillMaxWidth().height(96.dp), contentScale = ContentScale.Crop)
            }
            Column(Modifier.padding(10.dp).fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                Text(item.title, fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(age(item), fontSize = 14.sp, color = Color(0xFFBBBBBB), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Reader(item: FeedItem, onDismiss: () -> Unit) {
    val close = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { close.requestFocus() } }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Row(
            Modifier.width(860.dp).background(CrushColors.Surface, RoundedCornerShape(12.dp)).padding(24.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item.imageUrl?.let {
                    AsyncImage(it, null, Modifier.fillMaxWidth().height(160.dp), contentScale = ContentScale.Crop)
                }
                Text(item.title, fontSize = 22.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                Text(age(item), fontSize = 14.sp, color = Color(0xFFBBBBBB))
                if (item.summary.isNotEmpty()) Text(item.summary, fontSize = 16.sp, maxLines = 8, overflow = TextOverflow.Ellipsis)
                Button(onClick = onDismiss, modifier = Modifier.focusRequester(close)) { Text("Close", fontSize = 14.sp) }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                QrCode(item.url, Modifier.size(280.dp))
                Text("Scan to read on your phone", fontSize = 14.sp)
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
