package com.mirdula.swipesort.data.media

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import com.mirdula.swipesort.data.db.PendingDao
import com.mirdula.swipesort.data.db.ReviewedDao
import com.mirdula.swipesort.domain.Album
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

/** Reads the gallery through MediaStore. Read-only: nothing here deletes or moves anything. */
class MediaRepository(
    private val context: Context,
    private val reviewedDao: ReviewedDao,
    private val pendingDao: PendingDao,
) : MediaSource {
    private val resolver get() = context.contentResolver

    private val filesUri: Uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)

    /**
     * All photos and videos the app is allowed to see, newest first,
     * without the ones already kept (reviewed) or waiting in the pending queue.
     * Loads metadata only.
     */
    override suspend fun loadUnreviewed(): List<MediaItem> = withContext(Dispatchers.IO) {
        val hidden = HashSet<Long>()
        hidden.addAll(reviewedDao.allIds())
        hidden.addAll(pendingDao.allIds())
        val all = queryAll()
        lastAll = all
        val result = if (hidden.isEmpty()) all else all.filter { it.id !in hidden }
        Log.d(TAG, "Gallery loaded: ${all.size} items, ${result.size} not reviewed yet")
        result
    }

    /** Result of the latest full gallery read (refreshed on every gallery change), reused for albums. */
    @Volatile
    private var lastAll: List<MediaItem>? = null

    override suspend fun loadAlbums(): List<Album> = withContext(Dispatchers.IO) {
        val all = lastAll ?: queryAll().also { lastAll = it }
        // Items are newest first, so the first one seen in a folder is its cover.
        val covers = LinkedHashMap<String, MediaItem>()
        val counts = HashMap<String, Int>()
        for (item in all) {
            val path = item.relativePath
            if (path.isBlank()) continue // files in the storage root are not in an album
            if (path !in covers) covers[path] = item
            counts[path] = (counts[path] ?: 0) + 1
        }
        covers.map { (path, cover) ->
            Album(
                name = cover.bucketName.ifEmpty { path.trimEnd('/').substringAfterLast('/') },
                relativePath = path,
                cover = cover,
                count = counts[path] ?: 0,
            )
        }
    }

    override suspend fun itemsById(ids: Collection<Long>): Map<Long, MediaItem> =
        withContext(Dispatchers.IO) {
            if (ids.isEmpty()) return@withContext emptyMap()
            val wanted = ids.toHashSet()
            val all = queryAll().also { lastAll = it }
            all.filter { it.id in wanted }.associateBy { it.id }
        }

    override suspend fun trashedIds(): Set<Long> = withContext(Dispatchers.IO) {
        val ids = HashSet<Long>()
        try {
            val args = Bundle().apply {
                putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
            }
            resolver.query(filesUri, arrayOf(MediaStore.Files.FileColumns._ID), args, null)?.use { c ->
                while (c.moveToNext()) ids += c.getLong(0)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not list the system trash", e)
        }
        ids
    }

    private fun queryAll(): List<MediaItem> {
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
            MediaStore.MediaColumns.DURATION,
            MediaStore.MediaColumns.BUCKET_ID,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
        )
        val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (?, ?)"
        val args = arrayOf(
            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
        )
        val sort = "${MediaStore.MediaColumns.DATE_ADDED} DESC"

        val items = ArrayList<MediaItem>()
        try {
            resolver.query(filesUri, projection, selection, args, sort)?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val typeCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val mimeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val takenCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
                val addedCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val widthCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
                val heightCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
                val durationCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
                val bucketIdCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
                val bucketNameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                val pathCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)

                items.ensureCapacity(c.count)
                while (c.moveToNext()) {
                    val id = c.getLong(idCol)
                    val isVideo =
                        c.getInt(typeCol) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                    val taken = if (c.isNull(takenCol)) 0L else c.getLong(takenCol)
                    // DATE_ADDED is in seconds, DATE_TAKEN in milliseconds.
                    val date = if (taken > 0L) taken else c.getLong(addedCol) * 1000L
                    items += MediaItem(
                        id = id,
                        isVideo = isVideo,
                        name = c.getString(nameCol).orEmpty(),
                        mime = c.getString(mimeCol).orEmpty(),
                        dateTaken = date,
                        size = c.getLong(sizeCol),
                        width = c.getInt(widthCol),
                        height = c.getInt(heightCol),
                        durationMs = if (c.isNull(durationCol)) 0L else c.getLong(durationCol),
                        bucketId = c.getLong(bucketIdCol),
                        bucketName = c.getString(bucketNameCol).orEmpty(),
                        relativePath = c.getString(pathCol).orEmpty(),
                    )
                }
            }
        } catch (e: SecurityException) {
            // Permission was taken away while we were reading.
            Log.w(TAG, "No permission to read the gallery", e)
            return emptyList()
        }
        // Newest first by "date taken" (with the "date added" fallback already applied).
        items.sortByDescending { it.dateTaken }
        return items
    }

    /**
     * Forgets kept/queued photos that no longer exist on the phone (deleted in another app).
     * Call only with FULL photo access: with limited access, photos the app cannot see
     * would wrongly look missing.
     */
    suspend fun pruneMissing() = withContext(Dispatchers.IO) {
        val existing = queryAll().mapTo(HashSet()) { it.id }
        if (existing.isEmpty()) return@withContext // storage not readable right now: do nothing
        val goneReviewed = reviewedDao.allIds().filter { it !in existing }
        val gonePending = pendingDao.allIds().filter { it !in existing }
        goneReviewed.chunked(500).forEach { reviewedDao.deleteIds(it) }
        gonePending.chunked(500).forEach { pendingDao.deleteIds(it) }
        if (goneReviewed.isNotEmpty() || gonePending.isNotEmpty()) {
            Log.d(TAG, "Pruned ${goneReviewed.size} reviewed and ${gonePending.size} pending entries")
        }
    }

    /** Emits every time the gallery changes outside the app (new photo, deleted in another app...). */
    override fun changes(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        resolver.registerContentObserver(filesUri, true, observer)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }.conflate()

    companion object {
        const val TAG = "SwipeSort"
    }
}
