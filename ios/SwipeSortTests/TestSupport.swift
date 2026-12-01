import Foundation
import SwiftData
@testable import SwipeSort

/// A pretend photo library for tests: photos "1", "2", … where "1" is the newest.
@MainActor
final class FakeLibrary: MediaSource {
    var items: [MediaItem] = []
    var albums: [Album] = []
    /// Album ids each photo is already in.
    var albumsOfPhoto: [String: Set<String>] = [:]

    /// Adds [count] photos. Photo n is n days old.
    func photos(_ count: Int) {
        let now = Date(timeIntervalSince1970: 1_000_000_000)
        items = (0..<count).map { i in
            let n = i + 1
            return MediaItem(id: String(n), isVideo: false, date: now.addingTimeInterval(-Double(n) * 86_400))
        }
    }

    func loadUnreviewed(hidden: Set<String>) async -> [MediaItem] {
        items.filter { !hidden.contains($0.id) }
    }

    func changes() -> AsyncStream<Void> {
        AsyncStream { $0.finish() }
    }

    func loadAlbums() async -> [Album] { albums }

    func albumIdsContaining(_ id: String) async -> Set<String> { albumsOfPhoto[id] ?? [] }

    func itemsById(_ ids: [String]) async -> [String: MediaItem] {
        Dictionary(uniqueKeysWithValues: items.filter { ids.contains($0.id) }.map { ($0.id, $0) })
    }

    /// Test mode restriction (nil = none).
    var allowedIds: Set<String>?
    func testModeAllowedIds() async -> Set<String>? { allowedIds }
}

/// Records what would have been changed in the library.
@MainActor
final class FakeChanger: LibraryChanger {
    var added: [(albumId: String?, albumName: String, ids: [String])] = []
    var deleted: [[String]] = []
    /// Album names for which adding fails.
    var failingAlbums: Set<String> = []
    var deleteOutcome: DeleteOutcome = .deleted
    /// The order of calls: "add:<name>" / "delete".
    var calls: [String] = []

    func addToAlbum(albumId: String?, albumName: String, assetIds: [String]) async -> Bool {
        calls.append("add:\(albumName)")
        if failingAlbums.contains(albumName) { return false }
        added.append((albumId, albumName, assetIds))
        return true
    }

    func delete(assetIds: [String]) async -> DeleteOutcome {
        calls.append("delete")
        if deleteOutcome == .deleted { deleted.append(assetIds) }
        return deleteOutcome
    }
}

/// Photo n is n MB.
@MainActor
final class FakeSizes: SizeSource {
    func size(for id: String) async -> Int64? {
        Int64(id).map { $0 * 1_000_000 }
    }
}

/// A fresh database that only lives in memory.
@MainActor
func makeStore() -> QueueStore {
    let schema = Schema(AppSchema.models)
    let container = try! ModelContainer(
        for: schema,
        configurations: [ModelConfiguration(schema: schema, isStoredInMemoryOnly: true)]
    )
    return QueueStore(context: ModelContext(container))
}

/// Settings that are thrown away after the test.
@MainActor
func makeSettings() -> SettingsStore {
    SettingsStore(defaults: UserDefaults(suiteName: "test-\(UUID().uuidString)")!)
}

/// Lets queued background work (like size lookups) finish.
@MainActor
func settle() async {
    for _ in 0..<20 { await Task.yield() }
}
