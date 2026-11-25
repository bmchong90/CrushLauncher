package com.crushlauncher.apps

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.LocalSizes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
