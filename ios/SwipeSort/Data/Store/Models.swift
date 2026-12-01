import Foundation
import SwiftData

// Local database (SwiftData). Mirrors the Android Room tables in android/.../data/db/Entities.kt.
// Photo ids are PHAsset.localIdentifier strings.

/// A photo the user chose to KEEP. It is never shown again unless "Reset reviewed photos" is used.
@Model
final class ReviewedItem {
    @Attribute(.unique) var assetId: String
    var reviewedAt: Date

    init(assetId: String, reviewedAt: Date) {
        self.assetId = assetId
        self.reviewedAt = reviewedAt
    }
}

/// A queued DELETE or MOVE. Nothing happens to the photo until the user applies it on the Review screen.
/// One entry per photo: a newer action replaces the older one.
@Model
final class PendingAction {
    @Attribute(.unique) var assetId: String
    /// "delete" or "move"
    var kind: String
    /// The album's PHAssetCollection id, or nil for a new album that is created at Apply time.
    var targetAlbumId: String?
    var targetAlbumName: String?
    var sizeBytes: Int64?
    var queuedAt: Date

    init(
        assetId: String,
        kind: String,
        targetAlbumId: String? = nil,
        targetAlbumName: String? = nil,
        sizeBytes: Int64? = nil,
        queuedAt: Date
    ) {
        self.assetId = assetId
        self.kind = kind
        self.targetAlbumId = targetAlbumId
        self.targetAlbumName = targetAlbumName
        self.sizeBytes = sizeBytes
        self.queuedAt = queuedAt
    }

    static let delete = "delete"
    static let move = "move"
}

/// An album name the user created that has no photos in it yet (it is created for real at Apply time).
@Model
final class CreatedAlbum {
    @Attribute(.unique) var name: String
    var createdAt: Date

    init(name: String, createdAt: Date) {
        self.name = name
        self.createdAt = createdAt
    }
}

/// A photo SwipeSort deleted (it went to Recently Deleted). Only used for stats.
@Model
final class DeletedLog {
    var assetId: String
    var sizeBytes: Int64?
    var deletedAt: Date

    init(assetId: String, sizeBytes: Int64?, deletedAt: Date) {
        self.assetId = assetId
        self.sizeBytes = sizeBytes
        self.deletedAt = deletedAt
    }
}

/// Remembered file sizes (decision D2), so "Largest first" doesn't have to read every photo again.
@Model
final class SizeCache {
    @Attribute(.unique) var assetId: String
    var bytes: Int64
    var modified: Date

    init(assetId: String, bytes: Int64, modified: Date) {
        self.assetId = assetId
        self.bytes = bytes
        self.modified = modified
    }
}

enum AppSchema {
    static let models: [any PersistentModel.Type] = [
        ReviewedItem.self, PendingAction.self, CreatedAlbum.self, DeletedLog.self, SizeCache.self,
    ]
}
