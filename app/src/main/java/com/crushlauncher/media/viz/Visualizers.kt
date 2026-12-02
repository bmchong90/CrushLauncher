package com.crushlauncher.media.viz

import android.os.SystemClock
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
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

/** [shuffles]: a video or magazine wallpaper that "All Wallpapers" may pick. */
class Viz(val id: String, val name: String, val tube: Boolean = false, val shuffles: Boolean = false, val content: @Composable (levels: () -> AudioLevels, palette: List<Color>, modifier: Modifier) -> Unit)

object Visualizers {
    val all: List<Viz> = listOf(
        Viz("all", "All Wallpapers") { l, p, m -> AllWallpapersViz(l, p, m) },
        Viz("magazine", "Drift Mag Archive", shuffles = true) { l, p, m -> MagazineViz(l, p, m) },
        Viz("drive", "City drive", shuffles = true) { _, _, m -> VideoWallViz(m) },
        Viz("walks", "Rambalac", tube = true, shuffles = true) { _, _, m -> YouTubeWallViz(WalkVideos, m) },
        Viz("celsius", "Ryan Celsius", tube = true, shuffles = true) { _, _, m -> YouTubeWallViz(CelsiusVideos, m) },
        Viz("cinematic", "Retro Footage", tube = true, shuffles = true) { _, _, m -> YouTubeWallViz(CinematicVideos, m) },
        Viz("promo", "Retro Television Demo Videos", tube = true, shuffles = true) { _, _, m -> YouTubeWallViz(PromoVideos, m) },
        Viz("tuner", "Retro Tuner Scene", tube = true, shuffles = true) { _, _, m -> YouTubeWallViz(TunerVideos, m) },
        Viz("aurora", "Aurora") { l, p, m -> Visualizer(m.fillMaxSize(), l, p) },
    )

    fun byId(id: String): Viz = all.firstOrNull { it.id == id } ?: all.first { it.id == "magazine" } // the default for an unknown saved id
    /** The visualizer [d] steps from [id], wrapping. */
    fun step(id: String, d: Int): Viz = all[(all.indexOfFirst { it.id == id }.coerceAtLeast(0) + d + all.size) % all.size]
}

/** The member "All Wallpapers" is showing now; the channel's buttons and details follow it. Not saved: random each time. */
object AllShuffle {
    val current = mutableStateOf<String?>(null)
    internal var leftAt = 0L
    private const val SWITCH_EVERY_MS = 25 * 60_000L

    /** Another member, never the same one twice in a row when there is a choice. */
    fun pick() {
        val members = Visualizers.all.filter { it.shuffles }
        current.value = members.filter { it.id != current.value }.ifEmpty { members }.random().id
    }

    @Composable
    internal fun Run() {
        // Rebuilt within RESUME_MS (full screen opening) keeps the member, as the video walls resume.
        remember { if (current.value == null || SystemClock.elapsedRealtime() - leftAt > RESUME_MS) pick() }
        DisposableEffect(Unit) { onDispose { leftAt = SystemClock.elapsedRealtime() } }
        LaunchedEffect(Unit) { while (true) { delay(SWITCH_EVERY_MS); pick() } }
    }
}

@Composable
private fun AllWallpapersViz(levels: () -> AudioLevels, palette: List<Color>, modifier: Modifier) {
    AllShuffle.Run()
    Crossfade(AllShuffle.current.value, modifier, animationSpec = tween(600), label = "all-member") { id ->
        if (id != null) Visualizers.byId(id).content(levels, palette, Modifier.fillMaxSize())
    }
}
