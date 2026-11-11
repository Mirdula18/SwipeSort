package com.mirdula.swipesort.ui.review

import com.mirdula.swipesort.data.db.CreatedAlbum
import com.mirdula.swipesort.data.db.PendingAction
import com.mirdula.swipesort.data.db.TrashedDao
import com.mirdula.swipesort.data.db.TrashedItem
import com.mirdula.swipesort.data.media.ConfirmKind
import com.mirdula.swipesort.data.media.MediaItem
import com.mirdula.swipesort.data.media.MediaMover
import com.mirdula.swipesort.data.media.MoveOutcome
import com.mirdula.swipesort.ui.swipe.FakeCreatedAlbumDao
import com.mirdula.swipesort.ui.swipe.FakeGallery
import com.mirdula.swipesort.ui.swipe.FakePendingDao
import com.mirdula.swipesort.ui.trash.TrashViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

@OptIn(ExperimentalCoroutinesApi::class)
class ReviewViewModelTest {

    private val pending = FakePendingDao()
    private val trashed = FakeTrashedDao()
    private val created = FakeCreatedAlbumDao()
    private val gallery = FakeGallery(pending = FakePendingDao()) // shows every photo
    private val mover = FakeMover()
    private var permanent = false

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        gallery.photos(6)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun newViewModel() = ReviewViewModel(
        source = gallery,
        pendingDao = pending,
        trashedDao = trashed,
        createdAlbumDao = created,
        mover = mover,
        deletePermanently = { permanent },
        now = { 5_000L },
    )

    private fun queueDelete(id: Long) {
        pending.rows += PendingAction(id, "DELETE", null, null, id * 1_000_000L, id)
    }

    private fun queueMove(id: Long, album: String, path: String) {
        pending.rows += PendingAction(id, "MOVE", album, path, id * 1_000_000L, id)
    }

    /** Answers Android's confirmation dialog the way the screen would. */
    private fun ReviewViewModel.answer(ok: Boolean): ConfirmKind {
        val request = state.value.confirm ?: error("No confirmation dialog is waiting")
        assertTrue(claimConfirm(request.token))
        assertFalse("the same dialog must not be shown twice", claimConfirm(request.token))
        onConfirmResult(ok)
        return request.kind
    }

    @Test
    fun `shows deletes with total size and moves grouped by album`() {
        queueDelete(1)
        queueDelete(2)
        queueMove(3, "Trips", "Pictures/Trips/")
        queueMove(4, "Docs", "Pictures/Docs/")
        queueMove(5, "Trips", "Pictures/Trips/")

        val state = newViewModel().state.value

        assertEquals(listOf(1L, 2L), state.deletes.map { it.id })
        assertEquals(3_000_000L, state.deleteBytes)
        assertEquals(listOf("Docs", "Trips"), state.moveGroups.map { it.albumName })
        assertEquals(listOf(3L, 5L), state.moveGroups[1].items.map { it.id })
        assertEquals(5, state.total)
    }

    @Test
    fun `photos that no longer exist are dropped from the queue`() {
        queueDelete(1)
        queueDelete(99) // not on the phone any more

        val vm = newViewModel()

        assertEquals(listOf(1L), vm.state.value.deletes.map { it.id })
        assertEquals(listOf(1L), pending.rows.map { it.mediaId })
    }

    @Test
    fun `tapping a thumbnail takes the photo out of the queue`() {
        queueDelete(1)
        queueMove(2, "Trips", "Pictures/Trips/")
        val vm = newViewModel()

        vm.unmark(1)
        vm.unmark(2)

        assertTrue(pending.rows.isEmpty())
        assertEquals(0, vm.state.value.total)
    }

    @Test
    fun `apply moves first then trashes, each after its own confirmation`() {
        queueDelete(1)
        queueDelete(2)
        queueMove(3, "Trips", "Pictures/Trips/")
        created.rows += CreatedAlbum("Trips", 1L)
        val vm = newViewModel()

        vm.apply()
        // Nothing may happen before the user confirms.
        assertTrue(mover.moves.isEmpty())
        assertEquals(ConfirmKind.WRITE, vm.answer(true))
        assertEquals(listOf(3L to "Pictures/Trips/"), mover.moves)

        assertTrue(trashed.rows.isEmpty())
        assertEquals(ConfirmKind.TRASH, vm.answer(true))

        val state = vm.state.value
        assertFalse(state.applying)
        assertNull(state.confirm)
        assertEquals(
            ApplyResult(deleted = 2, moved = 1, freedBytes = 3_000_000L),
            state.result,
        )
        assertTrue(pending.rows.isEmpty())
        assertEquals(listOf(1L, 2L), trashed.rows.map { it.mediaId })
        assertEquals(5_000L, trashed.rows.first().trashedAt)
        assertTrue("the album exists for real now", created.rows.isEmpty())
    }

    @Test
    fun `cancelling the first dialog changes nothing`() {
        queueDelete(1)
        queueMove(3, "Trips", "Pictures/Trips/")
        val vm = newViewModel()

        vm.apply()
        vm.answer(false)

        assertTrue(mover.moves.isEmpty())
        assertTrue(trashed.rows.isEmpty())
        assertEquals(2, pending.rows.size)
        assertEquals(2, vm.state.value.total)
        assertEquals(ApplyResult(cancelled = true), vm.state.value.result)
        assertNull("no delete dialog after a cancel", vm.state.value.confirm)
    }

