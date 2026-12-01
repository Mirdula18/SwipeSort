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

    /// The photos with these ids that still exist, by id.
    static func items(_ ids: [String]) async -> [String: MediaItem] {
        await Task.detached(priority: .userInitiated) {
            var found: [String: MediaItem] = [:]
            var start = 0
            while start < ids.count {
                let chunk = Array(ids[start..<min(start + 500, ids.count)])
                PHAsset.fetchAssets(withLocalIdentifiers: chunk, options: nil)
                    .enumerateObjects { asset, _, _ in found[asset.localIdentifier] = MediaItem(asset: asset) }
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

    /// The user's own albums (the ones made in Photos), with photo/video count and newest item as cover.
    static func loadAlbums() async -> [Album] {
        await Task.detached(priority: .userInitiated) {
            var albums: [Album] = []
            let collections = PHAssetCollection.fetchAssetCollections(with: .album, subtype: .albumRegular, options: nil)
            collections.enumerateObjects { collection, _, _ in
                let assets = PHAsset.fetchAssets(in: collection, options: mediaOptions())
                albums.append(Album(
                    albumId: collection.localIdentifier,
                    name: collection.localizedTitle ?? "Untitled",
                    coverId: assets.firstObject?.localIdentifier,
                    count: assets.count
                ))
            }
            return albums
        }.value
    }

    /// Albums for the filter's "From album": the user's own albums plus iPhone's ready-made ones
    /// (Screenshots, Selfies, Favourites, Videos, Live Photos), only those with items in them.
    static func loadFilterAlbums() async -> [Album] {
        let own = await loadAlbums()
        let smart = await Task.detached(priority: .userInitiated) { () -> [Album] in
            let subtypes: [PHAssetCollectionSubtype] = [
                .smartAlbumScreenshots, .smartAlbumSelfPortraits, .smartAlbumFavorites,
                .smartAlbumVideos, .smartAlbumLivePhotos,
            ]
            var albums: [Album] = []
            for subtype in subtypes {
                PHAssetCollection.fetchAssetCollections(with: .smartAlbum, subtype: subtype, options: nil)
                    .enumerateObjects { collection, _, _ in
                        let assets = PHAsset.fetchAssets(in: collection, options: mediaOptions())
                        albums.append(Album(
                            albumId: collection.localIdentifier,
                            name: collection.localizedTitle ?? "Album",
                            coverId: assets.firstObject?.localIdentifier,
                            count: assets.count
                        ))
                    }
            }
            return albums
        }.value
        return (smart + own.sorted { $0.name.lowercased() < $1.name.lowercased() }).filter { $0.count > 0 }
    }

    /// Ids of all photos and videos in one album.
    static func assetIds(inAlbum albumId: String) async -> Set<String> {
        await Task.detached(priority: .userInitiated) {
            guard let album = PHAssetCollection.fetchAssetCollections(withLocalIdentifiers: [albumId], options: nil).firstObject
            else { return [] }
            var ids = Set<String>()
            PHAsset.fetchAssets(in: album, options: mediaOptions())
                .enumerateObjects { asset, _, _ in ids.insert(asset.localIdentifier) }
            return ids
        }.value
    }

    /// Ids of the user albums that already contain the photo.
    static func albumIdsContaining(_ id: String) async -> Set<String> {
        await Task.detached(priority: .userInitiated) {
            guard let asset = PHAsset.fetchAssets(withLocalIdentifiers: [id], options: nil).firstObject else { return [] }
            var ids = Set<String>()
            PHAssetCollection.fetchAssetCollectionsContaining(asset, with: .album, options: nil)
                .enumerateObjects { collection, _, _ in
                    if collection.assetCollectionSubtype == .albumRegular { ids.insert(collection.localIdentifier) }
                }
            return ids
        }.value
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
