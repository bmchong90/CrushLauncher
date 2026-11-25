package com.crushlauncher.ui.home

import androidx.compose.ui.unit.Dp
import kotlin.math.max
import kotlin.math.min

/** Enough for a narrow card to read well without the row towering over its neighbours. */
const val PORTRAIT_ROW = 1.25f

/** Height factor of a row by its most common card shape: wide (16:9, 3:2) 1, square-ish (1:1, 4:3) 1.1, portrait (2:3, poster) [PORTRAIT_ROW]. Ties go to the wider. */
fun rowFactor(ratios: List<Float>): Float {
    val wide = ratios.count { it >= 1.4f }
    val portrait = ratios.count { it < 0.9f }
    val square = ratios.size - wide - portrait
    return when { wide >= square && wide >= portrait -> 1f; square >= portrait -> 1.1f; else -> PORTRAIT_ROW }
}

/** One height for every card of a row; a 16:9 row is [card] wide. */
fun rowHeight(ratios: List<Float>, card: Dp): Dp = card * (9f / 16f) * rowFactor(ratios)

/** The loaded art ([real], width / height; 0 = not loaded yet) is too far from the declared shape to crop. 4:3 on 16:9 still crops: YouTube bakes black bars into it. */
fun needsFit(real: Float, declared: Float): Boolean = real > 0f && max(real, declared) / min(real, declared) > 1.45f
