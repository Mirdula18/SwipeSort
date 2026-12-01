import Foundation
import Observation

/// "Kept · Undo" message shown for 4 seconds after each action.
struct UndoToast: Identifiable, Equatable {
    let id = UUID()
    let text: String

    init(action: Action) {
        text = switch action {
        case .keep: "Kept"
        case .delete: "Marked to delete"
        case .move(_, let albumName): "Moved to \(albumName)"
        }
    }
}

/// The album picker sheet, open for [item].
struct AlbumPickerState: Identifiable {
    let item: MediaItem
    var loading = true
    /// The user's albums + new ones created here that are still empty, alphabetical.
    var albums: [Album] = []
    /// The last 3 albums used, most recent first.
    var recent: [Album] = []
    /// Albums the photo is already in (shown but disabled).
    var currentAlbumIds: Set<String> = []

    var id: String { item.id }

    func isCurrent(_ album: Album) -> Bool {
        album.albumId.map { currentAlbumIds.contains($0) } ?? false
    }
}

extension Array {
    subscript(safe index: Int) -> Element? {
        indices.contains(index) ? self[index] : nil
    }
}

/// The swipe stack's brain: which photo is on top, the keep / delete / move queue, and undo.
/// Port of android/.../ui/swipe/SwipeViewModel.kt.
///
/// A swipe NEVER deletes or moves anything. Keep is stored as "reviewed", Delete and Move in the
/// pending queue; photos are only touched later from the Review screen.
@Observable
final class SwipeViewModel {
    private(set) var loading = true
    /// The next few cards, top card first (3 are drawn, the 4th is only pre-loaded).
    private(set) var cards: [MediaItem] = []
    /// "N left"
    private(set) var remaining = 0
    /// Photos waiting in the pending queue: deletes + moves (all sessions).
    private(set) var pendingCount = 0
    private(set) var canUndo = false
    private(set) var session = SessionStats()
    /// True when the library has no photos at all (as opposed to "all reviewed").
    private(set) var emptyGallery = false
    /// Known file sizes (decision D2), by photo id.
    private(set) var sizes: [String: Int64] = [:]
    /// The current "… · Undo" message, if any.
    var toast: UndoToast?
    /// Not nil while the album picker is open.
    private(set) var albumPicker: AlbumPickerState?

    private struct Entry {
        let item: MediaItem
        let action: Action
    }

    @ObservationIgnored private let source: MediaSource
    @ObservationIgnored private let store: QueueStore
    @ObservationIgnored private let sizeSource: SizeSource
    @ObservationIgnored private let settings: SettingsStore
    @ObservationIgnored private let now: () -> Date

    /// Everything not yet kept or queued, as last read from the library.
    @ObservationIgnored private var base: [MediaItem] = []
    /// Ids acted on since [base] was read.
    @ObservationIgnored private var removed = Set<String>()
    /// The ordered stack; cards before [head] are gone.
    @ObservationIgnored private var deck: [MediaItem] = []
    @ObservationIgnored private var head = 0
    /// Undo stack. Session only (in memory).
    @ObservationIgnored private var history: [Entry] = []

    @ObservationIgnored private var loaded = false
    @ObservationIgnored private var reviewedCount = 0
    /// Goes up on every action/undo, so a reload that raced with a swipe is done again.
    @ObservationIgnored private var mutations = 0
    @ObservationIgnored private var refreshGeneration = 0
    @ObservationIgnored private var sizeRequests = Set<String>()

    static let cardsExposed = 4

    init(
        source: MediaSource,
        store: QueueStore,
        sizes: SizeSource,
        settings: SettingsStore,
        now: @escaping () -> Date = Date.init
    ) {
        self.source = source
        self.store = store
        self.sizeSource = sizes
        self.settings = settings
        self.now = now
    }

    /// Reads the library again (start-up, library changed, access changed, Test mode changed).
    func refresh() async {
        refreshGeneration += 1
        let generation = refreshGeneration
        while true {
            let startedAt = mutations
            let items = await source.loadUnreviewed(hidden: store.hiddenIds())
            // A newer refresh started meanwhile: let that one finish the job.
            guard generation == refreshGeneration else { return }
            if startedAt == mutations {
                base = items
                removed.removeAll()
                rebuildDeck()
                pendingCount = store.pendingCount()
                reviewedCount = store.reviewedCount()
                loaded = true
                // The photo the picker was opened for may be gone now.
                if let picker = albumPicker, picker.item.id != deck[safe: head]?.id {
                    albumPicker = nil
                }
                publish()
                return
            }
            // The user swiped while we were loading: load again so that card is not shown twice.
        }
    }

