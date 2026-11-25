package com.crushlauncher

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.crushlauncher.apps.AppEntry
import com.crushlauncher.apps.AppRepository
import com.crushlauncher.content.ContentRegistry
import com.crushlauncher.content.ContentRow
import com.crushlauncher.data.Prefs
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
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

    fun launch(app: AppEntry) = repo.launch(app)
}
