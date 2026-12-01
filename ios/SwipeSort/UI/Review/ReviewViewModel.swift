import Foundation
import Observation

/// Photos queued to go into one album.
struct MoveGroup: Identifiable, Equatable {
    /// Album id, or "new:<name>" for an album created at Apply time.
    let id: String
    let albumId: String?
    let albumName: String
    let items: [MediaItem]
}

/// What Apply did.
struct ApplyResult: Equatable {
    var deleted = 0
    var moved = 0
    var freedBytes: Int64 = 0
    /// Photos that could not be added to their album (they are dropped from the queue).
    var failed: [String] = []
    /// The user cancelled iOS's delete dialog: the deletes are still queued.
    var cancelled = false
    /// iOS could not delete (not cancelled): the deletes are still queued.
    var deleteFailed = false
}

/// Review & apply: the only place where queued deletes and album changes are really carried out.
/// Port of android/.../ui/review/ReviewViewModel.kt.
///
/// Order: album additions first (iOS shows no dialog for these; nothing is ever removed from an
/// album), then ONE delete request for the whole batch, which iOS always confirms with its own dialog.
@Observable
final class ReviewViewModel {
    private(set) var loading = true
    private(set) var deletes: [MediaItem] = []
    /// Known total size of the deletes (decision D2: shown with "≈").
    private(set) var deleteBytes: Int64 = 0
    /// True if the size of some deletes is unknown.
    private(set) var sizeIncomplete = false
    private(set) var moveGroups: [MoveGroup] = []
    private(set) var applying = false
    /// e.g. "Adding 3 of 12 to albums…"
    private(set) var progress: String?
    var result: ApplyResult?
    /// DEBUG Test mode: queued photos outside SwipeSortTest that are hidden here and never touched.
    private(set) var hiddenByTestMode = 0

    var moveCount: Int { moveGroups.reduce(0) { $0 + $1.items.count } }
    var total: Int { deletes.count + moveCount }

    @ObservationIgnored private let source: MediaSource
    @ObservationIgnored private let store: QueueStore
    @ObservationIgnored private let changer: LibraryChanger
    @ObservationIgnored private let settings: SettingsStore
    @ObservationIgnored private let now: () -> Date
    @ObservationIgnored private var sizes: [String: Int64] = [:]

    init(
        source: MediaSource,
        store: QueueStore,
        changer: LibraryChanger,
        settings: SettingsStore,
        now: @escaping () -> Date = Date.init
    ) {
        self.source = source
        self.store = store
        self.changer = changer
        self.settings = settings
        self.now = now
    }

    func reload() async {
        let rows = store.pending()
        let ids = rows.map(\.assetId)
        let items = await source.itemsById(ids)

        // Photos that disappeared meanwhile (deleted in another app) are dropped from the queue.
        let gone = ids.filter { items[$0] == nil }
        if !gone.isEmpty { store.unqueue(gone) }

        let allowed = await source.testModeAllowedIds()
        let visible = rows.filter { row in
            items[row.assetId] != nil && (allowed?.contains(row.assetId) ?? true)
        }
        hiddenByTestMode = rows.count - gone.count - visible.count

        sizes = [:]
        for row in visible {
            if let bytes = row.sizeBytes { sizes[row.assetId] = bytes }
        }
        deletes = visible
            .filter { $0.kind == PendingAction.delete }
            .compactMap { items[$0.assetId] }

        var groups: [String: MoveGroup] = [:]
        for row in visible where row.kind == PendingAction.move {
            guard let item = items[row.assetId] else { continue }
            let name = row.targetAlbumName ?? "Album"
            let key = row.targetAlbumId ?? Album.newKey(name)
            let old = groups[key]
            groups[key] = MoveGroup(id: key, albumId: row.targetAlbumId, albumName: old?.albumName ?? name,
                                    items: (old?.items ?? []) + [item])
        }
        moveGroups = groups.values.sorted { $0.albumName.lowercased() < $1.albumName.lowercased() }

        deleteBytes = deletes.reduce(0) { $0 + (sizes[$1.id] ?? 0) }
        sizeIncomplete = deletes.contains { sizes[$0.id] == nil }
        loading = false
    }

    /// Tap on a thumbnail: take the photo out of the queue. It goes back into the swipe stack.
    func unmark(_ id: String) async {
        guard !applying else { return }
        store.unqueue(id)
        await reload()
    }

    /// Album additions first, then one delete request (iOS asks the user to confirm it).
    func apply() async {
        guard !applying, !loading, total > 0 else { return }
        applying = true
        result = nil
        var outcome = ApplyResult()

        // ---- 1. Album additions ----------------------------------------------------
        let totalMoves = moveCount
        var done = 0
        for group in moveGroups {
            progress = "Adding \(done + 1) of \(totalMoves) to albums…"
            let ids = group.items.map(\.id)
            if await changer.addToAlbum(albumId: group.albumId, albumName: group.albumName, assetIds: ids) {
                outcome.moved += ids.count
                // The album exists for real now; no need to remember it separately.
                if group.albumId == nil { store.removeCreatedAlbum(group.albumName) }
            } else {
                outcome.failed += group.items.map(Self.label)
            }
            done += ids.count
            // Done or failed: either way it leaves the queue.
            store.unqueue(ids)
        }

        // ---- 2. Deletes: ONE iOS confirmation for the whole batch ------------------
        if !deletes.isEmpty {
            progress = "Waiting for your confirmation…"
            let ids = deletes.map(\.id)
            switch await changer.delete(assetIds: ids) {
            case .deleted:
                store.unqueue(ids)
                store.logDeleted(ids, sizes: sizes, at: now())
                outcome.deleted = ids.count
                outcome.freedBytes = ids.reduce(0) { $0 + (sizes[$1] ?? 0) }
            case .cancelled:
                outcome.cancelled = true
            case .failed:
                outcome.deleteFailed = true
            }
        }

        if outcome.deleted > 0 || outcome.moved > 0 {
            settings.addStats(deleted: outcome.deleted, moved: outcome.moved, freedBytes: outcome.freedBytes)
        }
        await reload()
        applying = false
        progress = nil
        result = outcome
    }

    /// How a photo is named in the "could not be changed" list (iOS has no public file names).
    static func label(_ item: MediaItem) -> String {
        "\(item.isVideo ? "Video" : "Photo") from \(Format.date(item.date))"
    }
}
