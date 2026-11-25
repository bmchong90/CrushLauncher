package com.crushlauncher.apps

import android.content.Context
import android.graphics.Bitmap
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Text
import com.crushlauncher.ui.theme.CrushDims
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class AppArt(val image: ImageBitmap, val isBanner: Boolean, val color: Color? = null)

/** Banner if the app has one, else its icon. Blocking: call off the main thread. [intent] null = resolve by package. */
internal fun loadAppArt(context: Context, packageName: String, intent: Intent? = null): AppArt? {
    val pm = context.packageManager
    return runCatching {
        val launch = intent ?: pm.getLeanbackLaunchIntentForPackage(packageName) ?: pm.getLaunchIntentForPackage(packageName)
        val banner = launch?.let { pm.getActivityBanner(it) } ?: pm.getApplicationBanner(packageName)
        if (banner != null) {
            AppArt(banner.toBitmap(320, 180).asImageBitmap(), true)
        } else {
            val icon = launch?.let { pm.getActivityIcon(it) } ?: pm.getApplicationIcon(packageName)
            val bmp = icon.toBitmap(128, 128)
            val px = IntArray(64)
            Bitmap.createScaledBitmap(bmp, 8, 8, true).getPixels(px, 0, 8, 0, 0, 8, 8)
            AppArt(bmp.asImageBitmap(), false, Color(tileColor(px)))
        }
    }.getOrNull()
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
    val art by produceState<AppArt?>(null, app.packageName) {
        value = withContext(Dispatchers.IO) { loadAppArt(context, app.packageName, app.launchIntent) }
    }
    Card(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier
            .width(CrushDims.TileWidth)
            .aspectRatio(16f / 9f)
            .onFocusChanged { if (it.hasFocus) onFocused() },
        scale = CardDefaults.scale(focusedScale = 1.08f),
        border = CardDefaults.border(focusedBorder = Border(BorderStroke(3.dp, Color.White))),
    ) {
        val a = art
        if (a != null && a.isBanner) {
            Image(a.image, app.label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Column(
                Modifier.fillMaxSize().background(a?.color ?: Color(0xFF1B1B22)).padding(8.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (a != null) Image(a.image, null, Modifier.size(48.dp))
                Text(app.label, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
