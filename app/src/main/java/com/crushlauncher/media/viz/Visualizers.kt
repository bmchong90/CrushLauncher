package com.crushlauncher.media.viz

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.crushlauncher.media.AudioLevels
import com.crushlauncher.media.Visualizer

/**
 * A visualizer is one file: copy media/viz/Magazine.kt, change the content, add one line to [all]. Keep ids stable (they
 * are saved). [content] fills its modifier and draws only; [levels] is read in draw lambdas, never in composition.
 * The music channel uses this now; screensavers can reuse it later.
 */
/** A wallpaper rebuilt within this long (opening or closing full screen rebuilds it) picks up where the last one was. */
internal const val RESUME_MS = 10_000L

class Viz(val id: String, val name: String, val content: @Composable (levels: () -> AudioLevels, palette: List<Color>, modifier: Modifier) -> Unit)

object Visualizers {
    val all: List<Viz> = listOf(
        Viz("magazine", "Drift Mag Archive") { l, p, m -> MagazineViz(l, p, m) },
        Viz("drive", "City drive") { _, _, m -> VideoWallViz(m) },
        Viz("walks", "Night walks") { _, _, m -> YouTubeWallViz(WalkVideos, m) },
        Viz("celsius", "Ryan Celsius") { _, _, m -> YouTubeWallViz(CelsiusVideos, m) },
        Viz("aurora", "Aurora") { l, p, m -> Visualizer(m.fillMaxSize(), l, p) },
    )

    fun byId(id: String): Viz = all.firstOrNull { it.id == id } ?: all.first()
    /** The visualizer [d] steps from [id], wrapping. */
    fun step(id: String, d: Int): Viz = all[(all.indexOfFirst { it.id == id }.coerceAtLeast(0) + d + all.size) % all.size]
}
