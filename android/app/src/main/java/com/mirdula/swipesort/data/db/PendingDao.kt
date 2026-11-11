package com.mirdula.swipesort.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PendingDao {
    @Query("SELECT mediaId FROM pending")
    suspend fun allIds(): List<Long>

    @Query("SELECT * FROM pending ORDER BY queuedAt")
    suspend fun all(): List<PendingAction>

    @Query("SELECT COUNT(*) FROM pending")
    fun count(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(action: PendingAction)

    @Query("DELETE FROM pending WHERE mediaId = :mediaId")
    suspend fun delete(mediaId: Long)
}
