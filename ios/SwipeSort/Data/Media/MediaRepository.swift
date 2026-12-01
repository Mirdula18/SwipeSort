import Foundation
import OSLog
import Photos

/// What the screens need from the photo library. [MediaRepository] is the real one; tests use a fake.
protocol MediaSource: AnyObject {
    /// Photos/videos not kept and not queued (ids in [hidden] are left out), newest first.
    func loadUnreviewed(hidden: Set<String>) async -> [MediaItem]

    /// Emits when the library changes outside the app.
    func changes() -> AsyncStream<Void>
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
        for continuation in listeners.values {
            continuation.yield()
        }
    }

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
