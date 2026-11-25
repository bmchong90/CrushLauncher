package com.crushlauncher.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore("crush_prefs")

class Prefs(context: Context) {
    private val store = context.applicationContext.dataStore
    private val favoritesKey = stringPreferencesKey("favorites")
    private val hiddenKey = stringSetPreferencesKey("hidden")

    // Package names never contain newlines, so newline-joined keeps the order.
    val favorites: Flow<List<String>> =
        store.data.map { it[favoritesKey]?.lines()?.filter(String::isNotEmpty) ?: emptyList() }

    suspend fun setFavorites(list: List<String>) {
        store.edit { it[favoritesKey] = list.joinToString("\n") }
    }

    val hidden: Flow<Set<String>> = store.data.map { it[hiddenKey] ?: emptySet() }

    suspend fun setHidden(set: Set<String>) {
        store.edit { it[hiddenKey] = set }
    }

    fun string(key: String, default: String): Flow<String> =
        store.data.map { it[stringPreferencesKey(key)] ?: default }

    suspend fun setString(key: String, value: String) {
        store.edit { it[stringPreferencesKey(key)] = value }
    }
}
