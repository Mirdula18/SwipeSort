package com.mirdula.swipesort.debug

import android.content.Context

/** Release builds: test-photo seeding does not exist. The real one is in src/debug. */
@Suppress("UNUSED_PARAMETER", "RedundantSuspendModifier")
object SeedTestPhotos {
    val available: Boolean get() = false

    suspend fun seed(context: Context, count: Int): Int = 0
}
