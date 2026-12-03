package com.crushlauncher.data

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.crushlauncher.apps.recordRecent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.IOException

@Serializable
data class AppRow(val id: String, val name: String, val packages: List<String>)

private const val RECENTS_CAP = 12

// A corrupt file (power cut) resets settings; without this every read throws and the home screen crash-loops.
private val Context.dataStore by preferencesDataStore("crush_prefs", ReplaceFileCorruptionHandler { emptyPreferences() })

class Prefs(context: Context) {
    private val store = context.applicationContext.dataStore
    // A disk read error reads as defaults: an exception here would crash-loop Home on every relaunch.
    private val data = store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }
    private val favoritesKey = stringPreferencesKey("favorites")
    private val hiddenKey = stringSetPreferencesKey("hidden")

    // Package names never contain newlines, so newline-joined keeps the order.
    val favorites: Flow<List<String>> =
        data.map { it[favoritesKey]?.lines()?.filter(String::isNotEmpty) ?: emptyList() }

    suspend fun setFavorites(list: List<String>) {
        store.edit { it[favoritesKey] = list.joinToString("\n") }
    }

    val hidden: Flow<Set<String>> = data.map { it[hiddenKey] ?: emptySet() }

    suspend fun setHidden(set: Set<String>) {
        store.edit { it[hiddenKey] = set }
    }

    fun string(key: String, default: String): Flow<String> =
        data.map { it[stringPreferencesKey(key)] ?: default }

    suspend fun setString(key: String, value: String) {
        store.edit { it[stringPreferencesKey(key)] = value }
    }

    private val rowsKey = stringPreferencesKey("apps.rows")
    private val recentsKey = stringPreferencesKey("apps.recents")

    // A corrupt blob reads as "no rows" rather than crashing the launcher.
    val appRows: Flow<List<AppRow>> = data.map {
        it[rowsKey]?.let { j -> runCatching { Json.decodeFromString(ListSerializer(AppRow.serializer()), j) }.getOrNull() }
            ?: emptyList()
    }

    suspend fun setAppRows(rows: List<AppRow>) {
        store.edit { it[rowsKey] = Json.encodeToString(ListSerializer(AppRow.serializer()), rows) }
    }

    val recents: Flow<List<String>> =
        data.map { it[recentsKey]?.lines()?.filter(String::isNotEmpty) ?: emptyList() }

    suspend fun recordLaunch(packageName: String) {
        store.edit {
            val old = it[recentsKey]?.lines()?.filter(String::isNotEmpty) ?: emptyList()
            it[recentsKey] = recordRecent(old, packageName, RECENTS_CAP).joinToString("\n")
        }
    }
}
