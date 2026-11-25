package com.crushlauncher.dream

import androidx.compose.runtime.Composable
import com.crushlauncher.dream.savers.DriftingClock
import com.crushlauncher.dream.savers.NowPlayingSaver

// To add a screensaver: copy dream/savers/DriftingClock.kt to a new file in dream/savers/,
// rename the composable and change its content, then add one Screensaver(...) line to `all`
// below. It then shows up in Settings and can be picked as the active one. Keep ids stable.
data class Screensaver(val id: String, val name: String, val content: @Composable () -> Unit)

object Screensavers {
    val all: List<Screensaver> = listOf(
        Screensaver("drifting-clock", "Drifting clock") { DriftingClock() },
        Screensaver("now-playing", "Now Playing") { NowPlayingSaver() },
    )

    fun byId(id: String): Screensaver = all.firstOrNull { it.id == id } ?: all.first()
}
