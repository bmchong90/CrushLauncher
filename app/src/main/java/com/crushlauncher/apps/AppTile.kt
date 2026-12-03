package com.crushlauncher.apps

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import androidx.compose.ui.semantics.semantics
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import com.crushlauncher.ui.theme.tvClick

import androidx.compose.runtime.LaunchedEffect
import com.crushlauncher.ui.home.glowColor
import com.crushlauncher.ui.home.Ambient
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import com.crushlauncher.ui.theme.CrushFocus
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.LocalSizes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.crushlauncher.ui.theme.CrushIcons
import com.crushlauncher.ui.theme.CrushCard
import com.crushlauncher.ui.theme.CrushColors
import com.crushlauncher.ui.theme.CrushDims
import com.crushlauncher.ui.theme.CrushSpace
import com.crushlauncher.ui.theme.CrushType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** [color] is the art's average colour, darkened for white text; null only when it has no pixels. */
internal class AppArt(val image: ImageBitmap, val isBanner: Boolean, val color: Color? = null, val glow: Color = CrushColors.Accent)

/** Decoded art, so tiles do not re-decode (and flash) on every return to Home. Cleared when any package changes. */
internal val artCache = LruCache<String, AppArt>(60)

private const val TILE_ART_PX = 352 // a tile is 176dp wide at 2x

/** Banner if the app has one, else its icon. Blocking: call off the main thread. [intent] null = resolve by package. */
internal fun loadAppArt(context: Context, packageName: String, intent: Intent? = null): AppArt? {
    val width = TILE_ART_PX
    val key = packageName
    artCache.get(key)?.let { return it }
    val pm = context.packageManager
    return runCatching {
        val launch = intent ?: pm.getLeanbackLaunchIntentForPackage(packageName) ?: pm.getLaunchIntentForPackage(packageName)
        val banner = launch?.let { pm.getActivityBanner(it) } ?: pm.getApplicationBanner(packageName)
        val isBanner = banner != null
        val bmp = if (banner != null) banner.toBitmap(width, width * 9 / 16) else {
            val icon = launch?.let { pm.getActivityIcon(it) } ?: pm.getApplicationIcon(packageName)
            icon.toBitmap(width * 2 / 5, width * 2 / 5)
        }
        val px = IntArray(1024)
        Bitmap.createScaledBitmap(bmp, 32, 32, true).getPixels(px, 0, 32, 0, 0, 32, 32)
        AppArt(bmp.asImageBitmap(), isBanner, Color(tileColor(px)), Color(glowColor(px))).also { artCache.put(key, it) }
    }.getOrNull()
}

/** The app's icon for a row header, decoded once off the main thread. Cleared with [artCache]. */
internal val iconCache = LruCache<String, ImageBitmap>(30)

@Composable
internal fun rememberAppIcon(packageName: String?): ImageBitmap? {
    val context = LocalContext.current
    return produceState(packageName?.let(iconCache::get), packageName) {
        value = packageName?.let { p -> iconCache.get(p) ?: loadAppIcon(context, p) }
    }.value
}

/** Loads (and caches) [packageName]'s icon ahead of time, so a row's details show it from the first focus. */
internal suspend fun warmAppIcon(context: android.content.Context, packageName: String?) { if (packageName != null && iconCache.get(packageName) == null) loadAppIcon(context, packageName) }

private suspend fun loadAppIcon(context: android.content.Context, p: String) = withContext(Dispatchers.IO) {
    runCatching { context.packageManager.getApplicationIcon(p).toBitmap(72, 72).asImageBitmap() }.getOrNull()?.also { iconCache.put(p, it) }
}

/** Decodes [apps]' tile art and phone icon now (in parallel), so a row shows them from its first frame instead of popping in. */
internal suspend fun warmAppTiles(context: Context, apps: List<AppEntry>) = coroutineScope {
    apps.map { a -> async(Dispatchers.IO) { loadPhoneIcon(context, a.packageName, a.launchIntent); loadAppArt(context, a.packageName, a.launchIntent) } }.awaitAll()
}

