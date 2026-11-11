package com.mirdula.swipesort.data.media

import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Which Android confirmation dialog is needed. */
enum class ConfirmKind {
    /** Permission to modify (move) the listed photos. */
    WRITE,

    /** Move the listed photos to the system trash. */
    TRASH,

    /** Delete the listed photos permanently. */
    DELETE,

    /** Take the listed photos back out of the system trash. */
    RESTORE,
}

/**
 * "Please show Android's own confirmation dialog for these photos."
 * Created by a ViewModel, shown by the screen, answered with OK / cancelled.
 */
data class ConfirmRequest(
    val token: Int,
    val kind: ConfirmKind,
    val items: List<MediaItem>,
)

data class MoveOutcome(
    val success: Boolean,
    /** Folder the photo ended up in (may differ from the requested one, see [MediaActions.move]). */
    val usedPath: String? = null,
    val error: String? = null,
)

/** Moves one photo to another album folder. Only works after the user granted the WRITE request. */
interface MediaMover {
    suspend fun move(item: MediaItem, targetRelativePath: String): MoveOutcome
}

/**
 * The only place that changes the user's photos.
 *
 * Everything goes through MediaStore and Android's own confirmation dialogs
 * (createWriteRequest / createTrashRequest / createDeleteRequest). No File APIs, no raw paths.
 */
class MediaActions(context: Context) : MediaMover {

    private val resolver = context.applicationContext.contentResolver

    /**
     * Builds the system dialog for [request]. If the user gave SwipeSort the optional
     * "Media management" access, Android confirms these requests without showing a dialog.
     */
    fun intentSender(request: ConfirmRequest): IntentSender {
        val uris = request.items.map { it.uri }
        val pendingIntent = when (request.kind) {
            ConfirmKind.WRITE -> MediaStore.createWriteRequest(resolver, uris)
            ConfirmKind.TRASH -> MediaStore.createTrashRequest(resolver, uris, true)
            ConfirmKind.RESTORE -> MediaStore.createTrashRequest(resolver, uris, false)
            ConfirmKind.DELETE -> MediaStore.createDeleteRequest(resolver, uris)
        }
        return pendingIntent.intentSender
    }

    /**
     * Moves [item] into the folder [targetRelativePath] by changing its RELATIVE_PATH.
     * If MediaStore does not allow that folder for this kind of file, the same album name is
     * tried under DCIM/, and for videos under Movies/.
     */
    override suspend fun move(item: MediaItem, targetRelativePath: String): MoveOutcome =
        withContext(Dispatchers.IO) {
            val target = if (targetRelativePath.endsWith("/")) targetRelativePath else "$targetRelativePath/"
            if (item.relativePath == target) return@withContext MoveOutcome(true, target)

            val albumName = target.trimEnd('/').substringAfterLast('/')
            val candidates = buildList {
                add(target)
                add("DCIM/$albumName/")
                if (item.isVideo) add("Movies/$albumName/")
            }.distinct()

            var lastError: String? = null
            for (path in candidates) {
                try {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.RELATIVE_PATH, path)
                    }
                    val rows = resolver.update(item.uri, values, null, null)
                    if (rows > 0) {
                        Log.d(TAG, "Moved ${item.name} -> $path")
                        return@withContext MoveOutcome(true, path)
                    }
                    lastError = "Android did not move the file"
                    break
                } catch (e: IllegalArgumentException) {
                    // This folder is not allowed for this kind of file: try the next one.
                    Log.w(TAG, "Move of ${item.name} to $path rejected: ${e.message}")
                    lastError = e.message
                } catch (e: Exception) {
                    Log.w(TAG, "Move of ${item.name} to $path failed", e)
                    lastError = e.message ?: e.javaClass.simpleName
                    break
                }
            }
            MoveOutcome(false, error = lastError)
        }

    private companion object {
        const val TAG = "SwipeSort"
    }
}
