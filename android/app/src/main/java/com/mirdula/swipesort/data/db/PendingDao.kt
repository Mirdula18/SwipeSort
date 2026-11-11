package com.mirdula.swipesort.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface PendingDao {
    @Query("SELECT mediaId FROM pending")
    suspend fun allIds(): List<Long>

    @Query("SELECT * FROM pending ORDER BY queuedAt")
    suspend fun all(): List<PendingAction>

    @Query("SELECT COUNT(*) FROM pending")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(action: PendingAction)

    @Query("DELETE FROM pending WHERE mediaId = :mediaId")
    suspend fun delete(mediaId: Long)

    /** Keep the list under ~900 ids per call (SQLite limit). */
    @Query("DELETE FROM pending WHERE mediaId IN (:mediaIds)")
    suspend fun deleteIds(mediaIds: List<Long>)
}
