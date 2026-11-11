package com.mirdula.swipesort.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface ReviewedDao {
    @Query("SELECT mediaId FROM reviewed")
    suspend fun allIds(): List<Long>

    @Query("SELECT COUNT(*) FROM reviewed")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: ReviewedItem)

    @Query("DELETE FROM reviewed WHERE mediaId = :mediaId")
    suspend fun delete(mediaId: Long)

    /** Keep the list under ~900 ids per call (SQLite limit). */
    @Query("DELETE FROM reviewed WHERE mediaId IN (:mediaIds)")
    suspend fun deleteIds(mediaIds: List<Long>)

    @Query("DELETE FROM reviewed")
    suspend fun clear()
}
