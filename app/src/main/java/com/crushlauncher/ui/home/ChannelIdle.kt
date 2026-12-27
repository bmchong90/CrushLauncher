package com.crushlauncher.ui.home

import androidx.compose.ui.input.key.Key

/** Quiet time on the remote, with focus in the channel, before its overlay fades away. */
internal const val IDLE_FADE_MS = 7_000L

/** The overlay fades once focus is in the channel and no key came for [IDLE_FADE_MS]. */
internal fun shouldFade(hasFocus: Boolean, quietMs: Long) = hasFocus && quietMs >= IDLE_FADE_MS

/** Sleepy mode: "off" or the minutes without a key, at the top of Home, before the apps and the news fade away. */
internal const val SLEEP_PREF = "home.sleep"
internal const val SLEEP_OUT_MS = 1_800
internal const val SLEEP_IN_MS = 260

/** The quiet time for a stored [SLEEP_PREF] value; null when sleepy mode is off. */
internal fun sleepAfterMs(pref: String): Long? = pref.toLongOrNull()?.takeIf { it in 1..60 }?.times(60_000L)

/** While asleep (faded), the first D-pad or OK key only wakes: it is consumed. BACK and the media keys act at once. */
internal fun wakeSwallows(key: Key) = when (key) {
    Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight, Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> true
    else -> false
}
