package com.mirdula.swipesort.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/** A photo the user chose to KEEP. It is never shown again unless "Reset reviewed photos" is used. */
@Entity(tableName = "reviewed")
data class ReviewedItem(
    @PrimaryKey val mediaId: Long,
    val reviewedAt: Long,
)

/** A queued DELETE or MOVE. Nothing happens to the photo until the user applies it on the Review screen. */
@Entity(tableName = "pending")
data class PendingAction(
    @PrimaryKey val mediaId: Long,
    /** "DELETE" or "MOVE" */
    val action: String,
    val targetAlbumName: String?,
    val targetRelativePath: String?,
    val sizeBytes: Long,
    val queuedAt: Long,
)

/** An album name the user created that has no photos in it yet (Android has no empty gallery folders). */
@Entity(tableName = "created_album")
data class CreatedAlbum(
    @PrimaryKey val name: String,
    val createdAt: Long,
)
