package com.mirdula.swipesort.ui.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mirdula.swipesort.data.db.CreatedAlbumDao
import com.mirdula.swipesort.data.db.PendingDao
import com.mirdula.swipesort.data.db.TrashedDao
import com.mirdula.swipesort.data.db.TrashedItem
import com.mirdula.swipesort.data.media.ConfirmKind
import com.mirdula.swipesort.data.media.ConfirmRequest
import com.mirdula.swipesort.data.media.MediaItem
import com.mirdula.swipesort.data.media.MediaMover
import com.mirdula.swipesort.data.media.MediaSource
import com.mirdula.swipesort.ui.swipe.SwipeViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Photos queued to move into one album. */
data class MoveGroup(
    val albumName: String,
    val relativePath: String,
    val items: List<MediaItem>,
)

/** What Apply did. */
data class ApplyResult(
    val deleted: Int = 0,
    val moved: Int = 0,
    val freedBytes: Long = 0,
    /** Names of photos that could not be moved/deleted (they are dropped from the queue). */
    val failed: List<String> = emptyList(),
    /** The user cancelled one of Android's confirmation dialogs. */
    val cancelled: Boolean = false,
    /** True if deletes were permanent, false if they went to the system trash. */
    val permanent: Boolean = false,
)

data class ReviewUiState(
    val loading: Boolean = true,
    val deletes: List<MediaItem> = emptyList(),
    val deleteBytes: Long = 0,
    val moveGroups: List<MoveGroup> = emptyList(),
    val applying: Boolean = false,
    /** e.g. "Moving 3 of 12…" */
    val progress: String? = null,
    /** Not null = the screen must show this Android confirmation dialog now. */
    val confirm: ConfirmRequest? = null,
    val result: ApplyResult? = null,
) {
    val moveCount: Int get() = moveGroups.sumOf { it.items.size }
    val total: Int get() = deletes.size + moveCount
}

/**
 * Review & apply: the only place where queued deletes and moves are really carried out,
 * and only after Android's own confirmation dialog said OK.
 */
