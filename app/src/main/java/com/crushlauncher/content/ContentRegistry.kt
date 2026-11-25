package com.crushlauncher.content

import android.content.Context
import com.crushlauncher.content.tvprovider.TvProviderSource

object ContentRegistry {
    private var tv: TvProviderSource? = null

    /** One shared instance, so refresh() and hideItem() act on the source that feeds the rows. */
    @Synchronized
    fun tv(context: Context): TvProviderSource = tv ?: TvProviderSource(context.applicationContext).also { tv = it }

    fun sources(context: Context): List<ContentSource> = listOf(tv(context))
}
