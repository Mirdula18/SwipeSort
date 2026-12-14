package com.mirdula.swipesort.ui.swipe

import com.mirdula.swipesort.data.db.CreatedAlbum
import com.mirdula.swipesort.data.db.CreatedAlbumDao
import com.mirdula.swipesort.data.db.PendingAction
import com.mirdula.swipesort.data.db.PendingDao
import com.mirdula.swipesort.data.db.ReviewedDao
import com.mirdula.swipesort.data.db.ReviewedItem
import com.mirdula.swipesort.data.media.MediaItem
import com.mirdula.swipesort.data.media.MediaSource
import com.mirdula.swipesort.data.prefs.RecentAlbums
import com.mirdula.swipesort.domain.Action
import com.mirdula.swipesort.domain.Album
import com.mirdula.swipesort.domain.Filter
import com.mirdula.swipesort.domain.MediaType
import com.mirdula.swipesort.domain.SortOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class SwipeViewModelTest {

    private val reviewed = FakeReviewedDao()
    private val pending = FakePendingDao()
    private val gallery = FakeGallery(reviewed, pending)

    @Before
    fun setUp() {
        // Runs every coroutine immediately, so each call below is finished when it returns.
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val created = FakeCreatedAlbumDao()
    private val recents = FakeRecentAlbums()

    private fun newViewModel() =
        SwipeViewModel(gallery, reviewed, pending, created, recents, now = { 1_000L }, zone = ZoneOffset.UTC, seed = 7L)

    private fun SwipeViewModel.topId(): Long? = state.value.cards.firstOrNull()?.id

    @Test
    fun `loads the gallery newest first and counts what is left`() {
        gallery.photos(5)
        val vm = newViewModel()

        val state = vm.state.value
        assertFalse(state.loading)
        assertEquals(5, state.remaining)
        assertEquals(listOf(1L, 2L, 3L, 4L), state.cards.map { it.id })
        assertFalse(state.canUndo)
        assertFalse(state.emptyGallery)
    }

    @Test
    fun `keep stores the photo as reviewed and shows the next card`() {
        gallery.photos(3)
        val vm = newViewModel()

        vm.act(Action.Keep)

        assertEquals(listOf(1L), reviewed.ids)
        assertTrue(pending.rows.isEmpty())
        assertEquals(2L, vm.topId())
        assertEquals(2, vm.state.value.remaining)
        assertEquals(0, vm.state.value.pendingCount)
    }

    @Test
    fun `delete only queues the photo with its size`() {
        gallery.photos(3)
        val vm = newViewModel()

        vm.act(Action.Delete)

        assertTrue(reviewed.ids.isEmpty())
        val row = pending.rows.single()
        assertEquals(1L, row.mediaId)
        assertEquals("DELETE", row.action)
        assertEquals(1_000_000L, row.sizeBytes)
        assertEquals(1_000L, row.queuedAt)
        assertEquals(1, vm.state.value.pendingCount)
        assertEquals(2L, vm.topId())
    }

    @Test
    fun `undo goes back several steps in reverse order and removes the stored entries`() {
        gallery.photos(4)
        val vm = newViewModel()
        vm.act(Action.Keep) // photo 1
        vm.act(Action.Delete) // photo 2
        vm.act(Action.Keep) // photo 3
        assertEquals(4L, vm.topId())

        vm.undo()
        assertEquals(3L, vm.topId())
        assertEquals(listOf(1L), reviewed.ids)

        vm.undo()
        assertEquals(2L, vm.topId())
        assertTrue(pending.rows.isEmpty())
        assertEquals(0, vm.state.value.pendingCount)

        vm.undo()
        assertEquals(1L, vm.topId())
        assertTrue(reviewed.ids.isEmpty())
        assertEquals(4, vm.state.value.remaining)
        assertFalse(vm.state.value.canUndo)
    }

    @Test
    fun `undo with nothing to undo does nothing`() {
        gallery.photos(2)
        val vm = newViewModel()

        vm.undo()

        assertEquals(1L, vm.topId())
        assertEquals(2, vm.state.value.remaining)
    }

    @Test
    fun `acting on an empty stack does nothing`() {
        val vm = newViewModel()

        vm.act(Action.Delete)

        assertTrue(pending.rows.isEmpty())
        assertNull(vm.topId())
        assertTrue(vm.state.value.emptyGallery)
    }

    @Test
    fun `kept and queued photos stay hidden after the app restarts`() {
        gallery.photos(4)
        val first = newViewModel()
        first.act(Action.Keep) // photo 1
        first.act(Action.Delete) // photo 2

        val afterRestart = newViewModel()

        assertEquals(listOf(3L, 4L), afterRestart.state.value.cards.map { it.id })
        assertEquals(2, afterRestart.state.value.remaining)
        assertEquals(1, afterRestart.state.value.pendingCount)
        // The undo stack is session-only.
        assertFalse(afterRestart.state.value.canUndo)
    }

    @Test
    fun `session stats and the all-done state`() {
        gallery.photos(3)
        val vm = newViewModel()

        vm.act(Action.Keep)
        vm.act(Action.Delete)
        vm.act(Action.Delete)

        val state = vm.state.value
        assertTrue(state.cards.isEmpty())
        assertEquals(0, state.remaining)
        assertEquals(SessionStats(kept = 1, toDelete = 2, bytesToFree = 5_000_000L), state.session)
        // Reviewed everything is not the same as "no photos on the phone".
        assertFalse(state.emptyGallery)

        vm.undo()
        assertEquals(SessionStats(kept = 1, toDelete = 1, bytesToFree = 2_000_000L), vm.state.value.session)
    }

    @Test
    fun `moving to an album only queues the move and can be undone`() {
        gallery.photos(3)
        val vm = newViewModel()
        vm.openAlbumPicker()
        assertEquals(1L, vm.state.value.albumPicker?.item?.id)

        vm.act(Action.Move("Trips", "Pictures/Trips/"))

        val row = pending.rows.single()
        assertEquals(1L, row.mediaId)
        assertEquals("MOVE", row.action)
        assertEquals("Trips", row.targetAlbumName)
        assertEquals("Pictures/Trips/", row.targetRelativePath)
        assertNull(vm.state.value.albumPicker)
        assertEquals(2L, vm.topId())
        assertEquals(1, vm.state.value.pendingCount)
        assertEquals(1, vm.state.value.session.moved)
        assertEquals(listOf("Pictures/Trips/"), recents.paths)

        vm.undo()
        assertTrue(pending.rows.isEmpty())
        assertEquals(1L, vm.topId())
        assertEquals(0, vm.state.value.session.moved)
    }

    @Test
    fun `album picker lists device and created albums alphabetically with recent ones`() {
        gallery.photos(3) // all in "Camera"
        created.rows += CreatedAlbum("Trips", 1L)
        created.rows += CreatedAlbum("camera", 2L) // same name as a real album: not listed twice
        recents.paths += listOf("Pictures/Trips/", "Pictures/Gone/")
        val vm = newViewModel()

        vm.openAlbumPicker()

        val picker = vm.state.value.albumPicker!!
        assertFalse(picker.loading)
        assertEquals(listOf("Camera", "Trips"), picker.albums.map { it.name })
        assertEquals(3, picker.albums[0].count)
        assertEquals(1L, picker.albums[0].cover?.id)
        assertEquals("Pictures/Trips/", picker.albums[1].relativePath)
        // Recent albums that no longer exist are left out.
        assertEquals(listOf("Trips"), picker.recent.map { it.name })

        vm.dismissAlbumPicker()
        assertNull(vm.state.value.albumPicker)
        assertTrue(pending.rows.isEmpty())
    }

    @Test
    fun `new album name reuses an existing album or remembers a new one`() {
        gallery.photos(2)
        val vm = newViewModel()
        vm.openAlbumPicker()

        // Same name as an existing album (any letter case): use that album, create nothing.
        val existing = vm.albumForNewName("  camera ")
        assertEquals("DCIM/Camera/", existing?.relativePath)
        assertTrue(created.rows.isEmpty())

        val fresh = vm.albumForNewName(" Trips 2026 ")
        assertEquals("Trips 2026", fresh?.name)
        assertEquals("Pictures/Trips 2026/", fresh?.relativePath)
        assertEquals(listOf("Trips 2026"), created.rows.map { it.name })

        assertNull(vm.albumForNewName("bad/name"))
        assertNull(vm.albumForNewName("   "))
    }

    @Test
    fun `recent albums keep the last three, newest first, without duplicates`() {
        var list = emptyList<String>()
        for (path in listOf("a/", "b/", "c/", "a/", "d/")) list = RecentAlbums.updated(list, path)
        assertEquals(listOf("d/", "a/", "c/"), list)
    }

    @Test
    fun `a filter narrows the stack and undo still works`() {
        gallery.photos(4) // sizes 1 MB .. 4 MB, photo 1 is the newest
        val vm = newViewModel()

        vm.setFilter(Filter(order = SortOrder.LARGEST))
        assertEquals(listOf(4L, 3L, 2L, 1L), vm.state.value.cards.map { it.id })
        assertTrue(vm.state.value.filter.isActive)

        vm.act(Action.Delete) // photo 4
        assertEquals(3L, vm.topId())
        vm.undo()
        assertEquals(4L, vm.topId())
        assertEquals(4, vm.state.value.remaining)

        // A photo acted on under one filter does not come back under another.
        vm.act(Action.Keep) // photo 4
        vm.setFilter(Filter())
        assertEquals(listOf(1L, 2L, 3L), vm.state.value.cards.map { it.id })
    }

    @Test
    fun `an empty filter result is not the same as all caught up`() {
        gallery.photos(2)
        val vm = newViewModel()

        vm.setFilter(Filter(type = MediaType.VIDEOS))

        assertTrue(vm.state.value.cards.isEmpty())
        assertTrue(vm.state.value.filteredOut)
        assertFalse(vm.state.value.emptyGallery)

        vm.setIncludeVideos(false) // Settings switch: photos only
        assertEquals(MediaType.PHOTOS, vm.state.value.filter.type)
        assertEquals(2, vm.state.value.remaining)
        vm.setIncludeVideos(true)
        assertEquals(MediaType.BOTH, vm.state.value.filter.type)
    }

    @Test
    fun `gallery changes reload the stack without losing undo`() {
        gallery.photos(2)
        val vm = newViewModel()
        vm.act(Action.Keep) // photo 1

        gallery.photos(3) // a new photo appeared
        gallery.notifyChanged()

        assertEquals(listOf(2L, 3L), vm.state.value.cards.map { it.id })
        vm.undo()
        assertEquals(listOf(1L, 2L, 3L), vm.state.value.cards.map { it.id })
    }

    @Test
    fun `undo after a reset of reviewed photos does not show the card twice`() {
        gallery.photos(2)
        val vm = newViewModel()
        vm.act(Action.Keep) // photo 1

        reviewed.ids.clear() // "Reset reviewed photos" in Settings
        vm.refresh()
        assertEquals(listOf(1L, 2L), vm.state.value.cards.map { it.id })

        vm.undo()
        assertEquals(listOf(1L, 2L), vm.state.value.cards.map { it.id })
        assertEquals(2, vm.state.value.remaining)
    }

    @Test
    fun `album picker offers the top photo and the next ones for a group move`() {
        gallery.photos(5)
        val vm = newViewModel()
        vm.act(Action.Keep) // photo 1 gone
        vm.openAlbumPicker()
        assertEquals(listOf(2L, 3L, 4L, 5L), vm.state.value.albumPicker?.candidates?.map { it.id })
        assertEquals(2L, vm.state.value.albumPicker?.item?.id)
    }

    @Test
    fun `group move queues every selected photo and one undo brings them all back`() {
        gallery.photos(6)
        val vm = newViewModel()
        vm.openAlbumPicker()

        vm.moveGroup(setOf(1L, 3L, 4L), Action.Move("Trips", "Pictures/Trips/"))

        assertEquals(listOf(1L, 3L, 4L), pending.rows.map { it.mediaId }.sorted())
        assertTrue(pending.rows.all { it.action == "MOVE" && it.targetRelativePath == "Pictures/Trips/" })
        assertNull(vm.state.value.albumPicker)
        assertEquals(listOf(2L, 5L, 6L), vm.state.value.cards.map { it.id })
        assertEquals(3, vm.state.value.remaining)
        assertEquals(3, vm.state.value.pendingCount)
        assertEquals(3, vm.state.value.session.moved)
        assertEquals(3, vm.state.value.doneThisSession)
        assertEquals(listOf("Pictures/Trips/"), recents.paths)

        vm.undo()
        assertTrue(pending.rows.isEmpty())
        assertEquals(listOf(1L, 3L, 4L, 2L), vm.state.value.cards.map { it.id })
        assertEquals(6, vm.state.value.remaining)
        assertEquals(0, vm.state.value.pendingCount)
        assertEquals(0, vm.state.value.session.moved)
        assertEquals(UndoneCard(1L, Action.Move("Trips", "Pictures/Trips/")), vm.state.value.undone)
    }

    @Test
    fun `group move without the top card leaves it on top and ignores unknown ids`() {
        gallery.photos(4)
        val vm = newViewModel()

        vm.moveGroup(setOf(3L, 99L), Action.Move("Trips", "Pictures/Trips/"))

        assertEquals(listOf(3L), pending.rows.map { it.mediaId })
        assertEquals(1L, vm.topId())
        assertEquals(3, vm.state.value.remaining)

        vm.moveGroup(emptySet(), Action.Move("Trips", "Pictures/Trips/"))
        vm.moveGroup(setOf(99L), Action.Move("Trips", "Pictures/Trips/"))
        assertEquals(1, pending.rows.size)
    }

    @Test
    fun `the next action clears the undo return marker`() {
        gallery.photos(3)
        val vm = newViewModel()
        vm.act(Action.Delete)
        vm.undo()
        assertEquals(UndoneCard(1L, Action.Delete), vm.state.value.undone)
        vm.act(Action.Keep)
        assertNull(vm.state.value.undone)
    }
}

internal fun photo(id: Long) = MediaItem(
    id = id,
    isVideo = false,
    name = "IMG_$id.jpg",
    mime = "image/jpeg",
    dateTaken = 10_000L - id,
    size = id * 1_000_000L,
    width = 1080,
    height = 1440,
    durationMs = 0,
    bucketId = 1,
    bucketName = "Camera",
    relativePath = "DCIM/Camera/",
)

internal class FakeGallery(
    private val reviewed: FakeReviewedDao = FakeReviewedDao(),
    private val pending: FakePendingDao = FakePendingDao(),
) : MediaSource {
    private var all: List<MediaItem> = emptyList()
    private val changed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    fun photos(count: Int) {
        all = (1..count).map { photo(it.toLong()) }
    }

    fun notifyChanged() {
        changed.tryEmit(Unit)
    }

    override suspend fun loadAlbums(): List<Album> =
        all.groupBy { it.relativePath }.map { (path, items) ->
            Album(items.first().bucketName, path, items.first(), items.size)
        }

    /** Simulates photos disappearing from the phone (trashed, deleted elsewhere). */
    fun remove(ids: Collection<Long>) {
        all = all.filter { it.id !in ids }
    }

    var trashed: Set<Long> = emptySet()

    override suspend fun itemsById(ids: Collection<Long>): Map<Long, MediaItem> =
        all.filter { it.id in ids }.associateBy { it.id }

    override suspend fun trashedIds(): Set<Long> = trashed

    override suspend fun loadUnreviewed(): List<MediaItem> {
        val hidden = reviewed.ids.toSet() + pending.rows.map { it.mediaId }
        return all.filter { it.id !in hidden }
    }

    override fun changes(): Flow<Unit> = changed
}

internal class FakeCreatedAlbumDao : CreatedAlbumDao {
    val rows = mutableListOf<CreatedAlbum>()

    override suspend fun all(): List<CreatedAlbum> = rows.sortedBy { it.name }
    override suspend fun insert(album: CreatedAlbum) {
        if (rows.none { it.name == album.name }) rows.add(album)
    }

    override suspend fun delete(name: String) {
        rows.removeAll { it.name == name }
    }
}

internal class FakeRecentAlbums : RecentAlbums {
    var paths = listOf<String>()

    override suspend fun recentAlbumPaths(): List<String> = paths
    override suspend fun addRecentAlbumPath(relativePath: String) {
        paths = RecentAlbums.updated(paths, relativePath)
    }
}

internal class FakeReviewedDao : ReviewedDao {
    val ids = mutableListOf<Long>()

    override suspend fun allIds(): List<Long> = ids.toList()
    override suspend fun count(): Int = ids.size
    override suspend fun insert(item: ReviewedItem) {
        ids.remove(item.mediaId)
        ids.add(item.mediaId)
    }

    override suspend fun delete(mediaId: Long) {
        ids.remove(mediaId)
    }

    override suspend fun deleteIds(mediaIds: List<Long>) {
        ids.removeAll(mediaIds)
    }

    override suspend fun clear() {
        ids.clear()
    }
}

internal class FakePendingDao : PendingDao {
    val rows = mutableListOf<PendingAction>()

    override suspend fun allIds(): List<Long> = rows.map { it.mediaId }
    override suspend fun all(): List<PendingAction> = rows.sortedBy { it.queuedAt }
    override suspend fun count(): Int = rows.size
    override suspend fun insert(action: PendingAction) {
        rows.removeAll { it.mediaId == action.mediaId }
        rows.add(action)
    }

    override suspend fun delete(mediaId: Long) {
        rows.removeAll { it.mediaId == mediaId }
    }

    override suspend fun deleteIds(mediaIds: List<Long>) {
        rows.removeAll { it.mediaId in mediaIds }
    }
}
