package com.mirdula.swipesort.ui.swipe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mirdula.swipesort.data.db.PendingAction
import com.mirdula.swipesort.data.db.PendingDao
import com.mirdula.swipesort.data.db.ReviewedDao
import com.mirdula.swipesort.data.db.ReviewedItem
import com.mirdula.swipesort.data.media.MediaItem
import com.mirdula.swipesort.data.media.MediaSource
import com.mirdula.swipesort.domain.Action
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Numbers for the "All caught up" screen. Counts only what was done since the app was opened. */
data class SessionStats(
    val kept: Int = 0,
    val toDelete: Int = 0,
    val bytesToFree: Long = 0,
)

data class SwipeUiState(
    val loading: Boolean = true,
    /** The next few cards, top card first (3 are drawn, the 4th is only pre-loaded). */
    val cards: List<MediaItem> = emptyList(),
    /** "N left" */
    val remaining: Int = 0,
    /** Photos waiting in the pending queue (all sessions). */
    val pendingCount: Int = 0,
    val canUndo: Boolean = false,
    val session: SessionStats = SessionStats(),
    /** True when the phone has no photos at all (as opposed to "all reviewed"). */
    val emptyGallery: Boolean = false,
)

sealed interface SwipeEvent {
    /** An action was recorded: show the "… · Undo" snackbar. */
    data class Acted(val action: Action) : SwipeEvent

    /** An action was undone: hide the snackbar. */
    data object Undone : SwipeEvent
}

/**
 * The swipe stack's brain: which photo is on top, the keep / delete queue, and undo.
 *
 * A swipe NEVER deletes anything. Keep is stored in the "reviewed" table, Delete in the
 * "pending" table; photos are only touched later from the Review screen.
 */
class SwipeViewModel(
    private val source: MediaSource,
    private val reviewedDao: ReviewedDao,
    private val pendingDao: PendingDao,
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private data class Entry(val item: MediaItem, val action: Action)

    private val deck = ArrayDeque<MediaItem>()

    /** Undo stack. Session only (in memory). */
    private val history = ArrayDeque<Entry>()

    private var loaded = false
    private var pendingCount = 0
    private var reviewedCount = 0

    /** Goes up on every action/undo, so a gallery reload that raced with a swipe can be redone. */
    private var mutations = 0

    /** Makes database writes and gallery reloads happen strictly one after the other. */
    private val dbMutex = Mutex()
    private var loadJob: Job? = null

    private val _state = MutableStateFlow(SwipeUiState())
    val state: StateFlow<SwipeUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<SwipeEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<SwipeEvent> = _events.asSharedFlow()

    init {
        refresh()
        viewModelScope.launch {
            source.changes().collect { refresh() }
        }
    }

    /** Re-reads the gallery (start-up, gallery changed, permission changed, reviewed photos reset). */
    fun refresh() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            while (true) {
                val startedAt = mutations
                var items: List<MediaItem> = emptyList()
                var pending = 0
                var reviewed = 0
                dbMutex.withLock {
                    items = source.loadUnreviewed()
                    pending = pendingDao.count()
                    reviewed = reviewedDao.count()
                }
                if (startedAt == mutations) {
                    deck.clear()
                    deck.addAll(items)
                    pendingCount = pending
                    reviewedCount = reviewed
                    loaded = true
                    publish()
                    return@launch
                }
                // The user swiped while we were loading: load again so that card is not shown twice.
            }
        }
    }

    /** Applies [action] to the top card. Called after the card has flown off the screen. */
    fun act(action: Action) {
        val item = deck.removeFirstOrNull() ?: return
        history.addLast(Entry(item, action))
        mutations++
        when (action) {
            Action.Keep -> reviewedCount++
            Action.Delete -> pendingCount++
        }
        publish()
        _events.tryEmit(SwipeEvent.Acted(action))

        val time = now()
        viewModelScope.launch {
            dbMutex.withLock {
                when (action) {
                    Action.Keep -> reviewedDao.insert(ReviewedItem(item.id, time))
                    Action.Delete -> pendingDao.insert(
                        PendingAction(
                            mediaId = item.id,
                            action = PENDING_DELETE,
                            targetAlbumName = null,
                            targetRelativePath = null,
                            sizeBytes = item.size,
                            queuedAt = time,
                        ),
                    )
                }
            }
        }
    }

    /** Takes back the last action: the card returns to the top and its stored entry is removed. */
    fun undo() {
        val entry = history.removeLastOrNull() ?: return
        mutations++
        // The card may already be back in the deck (e.g. after "Reset reviewed photos").
        deck.removeAll { it.id == entry.item.id }
        deck.addFirst(entry.item)
        when (entry.action) {
            Action.Keep -> reviewedCount = (reviewedCount - 1).coerceAtLeast(0)
            Action.Delete -> pendingCount = (pendingCount - 1).coerceAtLeast(0)
        }
        publish()
        _events.tryEmit(SwipeEvent.Undone)

        viewModelScope.launch {
            dbMutex.withLock {
                when (entry.action) {
                    Action.Keep -> reviewedDao.delete(entry.item.id)
                    Action.Delete -> pendingDao.delete(entry.item.id)
                }
            }
        }
    }

    private fun publish() {
        var kept = 0
        var toDelete = 0
        var bytes = 0L
        for (entry in history) {
            when (entry.action) {
                Action.Keep -> kept++
                Action.Delete -> {
                    toDelete++
                    bytes += entry.item.size
                }
            }
        }
        _state.value = SwipeUiState(
            loading = !loaded,
            cards = deck.take(CARDS_EXPOSED),
            remaining = deck.size,
            pendingCount = pendingCount,
            canUndo = history.isNotEmpty(),
            session = SessionStats(kept, toDelete, bytes),
            emptyGallery = loaded && deck.isEmpty() && pendingCount == 0 && reviewedCount == 0,
        )
    }

    companion object {
        const val PENDING_DELETE = "DELETE"
        private const val CARDS_EXPOSED = 4
    }
}