class ReviewViewModel(
    private val source: MediaSource,
    private val pendingDao: PendingDao,
    private val trashedDao: TrashedDao,
    private val createdAlbumDao: CreatedAlbumDao,
    private val mover: MediaMover,
    private val deletePermanently: suspend () -> Boolean,
    /** Adds to the all-time totals shown in Settings: (deleted, moved, freedBytes). */
    private val recordStats: suspend (Int, Int, Long) -> Unit = { _, _, _ -> },
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _state = MutableStateFlow(ReviewUiState())
    val state: StateFlow<ReviewUiState> = _state.asStateFlow()

    private var nextToken = 1
    private var claimedToken = 0
    private var confirmAnswer: CompletableDeferred<Boolean>? = null

    init {
        viewModelScope.launch { reload() }
    }

    private suspend fun reload() {
        val rows = pendingDao.all()
        val items = source.itemsById(rows.map { it.mediaId })

        // Photos that disappeared meanwhile (deleted in another app) are dropped from the queue.
        val gone = rows.filter { it.mediaId !in items }.map { it.mediaId }
        gone.chunked(DB_CHUNK).forEach { pendingDao.deleteIds(it) }

        val deletes = rows
            .filter { it.action == SwipeViewModel.PENDING_DELETE }
            .mapNotNull { items[it.mediaId] }
        val groups = rows
            .filter { it.action == SwipeViewModel.PENDING_MOVE && it.targetRelativePath != null }
            .mapNotNull { row -> items[row.mediaId]?.let { row to it } }
            .groupBy { (row, _) -> row.targetRelativePath!! }
            .map { (path, pairs) ->
                MoveGroup(
                    albumName = pairs.first().first.targetAlbumName
                        ?: path.trimEnd('/').substringAfterLast('/'),
                    relativePath = path,
                    items = pairs.map { it.second },
                )
            }
            .sortedBy { it.albumName.lowercase() }

        _state.update {
            it.copy(
                loading = false,
                deletes = deletes,
                deleteBytes = deletes.sumOf { item -> item.size },
                moveGroups = groups,
            )
        }
    }

    /** Tap on a thumbnail: take the photo out of the queue. It goes back into the swipe stack. */
    fun unmark(mediaId: Long) {
        if (_state.value.applying) return
        viewModelScope.launch {
            pendingDao.delete(mediaId)
            reload()
        }
    }

    fun dismissResult() {
        _state.update { it.copy(result = null) }
    }

    /** Moves first, then deletes. Each step waits for Android's confirmation dialog. */
    fun apply() {
        val start = _state.value
        if (start.applying || start.loading || start.total == 0) return
        _state.update { it.copy(applying = true, result = null, progress = "Waiting for confirmation…") }

        viewModelScope.launch {
            var moved = 0
            var deleted = 0
            var freed = 0L
            val failed = ArrayList<String>()
            var cancelled = false
            val permanent = deletePermanently()

            // ---- 1. Moves -------------------------------------------------------------
            val moves = start.moveGroups.flatMap { g -> g.items.map { it to g } }
            var moveIndex = 0
            for (chunk in moves.chunked(REQUEST_CHUNK)) {
                if (!confirm(ConfirmKind.WRITE, chunk.map { it.first })) {
                    cancelled = true
                    break
                }
                for ((item, group) in chunk) {
                    moveIndex++
                    _state.update { it.copy(progress = "Moving $moveIndex of ${moves.size}…") }
                    val outcome = mover.move(item, group.relativePath)
                    if (outcome.success) moved++ else failed += item.name
                    // Done or failed: either way it leaves the queue.
                    pendingDao.delete(item.id)
                }
                // These albums exist for real now; no need to remember them separately.
                chunk.map { it.second.albumName }.distinct().forEach { createdAlbumDao.delete(it) }
            }

            // ---- 2. Deletes -----------------------------------------------------------
            if (!cancelled) {
                for (chunk in start.deletes.chunked(REQUEST_CHUNK)) {
                    _state.update { it.copy(progress = "Waiting for confirmation…") }
                    val kind = if (permanent) ConfirmKind.DELETE else ConfirmKind.TRASH
                    if (!confirm(kind, chunk)) {
                        cancelled = true
                        break
                    }
                    // Android has done it. Remember trashed photos so they can be restored.
                    val time = now()
                    if (!permanent) {
                        trashedDao.insertAll(
                            chunk.map { TrashedItem(it.id, it.isVideo, it.name, it.size, time) },
                        )
                    }
                    chunk.map { it.id }.chunked(DB_CHUNK).forEach { pendingDao.deleteIds(it) }
                    deleted += chunk.size
                    freed += chunk.sumOf { it.size }
                }
            }

            if (deleted > 0 || moved > 0) recordStats(deleted, moved, freed)
            reload()
            _state.update {
                it.copy(
                    applying = false,
                    progress = null,
                    confirm = null,
                    result = ApplyResult(deleted, moved, freed, failed, cancelled, permanent),
                )
            }
        }
    }

    private suspend fun confirm(kind: ConfirmKind, items: List<MediaItem>): Boolean {
        val answer = CompletableDeferred<Boolean>()
        confirmAnswer = answer
        _state.update { it.copy(confirm = ConfirmRequest(nextToken++, kind, items)) }
        val ok = answer.await()
        _state.update { it.copy(confirm = null) }
        return ok
    }

    /** The screen calls this before showing a dialog; true only once per request (no double dialogs). */
    fun claimConfirm(token: Int): Boolean {
        if (_state.value.confirm?.token != token || claimedToken == token) return false
        claimedToken = token
        return true
    }

    /** Result of Android's dialog: true = the user confirmed, false = cancelled. */
    fun onConfirmResult(ok: Boolean) {
        // Clear first: completing the answer may immediately set up the next dialog.
        val answer = confirmAnswer
        confirmAnswer = null
        answer?.complete(ok)
    }

    companion object {
        /** Max photos per Android confirmation dialog. */
        const val REQUEST_CHUNK = 500
        private const val DB_CHUNK = 500
    }
}
