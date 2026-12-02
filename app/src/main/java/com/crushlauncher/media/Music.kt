package com.crushlauncher.media

import android.content.Context
import androidx.compose.ui.graphics.Color
import com.crushlauncher.data.Prefs
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class MusicSource(val key: String) { Off(""), Spotify("spotify"), Device("device") }

private const val K_SOURCE = "music.source"
private const val ABSENT = "-"

/** The saved choice; with none saved yet, an already linked Spotify keeps working, otherwise any app on the TV. */
internal fun sourceOf(pref: String, spotifyLinked: Boolean): MusicSource =
    if (pref == ABSENT) (if (spotifyLinked) MusicSource.Spotify else MusicSource.Device)
    else MusicSource.entries.firstOrNull { it.key == pref } ?: MusicSource.Off

/** What the UI reads and controls; it forwards to the chosen source. */
@OptIn(ExperimentalCoroutinesApi::class)
object Music {
    private val _source = MutableStateFlow(MusicSource.Off)
    val source: StateFlow<MusicSource> = _source

    private fun <T> pick(spotify: Flow<T>, device: Flow<T>, off: T): StateFlow<T> =
        _source.flatMapLatest { when (it) { MusicSource.Spotify -> spotify; MusicSource.Device -> device; MusicSource.Off -> flowOf(off) } }
            .stateIn(musicScope, SharingStarted.Eagerly, off)

    val nowPlaying: StateFlow<NowPlayingState?> = pick(Spotify.nowPlaying, DeviceMedia.nowPlaying, null)
    /** Spotify linked, or notification access granted; false when no source is chosen. */
    val ready: StateFlow<Boolean> = pick(Spotify.link.map { it != Link.NotLinked }, DeviceMedia.ready, false)
    val palette: StateFlow<List<Color>> = pick(Spotify.palette, DeviceMedia.palette, Spotify.palette.value)

    private val resolved = MutableStateFlow(false) // the saved choice has been read; _source starts at Off so it can't say so
    /** The source is known and, for the device, has polled once: Home's start curtain can stop waiting on music. */
    val settled: StateFlow<Boolean> = combine(resolved, _source, DeviceMedia.polled) { r, s, polled -> r && (s != MusicSource.Device || polled) }
        .stateIn(musicScope, SharingStarted.Eagerly, false)

    private var prefs: Prefs? = null

    /** Call before the first [lease]; safe to repeat. */
    @Synchronized fun init(context: Context) {
        if (prefs != null) return
        Spotify.init(context)
        DeviceMedia.init(context)
        val p = Prefs(context.applicationContext).also { prefs = it }
        musicScope.launch {
            combine(p.string(K_SOURCE, ABSENT), p.string(Spotify.K_CLIENT_ID, ""), p.string(Spotify.K_REFRESH, "")) { s, id, r ->
                sourceOf(s, id.isNotBlank() && r.isNotBlank())
            }.distinctUntilChanged().collect { _source.value = it; resolved.value = true }
        }
    }

    fun setSource(s: MusicSource) { prefs?.let { p -> musicScope.launch { p.setString(K_SOURCE, s.key) } } }

    /** Holds the chosen source's own lease, following the choice. */
    internal val lease = Lease {
        _source.collectLatest { s ->
            val l = when (s) { MusicSource.Spotify -> Spotify.lease; MusicSource.Device -> DeviceMedia.lease; MusicSource.Off -> null }
            l?.acquire()
            try { awaitCancellation() } finally { l?.release() }
        }
    }

    fun toggle() { when (_source.value) { MusicSource.Spotify -> Spotify.toggle(); MusicSource.Device -> DeviceMedia.toggle(); MusicSource.Off -> Unit } }
    fun next() { when (_source.value) { MusicSource.Spotify -> Spotify.next(); MusicSource.Device -> DeviceMedia.next(); MusicSource.Off -> Unit } }
    fun previous() { when (_source.value) { MusicSource.Spotify -> Spotify.previous(); MusicSource.Device -> DeviceMedia.previous(); MusicSource.Off -> Unit } }
}