    /// Applies [action] to the top card. Called after the card has flown off the screen.
    func act(_ action: Action) {
        guard head < deck.count else { return }
        let item = deck[head]
        head += 1
        history.append(Entry(item: item, action: action))
        removed.insert(item.id)
        mutations += 1
        albumPicker = nil

        let time = now()
        switch action {
        case .keep:
            reviewedCount += 1
            store.keep(item.id, at: time)
        case .delete:
            pendingCount += 1
            store.queue(PendingAction(assetId: item.id, kind: PendingAction.delete, sizeBytes: sizes[item.id], queuedAt: time))
        case .move(let albumId, let albumName):
            pendingCount += 1
            store.queue(PendingAction(
                assetId: item.id,
                kind: PendingAction.move,
                targetAlbumId: albumId,
                targetAlbumName: albumName,
                sizeBytes: sizes[item.id],
                queuedAt: time
            ))
            settings.addRecentAlbum(albumId ?? Album.newKey(albumName))
        }
        publish()
        toast = UndoToast(action: action)
    }

    // MARK: - Album picker

    /// Opens the album picker for the top card (touch and hold, or the album button).
    func openAlbumPicker() {
        guard let item = deck[safe: head], albumPicker?.item.id != item.id else { return }
        albumPicker = AlbumPickerState(item: item)
        Task {
            let deviceAlbums = await source.loadAlbums()
            let currentIds = await source.albumIdsContaining(item.id)
            let existingNames = Set(deviceAlbums.map { $0.name.lowercased() })
            let created = store.createdAlbums()
                .filter { !existingNames.contains($0.name.lowercased()) }
                .map { Album(albumId: nil, name: $0.name, coverId: nil, count: 0) }
            let albums = (deviceAlbums + created).sorted { $0.name.lowercased() < $1.name.lowercased() }
            let byKey = Dictionary(albums.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
            let recent = settings.recentAlbumKeys.compactMap { byKey[$0] }
            // Only if the picker is still open for the same photo.
            if albumPicker?.item.id == item.id {
                albumPicker = AlbumPickerState(item: item, loading: false, albums: albums, recent: recent, currentAlbumIds: currentIds)
            }
        }
    }

    /// Closes the picker without queuing anything.
    func dismissAlbumPicker() {
        albumPicker = nil
    }

    /// "+ New album": the album to move to, or nil if the name is not allowed.
    /// If an album with that name already exists (any capitals) it is used instead of creating a duplicate.
    /// A new name is remembered locally until Apply creates the album.
    func albumForNewName(_ raw: String) -> Album? {
        guard AlbumNames.validate(raw) == nil else { return nil }
        let name = AlbumNames.clean(raw)
        if let existing = albumPicker?.albums.first(where: { $0.name.lowercased() == name.lowercased() }) {
            return existing
        }
        store.addCreatedAlbum(name, at: now())
        return Album(albumId: nil, name: name, coverId: nil, count: 0)
    }

    /// Takes back the last action: the card returns to the top and its stored entry is removed.
    func undo() {
        guard let entry = history.popLast() else { return }
        mutations += 1
        albumPicker = nil
        let id = entry.item.id
        // The card may already be back in the deck (e.g. after "Reset reviewed photos").
        if let index = deck[head...].firstIndex(where: { $0.id == id }) {
            deck.remove(at: index)
        }
        if head > 0 {
            head -= 1
            deck[head] = entry.item
        } else {
            deck.insert(entry.item, at: 0)
        }
        removed.remove(id)
        if !base.contains(where: { $0.id == id }) { base.insert(entry.item, at: 0) }

        switch entry.action {
        case .keep:
            reviewedCount = max(0, reviewedCount - 1)
            store.unkeep(id)
        case .delete, .move:
            pendingCount = max(0, pendingCount - 1)
            store.unqueue(id)
        }
        publish()
        toast = nil
    }

    // MARK: - Private

    private func rebuildDeck() {
        deck = removed.isEmpty ? base : base.filter { !removed.contains($0.id) }
        head = 0
    }

    private func publish() {
        var stats = SessionStats()
        for entry in history {
            switch entry.action {
            case .keep: stats.kept += 1
            case .delete:
                stats.toDelete += 1
                stats.bytesToFree += sizes[entry.item.id] ?? 0
            case .move: stats.moved += 1
            }
        }
        let end = min(head + Self.cardsExposed, deck.count)
        cards = head < end ? Array(deck[head..<end]) : []
        remaining = deck.count - head
        canUndo = !history.isEmpty
        session = stats
        emptyGallery = loaded && base.isEmpty && pendingCount == 0 && reviewedCount == 0
        loading = !loaded
        requestSizes()
    }

    /// Reads the file sizes of the cards on screen in the background.
    private func requestSizes() {
        for item in cards where sizes[item.id] == nil && !sizeRequests.contains(item.id) {
            sizeRequests.insert(item.id)
            Task { [weak self, sizeSource] in
                guard let bytes = await sizeSource.size(for: item.id), let self else { return }
                self.sizes[item.id] = bytes
                self.store.setSizeIfQueued(item.id, bytes: bytes)
                if self.history.contains(where: { $0.item.id == item.id }) { self.publish() }
            }
        }
    }
}
