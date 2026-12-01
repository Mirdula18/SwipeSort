import Foundation
import OSLog
import Photos

/// What the screens need from the photo library. [MediaRepository] is the real one; tests use a fake.
protocol MediaSource: AnyObject {
    /// Photos/videos not kept and not queued (ids in [hidden] are left out), newest first.
    func loadUnreviewed(hidden: Set<String>) async -> [MediaItem]

    /// Emits when the library changes outside the app.
    func changes() -> AsyncStream<Void>

    /// The user's own albums with count and cover.
    func loadAlbums() async -> [Album]

    /// Ids of the user albums the photo is already in.
    func albumIdsContaining(_ id: String) async -> Set<String>

    /// Looks up photos by id (ids that no longer exist are simply missing from the result).
    func itemsById(_ ids: [String]) async -> [String: MediaItem]

    /// DEBUG Test mode: the only photo ids the app may touch (the SwipeSortTest album).
    /// nil = no restriction (Test mode off, and always in Release builds).
    func testModeAllowedIds() async -> Set<String>?

    /// Albums offered in the filter's "From album" list.
    func loadFilterAlbums() async -> [Album]

    /// Ids of the items in one album (for the album filter).
    func assetIds(inAlbum albumId: String) async -> Set<String>
}

/// Reads the library through PhotoKit. Read-only: nothing here deletes or changes any photo.
final class MediaRepository: MediaSource {
    private let settings: SettingsStore
    private var observer: LibraryChangeObserver?
    private var listeners: [UUID: AsyncStream<Void>.Continuation] = [:]

    init(settings: SettingsStore) {
        self.settings = settings
    }

    /// Album that Test mode limits the app to (DEBUG builds only).
    nonisolated static let testAlbumTitle = "SwipeSortTest"

    func loadUnreviewed(hidden: Set<String>) async -> [MediaItem] {
        let onlyAlbum = settings.testMode ? Self.testAlbumTitle : nil
        let all = await PhotoLibraryReader.loadAll(onlyAlbumTitled: onlyAlbum)
        let result = hidden.isEmpty ? all : all.filter { !hidden.contains($0.id) }
        appLog.debug("Library loaded: \(all.count) items, \(result.count) not reviewed yet\(onlyAlbum == nil ? "" : " (test mode)")")
        return result
    }

    func loadAlbums() async -> [Album] {
        await PhotoLibraryReader.loadAlbums()
    }

    func albumIdsContaining(_ id: String) async -> Set<String> {
        await PhotoLibraryReader.albumIdsContaining(id)
    }

    func loadFilterAlbums() async -> [Album] {
        await PhotoLibraryReader.loadFilterAlbums()
    }

    func assetIds(inAlbum albumId: String) async -> Set<String> {
        await PhotoLibraryReader.assetIds(inAlbum: albumId)
    }

    func itemsById(_ ids: [String]) async -> [String: MediaItem] {
        await PhotoLibraryReader.items(ids)
    }

    func testModeAllowedIds() async -> Set<String>? {
        #if DEBUG
        guard settings.testMode else { return nil }
        let items = await PhotoLibraryReader.loadAll(onlyAlbumTitled: Self.testAlbumTitle)
        return Set(items.map(\.id))
        #else
        return nil
        #endif
    }

    /// Starts listening for library changes. Call only once photo access was granted
    /// (registering earlier would make iOS ask for permission).
    func startObserving() {
        guard observer == nil else { return }
        let observer = LibraryChangeObserver { [weak self] in
            guard let self else { return }
            Task { @MainActor in self.broadcast() }
        }
        PHPhotoLibrary.shared().register(observer)
        self.observer = observer
    }

    func changes() -> AsyncStream<Void> {
        let id = UUID()
        // Only the newest change matters: several quick changes are handled as one reload.
        let (stream, continuation) = AsyncStream<Void>.makeStream(bufferingPolicy: .bufferingNewest(1))
        listeners[id] = continuation
        continuation.onTermination = { [weak self] _ in
            guard let self else { return }
            Task { @MainActor in self.listeners[id] = nil }
        }
        return stream
    }

    /// Manually signal a change (e.g. after the limited-access picker or Test mode changed).
    func broadcast() {
        forgetAlbumNames()
        for continuation in listeners.values {
            continuation.yield()
        }
    }

    /// Name of the first of the user's own albums that contains the photo (nil = in no album).
    /// Only asked for the cards on screen, never for the whole library.
    func albumName(for id: String) async -> String? {
        if let cached = albumNames[id] { return cached.name }
        let name = await Task.detached(priority: .utility) { () -> String? in
            guard let asset = PHAsset.fetchAssets(withLocalIdentifiers: [id], options: nil).firstObject else { return nil }
            var found: String?
            PHAssetCollection.fetchAssetCollectionsContaining(asset, with: .album, options: nil)
                .enumerateObjects { collection, _, stop in
                    if collection.assetCollectionSubtype == .albumRegular {
                        found = collection.localizedTitle
                        stop.pointee = true
                    }
                }
            return found
        }.value
        if albumNames.count > 300 { albumNames.removeAll() }
        albumNames[id] = CachedName(name: name)
        return name
    }

    /// Album names can change (photo added to an album); forget them when the library changes.
    func forgetAlbumNames() {
        albumNames.removeAll()
    }

    private struct CachedName { let name: String? }
    private var albumNames: [String: CachedName] = [:]

    /// Forgets kept/queued photos that no longer exist (deleted in another app).
    /// Call only with FULL access: with limited access, photos the app can't see would wrongly look missing.
    func pruneMissing(queue: QueueStore) async {
        let tracked = Array(queue.hiddenIds())
        guard !tracked.isEmpty else { return }
        let total = await Task.detached { PhotoLibraryReader.libraryCount() }.value
        guard total > 0 else { return } // library not readable right now: do nothing
        let existing = await PhotoLibraryReader.existingIds(tracked)
        queue.forgetAll(except: existing)
    }
}
