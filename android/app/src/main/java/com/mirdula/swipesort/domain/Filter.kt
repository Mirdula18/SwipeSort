package com.mirdula.swipesort.domain

import com.mirdula.swipesort.data.media.MediaItem
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

enum class MediaType { BOTH, PHOTOS, VIDEOS }

enum class SortOrder { NEWEST, OLDEST, RANDOM, LARGEST }

/** What the swipe stack shows and in which order. */
data class Filter(
    val type: MediaType = MediaType.BOTH,
    val order: SortOrder = SortOrder.NEWEST,
    /** Folder path of one album, or null for all albums. */
    val albumPath: String? = null,
    /** Display name for [albumPath] (only for showing). */
    val albumName: String? = null,
    /** Only this month, or null for any date. Picked from the timeline. */
    val month: YearMonth? = null,
) {
    /** True when something other than the defaults is selected. */
    val isActive: Boolean
        get() = type != MediaType.BOTH || order != SortOrder.NEWEST || albumPath != null || month != null
}

/** One month in the timeline, with a few photos to preview. */
data class MonthGroup(
    val month: YearMonth,
    val count: Int,
    val videoCount: Int,
    val bytes: Long,
    /** The newest few items of the month. */
    val previews: List<MediaItem>,
)

object MediaFilter {

    fun monthOf(item: MediaItem, zone: ZoneId): YearMonth =
        YearMonth.from(Instant.ofEpochMilli(item.dateTaken).atZone(zone))

    private fun matchesTypeAndAlbum(item: MediaItem, filter: Filter): Boolean = when {
        filter.type == MediaType.PHOTOS && item.isVideo -> false
        filter.type == MediaType.VIDEOS && !item.isVideo -> false
        filter.albumPath != null && item.relativePath != filter.albumPath -> false
        else -> true
    }

    /**
     * Applies [filter] to [items].
     * @param seed keeps the Random order the same for the whole session.
     */
    fun apply(items: List<MediaItem>, filter: Filter, seed: Long, zone: ZoneId): List<MediaItem> {
        val matching = items.filter { item ->
            matchesTypeAndAlbum(item, filter) &&
                (filter.month == null || monthOf(item, zone) == filter.month)
        }
        return when (filter.order) {
            SortOrder.NEWEST -> matching.sortedByDescending { it.dateTaken }
            SortOrder.OLDEST -> matching.sortedBy { it.dateTaken }
            SortOrder.LARGEST -> matching.sortedByDescending { it.size }
            SortOrder.RANDOM -> matching.sortedBy { scramble(it.id, seed) }
        }
    }

    /**
     * Groups [items] by month, newest month first, for the timeline.
     * The type and album parts of [filter] are respected; its month is ignored.
     */
    fun timeline(
        items: List<MediaItem>,
        filter: Filter,
        zone: ZoneId,
        previewCount: Int = 8,
    ): List<MonthGroup> =
        items.asSequence()
            .filter { matchesTypeAndAlbum(it, filter) }
            .groupBy { monthOf(it, zone) }
            .map { (month, list) ->
                val newestFirst = list.sortedByDescending { it.dateTaken }
                MonthGroup(
                    month = month,
                    count = list.size,
                    videoCount = list.count { it.isVideo },
                    bytes = list.sumOf { it.size },
                    previews = newestFirst.take(previewCount),
                )
            }
            .sortedByDescending { it.month }

    /** Mixes the bits of an id so that sorting by the result looks random but is repeatable. */
    private fun scramble(id: Long, seed: Long): Long {
        var x = id xor seed
        x = (x xor (x ushr 33)) * -0xae502812aa7333L
        x = (x xor (x ushr 33)) * -0x3b314601e57a13adL
        return x xor (x ushr 33)
    }
}
