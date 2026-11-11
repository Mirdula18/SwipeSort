package com.mirdula.swipesort.di

import android.content.Context
import com.mirdula.swipesort.data.db.AppDatabase
import com.mirdula.swipesort.data.media.MediaRepository
import com.mirdula.swipesort.data.prefs.SettingsStore

/** Manual dependency injection: one place that builds the app's shared objects. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase by lazy { AppDatabase.build(appContext) }
    val settingsStore: SettingsStore by lazy { SettingsStore(appContext) }
    val mediaRepository: MediaRepository by lazy {
        MediaRepository(appContext, database.reviewedDao(), database.pendingDao())
    }
}
