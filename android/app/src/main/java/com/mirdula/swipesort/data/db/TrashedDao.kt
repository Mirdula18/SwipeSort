package com.mirdula.swipesort.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface TrashedDao {
    @Query("SELECT * FROM trashed ORDER BY trashedAt DESC, mediaId DESC")
    suspend fun all(): List<TrashedItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<TrashedItem>)

    /** Keep the list under ~900 ids per call (SQLite limit). */
    @Query("DELETE FROM trashed WHERE mediaId IN (:mediaIds)")
    suspend fun deleteIds(mediaIds: List<Long>)

    @Query("DELETE FROM trashed WHERE trashedAt < :time")
    suspend fun deleteOlderThan(time: Long)
}
