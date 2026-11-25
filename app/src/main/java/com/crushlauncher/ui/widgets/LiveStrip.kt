package com.crushlauncher.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.crushlauncher.ui.theme.CrushColors

/** A thin vertical rule between groups; the strip and the action buttons share it. */
@Composable
fun StripDivider() = Box(Modifier.width(1.dp).fillMaxHeight(0.5f).background(CrushColors.Hairline))

/**
 * Every registered [LiveWidgets] item in a row, groups split by a hairline. A widget that has nothing to show
 * measures 0 wide and gets neither gap nor rule; each later one gets only the width that is left (tickers fit to it).
 */
@Composable
fun LiveStrip(modifier: Modifier = Modifier) {
    val widgets = LiveWidgets.all
    Layout(
        content = {
            widgets.forEach { Box { it.content() } }
            repeat(widgets.size) { StripDivider() }
        },
        modifier = modifier,
    ) { items, c ->
        val n = widgets.size
        val gap = 12.dp.roundToPx() // the stops pad their content by 8 more, so about 20 dp from a rule to a widget's content
        val ruleW = 1.dp.roundToPx()
        var x = 0
        var left = c.maxWidth
        val placed = ArrayList<Pair<Placeable, Int>>()
        var height = 0
        var rule = 0
        for (i in 0 until n) {
            val reserve = if (placed.isEmpty()) 0 else gap * 2 + ruleW
            val p = items[i].measure(Constraints(maxWidth = (left - reserve).coerceAtLeast(0)))
            if (p.width == 0) continue
            if (reserve > 0) {
                placed += items[n + rule++].measure(Constraints(maxHeight = c.maxHeight)) to (x + gap)
                x += reserve
                left -= reserve
            }
            placed += p to x
            x += p.width
            left -= p.width
        }
        placed.forEach { height = maxOf(height, it.first.height) }
        layout(maxOf(x, c.minWidth), height) { placed.forEach { (p, px) -> p.placeRelative(px, (height - p.height) / 2) } }
    }
}
