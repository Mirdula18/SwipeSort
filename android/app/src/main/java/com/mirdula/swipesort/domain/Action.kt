package com.mirdula.swipesort.domain

/** What the user decided for one photo. (Move(album) is added with the album picker in M3.) */
sealed interface Action {
    /** Swipe right: never show this photo again. */
    data object Keep : Action

    /** Swipe left: put the photo in the pending queue. Nothing is deleted until Review -> Apply. */
    data object Delete : Action
}
