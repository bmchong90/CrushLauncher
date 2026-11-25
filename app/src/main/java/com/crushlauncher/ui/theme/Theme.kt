package com.crushlauncher.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
    val Scrim = Color(0xE6000000)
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
    val Hero = TextStyle(fontFamily = CrushFont, fontSize = 40.sp, lineHeight = 1.05.em, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.9).sp)

    /** Small uppercase label above a title; pass the text uppercased. */
    val Eyebrow = TextStyle(fontFamily = CrushFont, fontSize = Caption, fontWeight = FontWeight.Medium, letterSpacing = 1.6.sp)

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
    val RowGap = CrushSpace.S
    val TileWidth = 176.dp
}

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

@Composable
fun CrushTheme(content: @Composable () -> Unit) {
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
