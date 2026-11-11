package com.mirdula.swipesort.domain

/** What the user decided for one photo. */
sealed interface Action {
    /** Swipe right: never show this photo again. */
    data object Keep : Action

    /** Swipe left: put the photo in the pending queue. Nothing is deleted until Review -> Apply. */
    data object Delete : Action

    /** Touch and hold -> album: queue a move into that album (folder). Nothing moves until Review -> Apply. */
    data class Move(val albumName: String, val relativePath: String) : Action
}
