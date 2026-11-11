package com.mirdula.swipesort.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** The last few albums the user moved photos to (shown as "Recent" chips in the album picker). */
interface RecentAlbums {
    /** Album folder paths, most recently used first. */
    suspend fun recentAlbumPaths(): List<String>

    suspend fun addRecentAlbumPath(relativePath: String)

    companion object {
        const val MAX = 3

        /** Puts [path] first, removes its older duplicate, keeps at most [MAX]. */
        fun updated(current: List<String>, path: String): List<String> =
            (listOf(path) + current.filter { it != path }).take(MAX)
    }
}

/** Small key-value storage for settings and stats (more keys are added in later milestones). */
class SettingsStore(private val context: Context) : RecentAlbums {

    /** True once the system permission dialog has been shown at least once. */
    val permissionAsked: Flow<Boolean> =
        context.dataStore.data.map { it[PERMISSION_ASKED] ?: false }

    suspend fun setPermissionAsked() {
        context.dataStore.edit { it[PERMISSION_ASKED] = true }
    }

    val hapticsEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[HAPTICS] ?: true }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[HAPTICS] = enabled }
    }

    /** False (default) = move to the system trash. True = delete permanently. Switch arrives in M5. */
    val deletePermanently: Flow<Boolean> =
        context.dataStore.data.map { it[DELETE_PERMANENTLY] ?: false }

    suspend fun setDeletePermanently(enabled: Boolean) {
        context.dataStore.edit { it[DELETE_PERMANENTLY] = enabled }
    }

    override suspend fun recentAlbumPaths(): List<String> =
        decode(context.dataStore.data.first()[RECENT_ALBUMS])

    override suspend fun addRecentAlbumPath(relativePath: String) {
        context.dataStore.edit {
            it[RECENT_ALBUMS] =
                RecentAlbums.updated(decode(it[RECENT_ALBUMS]), relativePath).joinToString("\n")
        }
    }

    private fun decode(stored: String?): List<String> =
        stored?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

    private companion object {
        val PERMISSION_ASKED = booleanPreferencesKey("permission_asked")
        val HAPTICS = booleanPreferencesKey("haptics")
        val DELETE_PERMANENTLY = booleanPreferencesKey("delete_permanently")
        val RECENT_ALBUMS = stringPreferencesKey("recent_albums")
    }
}