/** [modifier] is an addition to the brief's signature (trailing, defaulted) so callers can attach a FocusRequester. */
@Composable
fun AppTile(
    app: AppEntry,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onFocused: () -> Unit = {},
    modifier: Modifier = Modifier,
    rowActive: Boolean = false,
    favorite: Boolean = false, // a small accent dot in the corner (All apps)
) {
    val context = LocalContext.current
    val art by produceState<AppArt?>(artCache.get(app.packageName), app.packageName) {
        value = withContext(Dispatchers.IO) { loadAppArt(context, app.packageName, app.launchIntent) }
    }
    var focused by remember { mutableStateOf(false) }
    val glow = art?.glow ?: CrushColors.Accent
    if (focused) LaunchedEffect(glow) { Ambient.color = glow } // only the focused tile runs an effect
    CrushCard(
        glow = glow,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier
            .width(LocalSizes.current.card)
            .aspectRatio(16f / 9f)
            .onFocusChanged { focused = it.hasFocus; if (it.hasFocus) onFocused() },
    ) {
        val a = art
        if (a != null && a.isBanner) {
            Image(a.image, app.label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Column(
                // The app's colour, muted towards the card surface so a row of icons stays quiet.
                Modifier.fillMaxSize().background(lerp(CrushColors.Surface, a?.color ?: CrushColors.Surface, 0.6f)).padding(horizontal = CrushSpace.S, vertical = CrushSpace.Xs),
                verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (a != null) Image(a.image, null, Modifier.size(LocalSizes.current.card * 0.28f))
                Text(app.label, fontSize = CrushType.Caption, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
        if (favorite) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(6.dp).background(CrushColors.Accent.copy(alpha = 0.7f), CircleShape))
        // Unfocused tiles sit back so a white banner never glares, and further while the row holds focus so the focused one leads.
        if (!focused) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (rowActive) UNFOCUSED_SHADE else 0.2f)))
    }
}

/** Phone-style icons: the launcher icon drawn as a rounded square, decoded at 1.5x the 2x size of its 56 dp. Cleared with [artCache]. */
internal val phoneIconCache = LruCache<String, ImageBitmap>(60)
private const val PHONE_ICON_PX = 168
internal val PhoneIconDp = 56.dp
private val PhoneTileDp = 72.dp // a little wider than the icon: the focused name may spill past it

/** Blocking: call off the main thread. An adaptive icon is drawn as its two layers and cropped to the visible 72/108, so the mask is ours, not the system's. */
private fun loadPhoneIcon(context: Context, packageName: String, intent: Intent?): ImageBitmap? {
    phoneIconCache.get(packageName)?.let { return it }
    val pm = context.packageManager
    return runCatching {
        val launch = intent ?: pm.getLeanbackLaunchIntentForPackage(packageName) ?: pm.getLaunchIntentForPackage(packageName)
        val d = runCatching { launch?.let { pm.getActivityIcon(it) } }.getOrNull() ?: pm.getApplicationIcon(packageName)
        val bmp = if (d is AdaptiveIconDrawable) {
            val full = PHONE_ICON_PX * 3 / 2
            val c = Bitmap.createBitmap(full, full, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(c)
            listOf(d.background, d.foreground).forEach { it?.setBounds(0, 0, full, full); it?.draw(canvas) }
            Bitmap.createBitmap(c, full / 6, full / 6, PHONE_ICON_PX, PHONE_ICON_PX)
        } else d.toBitmap(PHONE_ICON_PX, PHONE_ICON_PX)
        bmp.asImageBitmap().also { phoneIconCache.put(packageName, it) }
    }.getOrNull()
}

/**
 * The phone-style twin of [AppTile]: same click, long press, focus and ambient colour. The focused icon grows and its name
 * shows small beneath it; while [rowActive] (the row holds focus) the other icons fade well back.
 */
@Composable
fun AppIconTile(
    app: AppEntry,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onFocused: () -> Unit = {},
    modifier: Modifier = Modifier,
    rowActive: Boolean = false, // trailing so HomeScreen's positional call still binds modifier
) {
    val context = LocalContext.current
    val icon by produceState<ImageBitmap?>(phoneIconCache.get(app.packageName), app.packageName) {
        value = withContext(Dispatchers.IO) { loadPhoneIcon(context, app.packageName, app.launchIntent) }
    }
    val art by produceState<AppArt?>(artCache.get(app.packageName), app.packageName) {
        value = withContext(Dispatchers.IO) { loadAppArt(context, app.packageName, app.launchIntent) }
    }
    IconTileFrame(app.label, art?.glow ?: CrushColors.Accent, onClick, onLongClick, onFocused, modifier, rowActive) {
        icon?.let { Image(it, null, Modifier.fillMaxSize()) }
    }
}

/** The last tile of the favorites row: all apps, drawn as a card or an icon to match the row. */
@Composable
fun AllAppsTile(icons: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, rowActive: Boolean = false) {
    if (icons) IconTileFrame("All apps", CrushColors.Accent, onClick, {}, {}, modifier, rowActive) {
        Box(Modifier.fillMaxSize().background(CrushColors.Surface), contentAlignment = Alignment.Center) {
            Icon(CrushIcons.Apps, null, Modifier.fillMaxSize(0.42f), tint = CrushColors.TextDim)
        }
    } else {
        var focused by remember { mutableStateOf(false) }
        CrushCard(
            glow = CrushColors.Accent, onClick = onClick,
            modifier = modifier.width(LocalSizes.current.card).aspectRatio(16f / 9f).onFocusChanged { focused = it.hasFocus; if (it.hasFocus) Ambient.color = CrushColors.Accent },
        ) {
            Column(
                Modifier.fillMaxSize().background(CrushColors.Surface),
                verticalArrangement = Arrangement.spacedBy(CrushSpace.Xs, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(CrushIcons.Apps, null, Modifier.size(LocalSizes.current.card * 0.16f), tint = CrushColors.TextDim)
                Text("All apps", fontSize = CrushType.Caption, color = CrushColors.TextDim, maxLines = 1)
            }
            if (!focused && rowActive) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = UNFOCUSED_SHADE)))
        }
    }
}

