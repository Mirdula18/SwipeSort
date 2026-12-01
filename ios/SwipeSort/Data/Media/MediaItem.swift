import Foundation
import Photos

/// One photo or video from the library. Metadata only - the image itself is loaded lazily.
nonisolated struct MediaItem: Identifiable, Hashable, Sendable {
    /// PHAsset.localIdentifier
    let id: String
    let isVideo: Bool
    /// When it was taken (creation date, else modification date).
    let date: Date
    let pixelWidth: Int
    let pixelHeight: Int
    /// Seconds (videos only).
    let duration: TimeInterval

    init(id: String, isVideo: Bool, date: Date, pixelWidth: Int = 0, pixelHeight: Int = 0, duration: TimeInterval = 0) {
        self.id = id
        self.isVideo = isVideo
        self.date = date
        self.pixelWidth = pixelWidth
        self.pixelHeight = pixelHeight
        self.duration = duration
    }

    init(asset: PHAsset) {
        self.init(
            id: asset.localIdentifier,
            isVideo: asset.mediaType == .video,
            date: asset.creationDate ?? asset.modificationDate ?? .distantPast,
            pixelWidth: asset.pixelWidth,
            pixelHeight: asset.pixelHeight,
            duration: asset.duration
        )
    }
}
