package com.crushlauncher.ui.home

import androidx.compose.ui.input.key.Key

/** Quiet time on the remote, with focus in the channel, before its overlay fades away. */
internal const val IDLE_FADE_MS = 7_000L
internal const val APPS_IDLE_MS = 15_000L

/** Keep a held wake key, including its release, away from the tile underneath. */
internal class AppsWakeKey {
    private var held: Key? = null
    fun consume(key: Key, down: Boolean, asleep: Boolean): Boolean {
        if (down && asleep && wakeSwallows(key)) held = key
        if (key != held) return false
        if (!down) held = null
        return true
    }
}

/** The overlay fades once focus is in the channel and no key came for [IDLE_FADE_MS]. */
internal fun shouldFade(hasFocus: Boolean, quietMs: Long) = hasFocus && quietMs >= IDLE_FADE_MS

/** While asleep (faded), the first D-pad or OK key only wakes: it is consumed. BACK and the media keys act at once. */
internal fun wakeSwallows(key: Key) = when (key) {
    Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight, Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> true
    else -> false
}