    @Test
    fun `cancelling the delete dialog keeps the deletes queued`() {
        queueDelete(1)
        queueMove(3, "Trips", "Pictures/Trips/")
        val vm = newViewModel()

        vm.apply()
        vm.answer(true) // moves
        vm.answer(false) // deletes

        assertEquals(listOf(1L), pending.rows.map { it.mediaId })
        assertTrue(trashed.rows.isEmpty())
        assertEquals(ApplyResult(moved = 1, cancelled = true), vm.state.value.result)
    }

    @Test
    fun `a move that fails is listed and dropped from the queue`() {
        queueMove(3, "Trips", "Pictures/Trips/")
        queueMove(4, "Trips", "Pictures/Trips/")
        mover.failIds += 4L
        val vm = newViewModel()

        vm.apply()
        vm.answer(true)

        val result = vm.state.value.result!!
        assertEquals(1, result.moved)
        assertEquals(listOf("IMG_4.jpg"), result.failed)
        assertTrue(pending.rows.isEmpty())
    }

    @Test
    fun `permanent delete mode uses the delete dialog and keeps no trash record`() {
        permanent = true
        queueDelete(1)
        val vm = newViewModel()

        vm.apply()
        assertEquals(ConfirmKind.DELETE, vm.answer(true))

        assertTrue(trashed.rows.isEmpty())
        assertEquals(ApplyResult(deleted = 1, freedBytes = 1_000_000L, permanent = true), vm.state.value.result)
    }

    @Test
    fun `big batches are split into dialogs of at most 500 photos`() {
        gallery.photos(1_200)
        (1L..1_200L).forEach { queueDelete(it) }
        val vm = newViewModel()

        vm.apply()
        val sizes = ArrayList<Int>()
        while (vm.state.value.confirm != null) {
            sizes += vm.state.value.confirm!!.items.size
            vm.answer(true)
        }

        assertEquals(listOf(500, 500, 200), sizes)
        assertEquals(1_200, vm.state.value.result?.deleted)
    }

    // ---- Trash / restore --------------------------------------------------------------

    @Test
    fun `trash lists recent items and restore removes them after confirmation`() {
        val day = TrashViewModel.DAY_MILLIS
        val nowMs = 100 * day
        trashed.rows += TrashedItem(1, false, "a.jpg", 10, nowMs - 2 * day)
        trashed.rows += TrashedItem(2, true, "b.mp4", 20, nowMs - 10 * day)
        trashed.rows += TrashedItem(3, false, "old.jpg", 30, nowMs - 31 * day) // Android emptied it
        val vm = TrashViewModel(gallery, trashed, now = { nowMs })

        assertEquals(listOf(1L, 2L), vm.state.value.entries.map { it.item.id })
        assertEquals(listOf(28, 20), vm.state.value.entries.map { it.daysLeft })
        assertEquals(30L, vm.state.value.totalBytes)

        // Cancelled: nothing changes.
        vm.restore(2)
        val first = vm.state.value.confirm!!
        assertEquals(ConfirmKind.RESTORE, first.kind)
        assertTrue(vm.claimConfirm(first.token))
        vm.onConfirmResult(false)
        assertEquals(2, vm.state.value.entries.size)

        // Confirmed: the photo leaves the trash list.
        vm.restore(2)
        assertTrue(vm.claimConfirm(vm.state.value.confirm!!.token))
        vm.onConfirmResult(true)
        assertEquals(listOf(1L), vm.state.value.entries.map { it.item.id })
        assertEquals("Restored 1 photo", vm.state.value.message)
    }

    @Test
    fun `trash forgets photos that are no longer in the system trash`() {
        trashed.rows += TrashedItem(1, false, "a.jpg", 10, 1_000)
        trashed.rows += TrashedItem(2, false, "b.jpg", 20, 1_000)
        gallery.trashed = setOf(2L, 77L) // photo 1 was restored in the phone's gallery app

        val vm = TrashViewModel(gallery, trashed, now = { 2_000 })

        assertEquals(listOf(2L), vm.state.value.entries.map { it.item.id })
        assertEquals(listOf(2L), trashed.rows.map { it.mediaId })
    }
}

private class FakeMover : MediaMover {
    val moves = ArrayList<Pair<Long, String>>()
    val failIds = HashSet<Long>()

    override suspend fun move(item: MediaItem, targetRelativePath: String): MoveOutcome {
        if (item.id in failIds) return MoveOutcome(false, error = "nope")
        moves += item.id to targetRelativePath
        return MoveOutcome(true, targetRelativePath)
    }
}

private class FakeTrashedDao : TrashedDao {
    val rows = mutableListOf<TrashedItem>()

    override suspend fun all(): List<TrashedItem> =
        rows.sortedWith(compareByDescending<TrashedItem> { it.trashedAt }.thenByDescending { it.mediaId })

    override suspend fun insertAll(items: List<TrashedItem>) {
        rows.removeAll { old -> items.any { it.mediaId == old.mediaId } }
        rows.addAll(items)
    }

    override suspend fun deleteIds(mediaIds: List<Long>) {
        rows.removeAll { it.mediaId in mediaIds }
    }

    override suspend fun deleteOlderThan(time: Long) {
        rows.removeAll { it.trashedAt < time }
    }
}
