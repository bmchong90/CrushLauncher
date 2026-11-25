package com.crushlauncher.apps

import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface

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
import androidx.compose.animation.core.animateDpAsState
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
import androidx.tv.material3.Text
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
        value = packageName?.let { p ->
            iconCache.get(p) ?: withContext(Dispatchers.IO) {
                runCatching { context.packageManager.getApplicationIcon(p).toBitmap(72, 72).asImageBitmap() }.getOrNull()?.also { iconCache.put(p, it) }
            }
        }
    }.value
}

/** [modifier] is an addition to the brief's signature (trailing, defaulted) so callers can attach a FocusRequester. */
@Composable
fun AppTile(
    app: AppEntry,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onFocused: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val art by produceState<AppArt?>(artCache.get(app.packageName), app.packageName) {
        value = withContext(Dispatchers.IO) { loadAppArt(context, app.packageName, app.launchIntent) }
    }
    var focused by remember { mutableStateOf(false) }
    // Unfocused tiles sit slightly back so a white banner never glares on the dark page.
    val dim by animateFloatAsState(if (focused) 0f else 1f, CrushMotion.fade(200), label = "dim")
    val glow = art?.glow ?: CrushColors.Accent
    LaunchedEffect(focused, glow) { if (focused) Ambient.color = glow }
    CrushCard(
        glow = glow,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier
            .width(LocalSizes.current.card)
            .aspectRatio(16f / 9f)
            .onFocusChanged { focused = it.hasFocus; if (it.hasFocus) onFocused() },
    ) {
        Box(Modifier.fillMaxSize()) {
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
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = dim }.background(Color.Black.copy(alpha = 0.2f)))
        }
    }
}

/** Phone-style icons: the launcher icon drawn as a rounded square, decoded at 1.5x the 2x size of its 56 dp. Cleared with [artCache]. */
internal val phoneIconCache = LruCache<String, ImageBitmap>(60)
private const val PHONE_ICON_PX = 168
internal val PhoneIconDp = 56.dp
private val PhoneTileDp = 84.dp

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
 * The phone-style twin of [AppTile]: same click, long press, focus and ambient colour; the app's icon and its name beneath.
 * The focused icon grows and its name appears; while [rowActive] (the row holds focus) the other icons dim and their names hide.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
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
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.4f else 1f, CrushMotion.snap(), label = "icon-scale")
    val lift by animateFloatAsState(if (focused) 1f else 0f, CrushMotion.snap(), label = "label-lift")
    val iconAlpha by animateFloatAsState(if (rowActive && !focused) 0.6f else 1f, CrushMotion.fade(160), label = "icon-alpha")
    val labelAlpha by animateFloatAsState(if (focused || !rowActive) 1f else 0f, CrushMotion.fade(160), label = "label-alpha")
    val glowDp by animateDpAsState(if (focused) 12.dp else 0.dp, CrushMotion.fade(160), label = "icon-glow")
    val ratio = LocalSizes.current.card / 144.dp // rows resized in the row menu scale their icons too
    val iconDp = PhoneIconDp * ratio
    val iconShape = RoundedCornerShape(12.dp * ratio)
    val labelDp = 20.dp // fixed, so focus never changes the row's height
    val glow = art?.glow ?: CrushColors.Accent
    LaunchedEffect(focused, glow) { if (focused) Ambient.color = glow }
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.width(PhoneTileDp * ratio).zIndex(if (focused) 1f else 0f)
            .onFocusChanged { focused = it.hasFocus; if (it.hasFocus) onFocused() },
        shape = ClickableSurfaceDefaults.shape(CrushFocus.TileShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, focusedContainerColor = Color.Transparent, pressedContainerColor = Color.Transparent,
            contentColor = CrushColors.Text, focusedContentColor = CrushColors.Text, pressedContentColor = CrushColors.Text,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        // The icon grows 0.2 x its size past each edge of its slot: the top padding keeps that room, and the label moves down past the bottom.
        Column(
            Modifier.fillMaxWidth().padding(top = CrushSpace.S + iconDp * 0.2f, bottom = CrushSpace.S),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(CrushSpace.S - 2.dp),
        ) {
            Box( // the space is kept while the icon loads
                Modifier.size(iconDp)
                    .graphicsLayer { scaleX = scale; scaleY = scale; alpha = iconAlpha }
                    .shadow(glowDp, iconShape, ambientColor = glow.copy(alpha = 0.1f), spotColor = glow.copy(alpha = 0.1f)) // the soft glow follows the icon's shape
                    .clip(iconShape),
            ) {
                icon?.let { Image(it, null, Modifier.fillMaxSize()) }
            }
            Text(
                app.label, fontSize = if (focused) CrushType.Label else CrushType.Caption, fontWeight = if (focused) FontWeight.SemiBold else null,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                color = if (focused) CrushColors.Text else CrushColors.TextDim,
                // Unbounded so a focused name can spill past the item (centred, the row does not reflow); widthIn bounds it to 1.8x.
                modifier = Modifier.height(labelDp).wrapContentWidth(unbounded = true)
                    .widthIn(max = if (focused) PhoneTileDp * 1.8f else PhoneTileDp - CrushSpace.Xs * 2)
                    .graphicsLayer { alpha = labelAlpha; translationY = (iconDp * 0.2f * lift).toPx() },
            )
        }
    }
}
