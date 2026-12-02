package com.crushlauncher.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import com.crushlauncher.data.Prefs
import kotlinx.coroutines.flow.combine
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme
import com.crushlauncher.R

object CrushColors {
    val Background = Color(0xFF08090C) // near-black, OLED friendly
    val Surface = Color(0xFF14161B)
    val Dialog = Color(0xFF0E1014)
    val SurfaceHigh = Color(0xFF262A32)
    val Accent = Color(0xFF8FB4DC) // calm steel blue: switches, progress, selected states only
    val OnAccent = Color(0xFF0B0C0F)
    val Text = Color(0xFFEEEEEA)
    val TextDim = Color(0xB3EEEEEA) // 70%: 4.5:1 and better on the dark scrim, also over a bright photo
    val TextSecondary = Color(0x80EEEEEA) // 50%: captions under a title
    val Up = Color(0xFF6FBF8E)
    val Down = Color(0xFFE07A7A)
    val Hairline = Color.White.copy(alpha = 0.09f) // glass edge
    val Glass = Color.White.copy(alpha = 0.055f) // glass fill over the dark page
}

/** One variable font (Geist, OFL); the weights actually used. */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val CrushFont = FontFamily(
    listOf(400, 500, 600).map { w -> Font(R.font.geist, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w))) },
)

/** The one type scale: use these instead of literal sizes. */
object CrushType {
    val Display = 34.sp
    val Title = 26.sp
    val Heading = 20.sp
    val Body = 16.sp
    val Label = 14.sp
    val Caption = 12.sp

    /** Editorial hero title: tight and heavy. */
    val Hero = TextStyle(fontFamily = CrushFont, fontSize = 28.sp, lineHeight = 1.1.em, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.022).em)

    /** Small uppercase label above a title; pass the text uppercased. */
    val Eyebrow = TextStyle(fontFamily = CrushFont, fontSize = Caption, fontWeight = FontWeight.Medium, letterSpacing = 1.6.sp)
    /** A small source or status line in sentence case: the Eyebrow size without the wide tracking. */
    val Source = TextStyle(fontFamily = CrushFont, fontSize = Caption, fontWeight = FontWeight.Medium)

    /** Fixed-width digits so clocks, prices and times do not jitter. */
    val Tabular = TextStyle(fontFamily = CrushFont, fontFeatureSettings = "tnum", letterSpacing = 0.sp, lineHeight = 1.25.em)
}

/** The one spacing scale. */
object CrushSpace {
    val Xs = 4.dp
    val S = 8.dp
    val M = 16.dp
    val L = 24.dp
    val Xl = 48.dp
}

object CrushDims {
    val ScreenPadding = CrushSpace.Xl
    val RowGap = 20.dp
}

/** Settings > Appearance > Size: the title text, all other text (a scale), the card width and everything at once ([overall]). */
data class CrushSizes(val title: TextUnit = 20.sp, val textScale: Float = 1f, val card: Dp = 144.dp, val overall: Float = 0.8f)

val LocalSizes = compositionLocalOf { CrushSizes() }

/** The density before the text scale (the overall size included), for screens that keep their own text size (player, screensavers). */
val LocalBaseDensity = staticCompositionLocalOf<Density?> { null }

internal val TITLE_SP = listOf(18, 23, 29)
internal val TEXT_SCALE = listOf(1f, 1.12f, 1.28f)
internal val CARD_DP = listOf(120, 144, 176)
internal val OVERALL = listOf(0.7f, 0.8f, 0.9f, 1f)

/** "small" / "medium" / "large"; anything else (including nothing stored) is medium. */
fun sizeIndex(raw: String?) = when (raw) { "small" -> 0; "large" -> 2; else -> 1 }

/** "70" / "80" / "90" / "100" (percent); anything else (including nothing stored) is 80. */
fun overallIndex(raw: String?) = when (raw) { "70" -> 0; "90" -> 2; "100" -> 3; else -> 1 }

fun crushSizes(title: String?, text: String?, cards: String?, overall: String? = null) =
    CrushSizes(TITLE_SP[sizeIndex(title)].sp, TEXT_SCALE[sizeIndex(text)], CARD_DP[sizeIndex(cards)].dp, OVERALL[overallIndex(overall)])

/** Shared motion: critically damped springs for focus and size, one soft ease-out curve for fades and screen changes. */
object CrushMotion {
    fun <T> snap() = spring<T>(dampingRatio = 1f, stiffness = 500f)
    val Ease = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
    fun <T> fade(ms: Int = ScreenMs) = tween<T>(ms, easing = Ease)
    const val ScreenMs = 220
}

private fun TextStyle.geist() = copy(fontFamily = CrushFont, letterSpacing = 0.sp)

private fun Typography.geist() = Typography(
    displayLarge.geist(), displayMedium.geist(), displaySmall.geist(),
    headlineLarge.geist(), headlineMedium.geist(), headlineSmall.geist(),
    titleLarge.geist(), titleMedium.geist(), titleSmall.geist(),
    bodyLarge.geist(), bodyMedium.geist(), bodySmall.geist(),
    labelLarge.geist(), labelMedium.geist(), labelSmall.geist(),
)

/** Drops the text scale for content that keeps its own sizes. */
@Composable
fun NoTextScale(content: @Composable () -> Unit) {
    val base = LocalBaseDensity.current
    if (base == null) content() else CompositionLocalProvider(LocalDensity provides base, content = content)
}

/** [sized] false (screensaver service) skips the user's sizes. Until they are read nothing is drawn: no jump from the defaults. */
@Composable
fun CrushTheme(sized: Boolean = true, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val read = if (sized) remember { sizesFlow(Prefs(context)) }.collectAsState(null).value else CrushSizes()
    if (read == null) { Box(Modifier.fillMaxSize().background(CrushColors.Background)); return }
    val sys = LocalDensity.current
    // Scaling the density shrinks dp and sp alike, so every size in the app follows; the text scale rides on top.
    val base = if (sized) Density(sys.density * read.overall, sys.fontScale) else sys
    CompositionLocalProvider(
        LocalBaseDensity provides base,
        LocalDensity provides Density(base.density, base.fontScale * read.textScale),
        LocalSizes provides read,
    ) { ThemedContent(content) }
}

private fun sizesFlow(prefs: Prefs) = combine(prefs.string("size.title", ""), prefs.string("size.text", ""), prefs.string("size.cards", ""), prefs.string("size.overall", "")) { t, x, c, o -> crushSizes(t, x, c, o) }

@Composable
private fun ThemedContent(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = CrushColors.Accent,
            onPrimary = CrushColors.OnAccent,
            secondary = CrushColors.SurfaceHigh,
            onSecondary = CrushColors.Text,
            background = CrushColors.Background,
            onBackground = CrushColors.Text,
            surface = CrushColors.Background,
            onSurface = CrushColors.Text,
            surfaceVariant = CrushColors.Surface,
            onSurfaceVariant = CrushColors.TextDim,
            inverseSurface = CrushColors.SurfaceHigh,
            inverseOnSurface = CrushColors.Text,
            border = CrushColors.TextDim,
        ),
        typography = Typography().geist(),
    ) {
        // Texts that pass only a fontSize inherit this: the font, no extra tracking, and a line height that follows the size.
        CompositionLocalProvider(LocalTextStyle provides LocalTextStyle.current.copy(fontFamily = CrushFont, letterSpacing = 0.sp, lineHeight = 1.25.em)) {
            Surface(Modifier.fillMaxSize()) { content() }
        }
    }
}
