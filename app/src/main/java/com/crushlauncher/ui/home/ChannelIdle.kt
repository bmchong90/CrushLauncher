package com.crushlauncher.ui.home

/** Quiet time on the remote, with focus in the channel, before its overlay fades away. */
internal const val IDLE_FADE_MS = 60_000L

/** The overlay fades once focus is in the channel and no key came for [IDLE_FADE_MS]. */
internal fun shouldFade(hasFocus: Boolean, quietMs: Long) = hasFocus && quietMs >= IDLE_FADE_MS

/** While faded, the first key only wakes the overlay: it is consumed, so it does not also switch the wallpaper or move focus. */
internal fun wakeConsumesKey(faded: Boolean) = faded
