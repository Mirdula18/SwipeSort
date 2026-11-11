package com.mirdula.swipesort.debug

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.media.ExifInterface
import android.provider.MediaStore
import android.util.Log
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * DEBUG BUILDS ONLY (this file lives in src/debug; release builds get the empty twin in src/release).
 * Creates coloured, numbered test pictures in Pictures/SwipeSortTest/ so the app can be tried
 * without touching real photos. It only ADDS new files; it never changes or deletes anything.
 */
object SeedTestPhotos {

    val available: Boolean get() = true

    private const val TAG = "SwipeSort"
    private const val FOLDER = "Pictures/SwipeSortTest/"
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** @return how many pictures were added. */
    // The platform ExifInterface is enough here (debug-only, JPEG we just wrote) and avoids an extra library.
    @SuppressLint("ExifInterface")
    suspend fun seed(context: Context, count: Int): Int = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val now = System.currentTimeMillis()
        val batch = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(now))
        val dateLabel = SimpleDateFormat("d MMM yyyy", Locale.getDefault())
        val exifFormat = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US)
        var added = 0

        for (i in 1..count) {
            // Spread the dates over the past months so sorting and date filters can be tested.
            val taken = now - i * 5 * DAY_MS
            val landscape = i % 3 == 0
            val bitmap = draw(i, dateLabel.format(Date(taken)), landscape)
            try {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, "SwipeSortTest_${batch}_%02d.jpg".format(i))
                    put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, FOLDER)
                    put(MediaStore.MediaColumns.DATE_TAKEN, taken)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = resolver.insert(collection, values)
                if (uri == null) {
                    Log.w(TAG, "Seed: could not create test photo $i")
                    continue
                }
                val written = resolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                } ?: false
                // Write the date into the picture itself (EXIF); the gallery reads it from there.
                if (written) {
                    resolver.openFileDescriptor(uri, "rw")?.use { fd ->
                        ExifInterface(fd.fileDescriptor).apply {
                            val stamp = exifFormat.format(Date(taken))
                            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, stamp)
                            setAttribute(ExifInterface.TAG_DATETIME, stamp)
                            saveAttributes()
                        }
                    }
                }
                resolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                    null,
                    null,
                )
                if (written) added++
            } catch (e: Exception) {
                Log.w(TAG, "Seed: failed on test photo $i", e)
            } finally {
                bitmap.recycle()
            }
        }
        Log.d(TAG, "Seed: added $added test photos to $FOLDER")
        added
    }

    private fun draw(number: Int, date: String, landscape: Boolean): Bitmap {
        val w = if (landscape) 1440 else 1080
        val h = if (landscape) 1080 else 1440
        val bitmap = createBitmap(w, h)
        val canvas = Canvas(bitmap)
        val hue = (number * 47) % 360
        canvas.drawColor(Color.HSVToColor(floatArrayOf(hue.toFloat(), 0.65f, 0.80f)))

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
        paint.textSize = 520f
        canvas.drawText(number.toString(), w / 2f, h / 2f + 150f, paint)
        paint.textSize = 72f
        canvas.drawText(date, w / 2f, h - 170f, paint)
        paint.textSize = 48f
        canvas.drawText("SwipeSort test photo", w / 2f, h - 90f, paint)
        return bitmap
    }
}
