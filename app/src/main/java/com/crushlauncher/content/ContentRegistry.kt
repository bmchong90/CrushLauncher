package com.crushlauncher.content

import android.content.Context
import com.crushlauncher.BuildConfig

object ContentRegistry {
    /** Later agents add real sources here. */
    fun sources(context: Context): List<ContentSource> =
        if (BuildConfig.DEBUG) listOf(SampleContentSource()) else emptyList()
}
