import Foundation
import Photos

/// Reads the photo library with PhotoKit, off the main thread. Read-only: nothing here changes any photo.
nonisolated enum PhotoLibraryReader {

    /// All photos and videos the app may see, newest first.
    /// @param onlyAlbumTitled if set, only the items in the user album with this title (Test mode).
    static func loadAll(onlyAlbumTitled title: String? = nil) async -> [MediaItem] {
        await Task.detached(priority: .userInitiated) {
            fetchAll(onlyAlbumTitled: title)
        }.value
    }

    /// Which of [ids] still exist in the library.
    static func existingIds(_ ids: [String]) async -> Set<String> {
        await Task.detached(priority: .utility) {
            var found = Set<String>()
            var start = 0
            while start < ids.count {
                let chunk = Array(ids[start..<min(start + 500, ids.count)])
                PHAsset.fetchAssets(withLocalIdentifiers: chunk, options: nil)
                    .enumerateObjects { asset, _, _ in found.insert(asset.localIdentifier) }
                start += 500
            }
            return found
        }.value
    }

    /// Total number of photos and videos in the library (0 = nothing readable).
    static func libraryCount() -> Int {
        PHAsset.fetchAssets(with: mediaOptions()).count
    }

    /// The user's own album with this exact title, if any.
    static func findAlbum(titled title: String) -> PHAssetCollection? {
        let options = PHFetchOptions()
        options.predicate = NSPredicate(format: "title == %@", title)
        return PHAssetCollection.fetchAssetCollections(with: .album, subtype: .albumRegular, options: options)
            .firstObject
    }

    // MARK: - Private

    private static func mediaOptions() -> PHFetchOptions {
        let options = PHFetchOptions()
        options.predicate = NSPredicate(
            format: "mediaType == %d OR mediaType == %d",
            PHAssetMediaType.image.rawValue,
            PHAssetMediaType.video.rawValue
        )
        options.sortDescriptors = [NSSortDescriptor(key: "creationDate", ascending: false)]
        options.includeHiddenAssets = false
        return options
    }

    private static func fetchAll(onlyAlbumTitled title: String?) -> [MediaItem] {
        let options = mediaOptions()
        let result: PHFetchResult<PHAsset>
        if let title {
            guard let album = findAlbum(titled: title) else { return [] }
            result = PHAsset.fetchAssets(in: album, options: options)
        } else {
            result = PHAsset.fetchAssets(with: options)
        }
        var items: [MediaItem] = []
        items.reserveCapacity(result.count)
        result.enumerateObjects { asset, _, _ in
            items.append(MediaItem(asset: asset))
        }
        // Newest first by date taken (assets without a creation date use their modification date).
        items.sort { $0.date > $1.date }
        return items
    }
}

/// Tells SwipeSort when the photo library changes outside the app (new photo, deleted in Photos...).
nonisolated final class LibraryChangeObserver: NSObject, PHPhotoLibraryChangeObserver, Sendable {
    private let onChange: @Sendable () -> Void

    init(onChange: @escaping @Sendable () -> Void) {
        self.onChange = onChange
    }

    func photoLibraryDidChange(_ changeInstance: PHChange) {
        onChange()
    }
}
