package com.mirdula.swipesort.domain

import com.mirdula.swipesort.data.media.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneOffset

class MediaFilterTest {

    private val zone = ZoneOffset.UTC

    private fun item(
        id: Long,
        date: String, // "2024-03-15"
        video: Boolean = false,
        size: Long = id * 100,
        path: String = "DCIM/Camera/",
    ) = MediaItem(
        id = id,
        isVideo = video,
        name = "f$id",
        mime = if (video) "video/mp4" else "image/jpeg",
        dateTaken = LocalDateTime.parse("${date}T12:00:00").toInstant(zone).toEpochMilli(),
        size = size,
        width = 0,
        height = 0,
        durationMs = 0,
        bucketId = 0,
        bucketName = path.trimEnd('/').substringAfterLast('/'),
        relativePath = path,
    )

    private val items = listOf(
        item(1, "2024-03-15"),
        item(2, "2024-03-01", video = true, size = 9_000),
        item(3, "2024-02-28", path = "Pictures/Screenshots/"),
        item(4, "2023-12-31", size = 5_000),
        item(5, "2024-03-31", path = "Pictures/Screenshots/"),
    )

    private fun ids(filter: Filter, seed: Long = 1) =
        MediaFilter.apply(items, filter, seed, zone).map { it.id }

    @Test
    fun `default filter shows everything newest first`() {
        assertEquals(listOf(5L, 1L, 2L, 3L, 4L), ids(Filter()))
        assertFalse(Filter().isActive)
    }

    @Test
    fun `type filter`() {
        assertEquals(listOf(5L, 1L, 3L, 4L), ids(Filter(type = MediaType.PHOTOS)))
        assertEquals(listOf(2L), ids(Filter(type = MediaType.VIDEOS)))
    }

    @Test
    fun `order oldest and largest`() {
        assertEquals(listOf(4L, 3L, 2L, 1L, 5L), ids(Filter(order = SortOrder.OLDEST)))
        assertEquals(listOf(2L, 4L, 5L, 3L, 1L), ids(Filter(order = SortOrder.LARGEST)))
    }

    @Test
    fun `random order is the same within a session and differs between sessions`() {
        val big = (1L..200L).map { item(it, "2024-01-01") }
        fun order(seed: Long) =
            MediaFilter.apply(big, Filter(order = SortOrder.RANDOM), seed, zone).map { it.id }

        assertEquals(order(42), order(42))
        assertNotEquals(order(42), order(43))
        assertNotEquals((1L..200L).toList(), order(42))
        assertEquals((1L..200L).toSet(), order(42).toSet())
    }

    @Test
    fun `album filter matches the exact folder`() {
        assertEquals(listOf(5L, 3L), ids(Filter(albumPath = "Pictures/Screenshots/", albumName = "Screenshots")))
    }

    @Test
    fun `month filter keeps only that month`() {
        assertEquals(listOf(5L, 1L, 2L), ids(Filter(month = YearMonth.of(2024, 3))))
        assertEquals(listOf(4L), ids(Filter(month = YearMonth.of(2023, 12))))
        assertTrue(ids(Filter(month = YearMonth.of(2020, 1))).isEmpty())
        assertTrue(Filter(month = YearMonth.of(2024, 3)).isActive)
    }

    @Test
    fun `filters combine`() {
        assertEquals(
            listOf(5L),
            ids(Filter(type = MediaType.PHOTOS, albumPath = "Pictures/Screenshots/", month = YearMonth.of(2024, 3))),
        )
    }

    @Test
    fun `timeline groups by month newest first with counts and previews`() {
        val groups = MediaFilter.timeline(items, Filter(), zone, previewCount = 2)

        assertEquals(
            listOf(YearMonth.of(2024, 3), YearMonth.of(2024, 2), YearMonth.of(2023, 12)),
            groups.map { it.month },
        )
        val march = groups[0]
        assertEquals(3, march.count)
        assertEquals(1, march.videoCount)
        assertEquals(100L + 9_000L + 500L, march.bytes)
        // Previews are the newest items of the month.
        assertEquals(listOf(5L, 1L), march.previews.map { it.id })
    }

    @Test
    fun `timeline respects type and album but ignores the selected month`() {
        val groups = MediaFilter.timeline(
            items,
            Filter(type = MediaType.PHOTOS, month = YearMonth.of(2023, 12)),
            zone,
        )
        assertEquals(listOf(2, 1, 1), groups.map { it.count })
        assertEquals(0, groups.sumOf { it.videoCount })
    }
}
