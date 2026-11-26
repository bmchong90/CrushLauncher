package com.crushlauncher.ui.widgets

import androidx.compose.runtime.Composable
import com.crushlauncher.media.NowPlayingWidget
import com.crushlauncher.media.PlayerNav

/**
 * HOW TO ADD A LIVE-STRIP WIDGET
 * 1. Create one new file in this package, e.g. `FooWidget.kt`, with a `@Composable fun FooWidget()` that
 *    renders one compact item (return early and emit nothing when there is nothing to show). It is not a focus stop
 *    unless wrapped in [StripStop]. A group has four text lines ([StripGrid]): lines 1-2 are the compact bar, lines 3-4 sit under
 *    them in a column with [stripExtra] (revealed while the bar is expanded). Lay all four out always, so the width never changes.
 * 2. Keep its network/cache state in [LiveData] (or its own object) so it survives the strip leaving composition;
 *    run its refresh loop inside the composable with [refreshWhileStarted].
 * 3. Add `LiveWidget("foo") { FooWidget() }` to [LiveWidgets.all]. Order there is left-to-right order on screen.
 */
data class LiveWidget(val id: String, val content: @Composable () -> Unit)

object LiveWidgets {
    val all: List<LiveWidget> = listOf(
        LiveWidget("timeweather") { TimeWeatherWidget() },
        LiveWidget("nowplaying") { NowPlayingWidget(onOpenPlayer = PlayerNav::open, hug = !LocalStrip.current.tickers) },
        LiveWidget("tickers") { TickersWidget() },
    )
}