/** How dark an unfocused card sits while its row holds focus. */
internal const val UNFOCUSED_SHADE = 0.45f

/** What an icon tile is apart from its picture: the slot, the grow on focus, the small name under the focused one, the fade of the rest. */
@Composable
private fun IconTileFrame(
    label: String, glow: Color, onClick: () -> Unit, onLongClick: () -> Unit, onFocused: () -> Unit, modifier: Modifier, rowActive: Boolean,
    picture: @Composable () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.4f else 1f, CrushMotion.snap(), label = "icon-scale")
    val lift by animateFloatAsState(if (focused) 1f else 0f, CrushMotion.snap(), label = "label-lift")
    val iconAlpha by animateFloatAsState(if (rowActive && !focused) 0.35f else 1f, CrushMotion.fade(160), label = "icon-alpha")
    val labelAlpha by animateFloatAsState(if (focused) 1f else 0f, CrushMotion.fade(160), label = "label-alpha")
    val ratio = LocalSizes.current.card / 144.dp // rows resized in the row menu scale their icons too
    val iconDp = PhoneIconDp * ratio
    val iconShape = RoundedCornerShape(12.dp * ratio)
    val labelDp = 16.dp // fixed, so focus never changes the row's height
    if (focused) LaunchedEffect(glow) { Ambient.color = glow }
    Box(Modifier.width(PhoneTileDp * ratio).zIndex(if (focused) 1f else 0f)) {
        // The icon grows 0.2 x its size past each edge of its slot: the top padding keeps that room, and the label moves down past the bottom.
        Column(
            Modifier.fillMaxWidth().padding(top = CrushSpace.S + iconDp * 0.2f, bottom = CrushSpace.S + iconDp * 0.1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(CrushSpace.S - 2.dp),
        ) {
            Box( // the space is kept while the icon loads
                Modifier.size(iconDp)
                    .graphicsLayer { scaleX = scale; scaleY = scale; alpha = iconAlpha }
                    .clip(iconShape),
            ) { picture() }
            Text(
                label, fontSize = CrushType.Caption, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                color = CrushColors.Text,
                // Unbounded so a long name can spill past the item (centred, the row does not reflow); widthIn bounds it to 1.8x.
                // Unbounded height too: in a 16 dp box the text was clipped, cutting off descenders ("All apps").
                modifier = Modifier.height(labelDp).wrapContentHeight(Alignment.Top, unbounded = true).clearAndSetSemantics { }.wrapContentWidth(unbounded = true)
                    .widthIn(max = PhoneTileDp * 1.8f)
                    .graphicsLayer { alpha = labelAlpha; translationY = (iconDp * 0.2f * lift).toPx() },
            )
        }
        // The focus target is the icon slot, over the drawing rather than around it (a Surface would clip the grown icon): its centre is the icon.s.
        Box(
            Modifier.align(Alignment.TopCenter).padding(top = CrushSpace.S + iconDp * 0.2f).then(modifier).size(iconDp).semantics { contentDescription = label }
                .onFocusChanged { focused = it.hasFocus; if (it.hasFocus) onFocused() }
                .tvClick(onClick, onLongClick),
        )
    }
}
