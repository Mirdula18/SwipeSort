package com.mirdula.swipesort.ui.swipe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import com.mirdula.swipesort.domain.AlbumNames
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
    val moved: Int = 0,
    val bytesToFree: Long = 0,
)

/** The album picker sheet, open for [item]. */
data class AlbumPickerState(
    val item: MediaItem,
    val loading: Boolean = true,
    /** All albums, alphabetical (device albums + new ones created here that are still empty). */
    val albums: List<Album> = emptyList(),
    /** The last 3 albums used, most recent first. */
    val recent: List<Album> = emptyList(),
)

data class SwipeUiState(
    val loading: Boolean = true,
    /** The next few cards, top card first (3 are drawn, the 4th is only pre-loaded). */
    val cards: List<MediaItem> = emptyList(),
    /** "N left" */
    val remaining: Int = 0,
    /** Photos waiting in the pending queue: deletes + moves (all sessions). */
    val pendingCount: Int = 0,
    val canUndo: Boolean = false,
    val session: SessionStats = SessionStats(),
    /** True when the phone has no photos at all (as opposed to "all reviewed"). */
    val emptyGallery: Boolean = false,
    /** Not null while the album picker is open. */
    val albumPicker: AlbumPickerState? = null,
)

sealed interface SwipeEvent {
    /** An action was recorded: show the "… · Undo" snackbar. */
    data class Acted(val action: Action) : SwipeEvent

    /** An action was undone: hide the snackbar. */
    data object Undone : SwipeEvent
}

/**
 * The swipe stack's brain: which photo is on top, the keep / delete / move queue, and undo.
 *
 * A swipe NEVER deletes or moves anything. Keep is stored in the "reviewed" table, Delete and
 * Move in the "pending" table; photos are only touched later from the Review screen.
 */
class SwipeViewModel(
    private val source: MediaSource,
    private val reviewedDao: ReviewedDao,
    private val pendingDao: PendingDao,
    private val createdAlbumDao: CreatedAlbumDao,
    private val recentAlbums: RecentAlbums,
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private data class Entry(val item: MediaItem, val action: Action)

    private val deck = ArrayDeque<MediaItem>()

    /** Undo stack. Session only (in memory). */
    private val history = ArrayDeque<Entry>()

    private var loaded = false
    private var pendingCount = 0
    private var reviewedCount = 0
    private var picker: AlbumPickerState? = null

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
                    // The photo the picker was opened for may be gone now.
                    if (picker != null && picker?.item?.id != deck.firstOrNull()?.id) picker = null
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
        picker = null
        when (action) {
            Action.Keep -> reviewedCount++
            Action.Delete, is Action.Move -> pendingCount++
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
                    is Action.Move -> pendingDao.insert(
                        PendingAction(
                            mediaId = item.id,
                            action = PENDING_MOVE,
                            targetAlbumName = action.albumName,
                            targetRelativePath = action.relativePath,
                            sizeBytes = item.size,
                            queuedAt = time,
                        ),
                    )
                }
            }
            if (action is Action.Move) recentAlbums.addRecentAlbumPath(action.relativePath)
        }
    }

    /** Takes back the last action: the card returns to the top and its stored entry is removed. */
    fun undo() {
        val entry = history.removeLastOrNull() ?: return
        mutations++
        picker = null
        // The card may already be back in the deck (e.g. after "Reset reviewed photos").
        deck.removeAll { it.id == entry.item.id }
        deck.addFirst(entry.item)
        when (entry.action) {
            Action.Keep -> reviewedCount = (reviewedCount - 1).coerceAtLeast(0)
            Action.Delete, is Action.Move -> pendingCount = (pendingCount - 1).coerceAtLeast(0)
        }
        publish()
        _events.tryEmit(SwipeEvent.Undone)

        viewModelScope.launch {
            dbMutex.withLock {
                when (entry.action) {
                    Action.Keep -> reviewedDao.delete(entry.item.id)
                    Action.Delete, is Action.Move -> pendingDao.delete(entry.item.id)
                }
            }
        }
    }

    // ---- Album picker -------------------------------------------------------------------

    /** Opens the album picker for the top card (touch and hold, or the album button). */
    fun openAlbumPicker() {
        val item = deck.firstOrNull() ?: return
        if (picker?.item?.id == item.id) return
        picker = AlbumPickerState(item = item)
        publish()
        viewModelScope.launch {
            val deviceAlbums = source.loadAlbums()
            val created = createdAlbumDao.all()
            val recentPaths = recentAlbums.recentAlbumPaths()

            val existingNames = deviceAlbums.mapTo(HashSet()) { it.name.lowercase() }
            val albums = (
                deviceAlbums + created
                    .filter { it.name.lowercase() !in existingNames }
                    .map { Album(it.name, AlbumNames.pathForNew(it.name), cover = null, count = 0) }
                ).sortedBy { it.name.lowercase() }
            val byPath = albums.associateBy { it.relativePath }
            val recent = recentPaths.mapNotNull { byPath[it] }

            // Only if the picker is still open for the same photo.
            if (picker?.item?.id == item.id) {
                picker = AlbumPickerState(item = item, loading = false, albums = albums, recent = recent)
                publish()
            }
        }
    }

    /** Closes the picker without queuing anything. */
    fun dismissAlbumPicker() {
        if (picker == null) return
        picker = null
        publish()
    }

    /**
     * "+ New album": returns the album to move to, or null if the name is not allowed.
     * If an album with that name already exists it is used instead of creating a duplicate.
     * A new name is remembered locally (Android has no empty folders in the gallery).
     */
    fun albumForNewName(rawName: String): Album? {
        if (AlbumNames.validate(rawName) != null) return null
        val name = AlbumNames.clean(rawName)
        picker?.albums?.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { return it }

        val album = Album(name, AlbumNames.pathForNew(name), cover = null, count = 0)
        val time = now()
        viewModelScope.launch { createdAlbumDao.insert(CreatedAlbum(name, time)) }
        return album
    }

    // -------------------------------------------------------------------------------------

    private fun publish() {
        var kept = 0
        var toDelete = 0
        var moved = 0
        var bytes = 0L
        for (entry in history) {
            when (entry.action) {
                Action.Keep -> kept++
                Action.Delete -> {
                    toDelete++
                    bytes += entry.item.size
                }
                is Action.Move -> moved++
            }
        }
        _state.value = SwipeUiState(
            loading = !loaded,
            cards = deck.take(CARDS_EXPOSED),
            remaining = deck.size,
            pendingCount = pendingCount,
            canUndo = history.isNotEmpty(),
            session = SessionStats(kept, toDelete, moved, bytes),
            emptyGallery = loaded && deck.isEmpty() && pendingCount == 0 && reviewedCount == 0,
            albumPicker = picker,
        )
    }

    companion object {
        const val PENDING_DELETE = "DELETE"
        const val PENDING_MOVE = "MOVE"
        private const val CARDS_EXPOSED = 4
    }
}
