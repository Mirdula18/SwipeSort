package com.mirdula.swipesort.ui.trash

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mirdula.swipesort.data.db.TrashedDao
import com.mirdula.swipesort.data.media.ConfirmKind
import com.mirdula.swipesort.data.media.ConfirmRequest
import com.mirdula.swipesort.data.media.MediaItem
import com.mirdula.swipesort.data.media.MediaSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TrashEntry(
    val item: MediaItem,
    val trashedAt: Long,
    /** Days until Android empties it from the trash (about 30 days after trashing). */
    val daysLeft: Int,
)

data class TrashUiState(
    val loading: Boolean = true,
    val entries: List<TrashEntry> = emptyList(),
    val totalBytes: Long = 0,
    val confirm: ConfirmRequest? = null,
    /** e.g. "Restored 3 photos" */
    val message: String? = null,
)

/** Photos SwipeSort moved to the Android system trash in the last 30 days, with Restore. */
class TrashViewModel(
    private val source: MediaSource,
    private val trashedDao: TrashedDao,
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _state = MutableStateFlow(TrashUiState())
    val state: StateFlow<TrashUiState> = _state.asStateFlow()

    private var nextToken = 1
    private var claimedToken = 0

    init {
        viewModelScope.launch { reload() }
    }

    private suspend fun reload() {
        val time = now()
        // Android empties its trash after ~30 days.
        trashedDao.deleteOlderThan(time - KEEP_MILLIS)
        var rows = trashedDao.all()

        // Drop photos that are no longer in the trash (restored or removed in another app).
        // Only when the trash listing clearly works; an empty answer proves nothing.
        val inTrash = source.trashedIds()
        if (inTrash.isNotEmpty()) {
            val gone = rows.filter { it.mediaId !in inTrash }.map { it.mediaId }
            if (gone.isNotEmpty()) {
                gone.chunked(500).forEach { trashedDao.deleteIds(it) }
                rows = rows.filter { it.mediaId in inTrash }
            }
        }

        val entries = rows.map { row ->
            TrashEntry(
                item = MediaItem(
                    id = row.mediaId,
                    isVideo = row.isVideo,
                    name = row.name,
                    mime = "",
                    dateTaken = row.trashedAt,
                    size = row.sizeBytes,
                    width = 0,
                    height = 0,
                    durationMs = 0,
                    bucketId = 0,
                    bucketName = "",
                    relativePath = "",
                ),
                trashedAt = row.trashedAt,
                daysLeft = (((row.trashedAt + KEEP_MILLIS) - time) / DAY_MILLIS).toInt().coerceAtLeast(0),
            )
        }
        _state.update {
            it.copy(loading = false, entries = entries, totalBytes = entries.sumOf { e -> e.item.size })
        }
    }

    fun restore(mediaId: Long) {
        val entry = _state.value.entries.firstOrNull { it.item.id == mediaId } ?: return
        request(listOf(entry.item))
    }

    fun restoreAll() {
        request(_state.value.entries.map { it.item }.take(MAX_PER_REQUEST))
    }

    private fun request(items: List<MediaItem>) {
        if (items.isEmpty() || _state.value.confirm != null) return
        _state.update { it.copy(confirm = ConfirmRequest(nextToken++, ConfirmKind.RESTORE, items), message = null) }
    }

    fun claimConfirm(token: Int): Boolean {
        if (_state.value.confirm?.token != token || claimedToken == token) return false
        claimedToken = token
        return true
    }

    /** Result of Android's dialog. Cancelled = nothing changes. */
    fun onConfirmResult(ok: Boolean) {
        val request = _state.value.confirm ?: return
        _state.update { it.copy(confirm = null) }
        if (!ok) return
        viewModelScope.launch {
            request.items.map { it.id }.chunked(500).forEach { trashedDao.deleteIds(it) }
            reload()
            val n = request.items.size
            _state.update {
                it.copy(message = if (n == 1) "Restored 1 photo" else "Restored $n photos")
            }
        }
    }

    fun messageShown() {
        _state.update { it.copy(message = null) }
    }

    companion object {
        const val DAY_MILLIS = 24L * 60 * 60 * 1000
        const val KEEP_MILLIS = 30 * DAY_MILLIS
        private const val MAX_PER_REQUEST = 500
    }
}
