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

    private struct Entry {
        let item: MediaItem
        let action: Action
    }

    @ObservationIgnored private let source: MediaSource
    @ObservationIgnored private let store: QueueStore
    @ObservationIgnored private let sizeSource: SizeSource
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

    init(source: MediaSource, store: QueueStore, sizes: SizeSource, now: @escaping () -> Date = Date.init) {
        self.source = source
        self.store = store
        self.sizeSource = sizes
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
        }
        publish()
        toast = UndoToast(action: action)
    }

    /// Takes back the last action: the card returns to the top and its stored entry is removed.
    func undo() {
        guard let entry = history.popLast() else { return }
        mutations += 1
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
