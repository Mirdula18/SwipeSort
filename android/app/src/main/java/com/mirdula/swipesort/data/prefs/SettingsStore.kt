package com.mirdula.swipesort.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Small key-value storage for settings and stats (more keys are added in later milestones). */
class SettingsStore(private val context: Context) {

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

    private companion object {
        val PERMISSION_ASKED = booleanPreferencesKey("permission_asked")
        val HAPTICS = booleanPreferencesKey("haptics")
    }
}
