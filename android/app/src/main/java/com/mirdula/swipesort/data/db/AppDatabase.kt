package com.mirdula.swipesort.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ReviewedItem::class, PendingAction::class, CreatedAlbum::class, TrashedItem::class],
    version = 2,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun reviewedDao(): ReviewedDao
    abstract fun pendingDao(): PendingDao
    abstract fun createdAlbumDao(): CreatedAlbumDao
    abstract fun trashedDao(): TrashedDao

    companion object {
        /** v2 (M4): adds the "trashed" table. Existing kept/queued photos are untouched. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `trashed` (" +
                        "`mediaId` INTEGER NOT NULL, " +
                        "`isVideo` INTEGER NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`sizeBytes` INTEGER NOT NULL, " +
                        "`trashedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`mediaId`))",
                )
            }
        }

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "swipesort.db")
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
