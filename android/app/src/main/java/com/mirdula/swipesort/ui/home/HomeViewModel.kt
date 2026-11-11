package com.mirdula.swipesort.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mirdula.swipesort.data.media.MediaItem
import com.mirdula.swipesort.data.media.MediaRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val loading: Boolean = true,
    val count: Int = 0,
    val first: MediaItem? = null,
)

/** Temporary M1 screen logic: counts the gallery and exposes the first photo. Replaced by the swipe stack in M2. */
class HomeViewModel(private val repository: MediaRepository) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private var loadJob: Job? = null

    init {
        refresh()
        // Reload when the gallery changes outside the app (new photo taken, etc.).
        viewModelScope.launch {
            repository.changes().collect { refresh() }
        }
    }

    fun refresh() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val items = repository.loadUnreviewed()
            _state.update { HomeUiState(loading = false, count = items.size, first = items.firstOrNull()) }
        }
    }
}
