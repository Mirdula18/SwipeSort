package com.mirdula.swipesort.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ReviewedItem::class, PendingAction::class, CreatedAlbum::class],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun reviewedDao(): ReviewedDao
    abstract fun pendingDao(): PendingDao
    abstract fun createdAlbumDao(): CreatedAlbumDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "swipesort.db").build()
    }
}
