package com.crushlauncher.ui.theme

import androidx.compose.animation.VectorConverter
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** Whether Home's start curtain has been lifted (once per process). Until then first-appearance fades jump to their end state under it. */
object StartReveal {
    var done by mutableStateOf(false)
}

/** A fade of [ms] once the start curtain is up, otherwise an instant jump (the curtain hides it). Read in composition. */
fun <T> startFade(ms: Int, easing: Easing = LinearEasing): FiniteAnimationSpec<T> = if (StartReveal.done) tween(ms, easing = easing) else snap()

/** A colour is a placeholder until it first differs from [default]; the first real value is jumped to, not faded from the placeholder. */
internal fun seenReal(seen: Boolean, target: Color, default: Color) = seen || target != default

/**
 * [target] animated with [spec], except that while it has not yet shown a value other than [default] (grey, white, the accent...)
 * it jumps: the first real value appears at once, later changes fade.
 */
@Composable
fun rememberSnapFirstColor(target: Color, spec: AnimationSpec<Color>, default: Color): State<Color> {
    val anim = remember { Animatable(target, Color.VectorConverter(target.colorSpace)) }
    val seen = remember { booleanArrayOf(false) }
    LaunchedEffect(target) {
        val first = !seen[0]
        seen[0] = seenReal(seen[0], target, default)
        if (first) anim.snapTo(target) else anim.animateTo(target, spec)
    }
    return anim.asState()
}
