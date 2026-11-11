package com.mirdula.swipesort.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface CreatedAlbumDao {
    @Query("SELECT * FROM created_album ORDER BY name")
    suspend fun all(): List<CreatedAlbum>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(album: CreatedAlbum)

    @Query("DELETE FROM created_album WHERE name = :name")
    suspend fun delete(name: String)
}
