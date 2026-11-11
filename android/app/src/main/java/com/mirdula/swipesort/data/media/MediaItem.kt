package com.mirdula.swipesort.data.media

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore

/** One photo or video from the phone's gallery. Metadata only - the image itself is loaded lazily. */
data class MediaItem(
    val id: Long,
    val isVideo: Boolean,
    val name: String,
    val mime: String,
    /** Milliseconds since 1970. Falls back to the date the file was added when "date taken" is missing. */
    val dateTaken: Long,
    val size: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val bucketId: Long,
    val bucketName: String,
    val relativePath: String,
) {
    /** content:// address of this item (built on demand so the class stays plain data). */
    val uri: Uri
        get() = ContentUris.withAppendedId(
            if (isVideo) {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            },
            id,
        )
}
