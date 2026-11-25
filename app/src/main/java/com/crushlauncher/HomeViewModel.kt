package com.crushlauncher

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.crushlauncher.apps.AppEntry
import com.crushlauncher.apps.AppRepository
import com.crushlauncher.content.ContentRegistry
import com.crushlauncher.content.ContentRow
import com.crushlauncher.data.AppRow
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.settings.DefaultWallpaper
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.stateIn

class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = AppRepository(app)
    val prefs = Prefs(app)

    /** Installed apps minus hidden ones. */
    val apps: StateFlow<List<AppEntry>> = combine(repo.apps, prefs.hidden) { apps, hidden ->
        apps.filter { it.packageName !in hidden }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val favorites: StateFlow<List<String>> =
        prefs.favorites.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val rows: StateFlow<List<ContentRow>> =
        combine(ContentRegistry.sources(app).map { it.rows() }) { it.toList().flatten() }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Every installed app, hidden ones included (for Manage apps). */
    val allApps: StateFlow<List<AppEntry>> = repo.apps

    val recents: StateFlow<List<String>> = prefs.recents.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val appRows: StateFlow<List<AppRow>> = prefs.appRows.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val showRecents: StateFlow<Boolean> = flag("home.showRecents")
    val showLiveStrip: StateFlow<Boolean> = flag("home.showLiveStrip")
    val wallpaper: StateFlow<String> =
        prefs.string("wallpaper.value", DefaultWallpaper).stateIn(viewModelScope, SharingStarted.Eagerly, DefaultWallpaper)

    val tv = ContentRegistry.tv(app)

    private fun flag(key: String) =
        prefs.string(key, "true").map { it == "true" }.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun launch(app: AppEntry) {
        repo.launch(app)
        viewModelScope.launch { prefs.recordLaunch(app.packageName) }
    }

    override fun onCleared() = repo.close()

    fun hideItem(id: String) {
        viewModelScope.launch { tv.hideItem(id) }
    }
}
