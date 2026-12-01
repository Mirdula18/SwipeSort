import Foundation

/// What the user decided for one photo (android/.../domain/Action.kt).
enum Action: Equatable, Sendable {
    /// Swipe right: never show this photo again.
    case keep
    /// Swipe left: put the photo in the pending queue. Nothing is deleted until Review → Apply.
    case delete
    /// Touch and hold → album: queue adding the photo to that album. Nothing changes until Review → Apply.
    /// [albumId] is nil for a new album that is created at Apply time.
    case move(albumId: String?, albumName: String)
}

/// Numbers for the "All caught up" screen. Counts only what was done since the app was opened.
struct SessionStats: Equatable {
    var kept = 0
    var toDelete = 0
    var moved = 0
    var bytesToFree: Int64 = 0
}
