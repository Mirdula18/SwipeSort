package com.mirdula.swipesort.data.media

import com.mirdula.swipesort.domain.Album
import kotlinx.coroutines.flow.Flow

/** What the swipe screen needs from the gallery. [MediaRepository] is the real one; tests use a fake. */
interface MediaSource {
    /** Photos/videos not yet kept and not waiting in the pending queue, newest first. */
    suspend fun loadUnreviewed(): List<MediaItem>

    /** The albums (folders) that currently contain photos or videos, with count and newest item. */
    suspend fun loadAlbums(): List<Album>

    /** Looks up photos by id (ids that no longer exist are simply missing from the result). */
    suspend fun itemsById(ids: Collection<Long>): Map<Long, MediaItem>

    /** Ids of everything currently in the Android system trash that the app can see. */
    suspend fun trashedIds(): Set<Long>

    /** Emits when the gallery changes outside the app. */
    fun changes(): Flow<Unit>
}
