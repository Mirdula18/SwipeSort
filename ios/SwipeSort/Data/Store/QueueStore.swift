import Foundation
import OSLog
import SwiftData

/// Reads and writes the kept ("reviewed") photos and the pending queue in the local database.
/// Nothing here touches the photo library itself. Every change is saved at once, so it survives
/// the app being closed.
final class QueueStore {
    let context: ModelContext

    init(context: ModelContext) {
        self.context = context
    }

    // MARK: - Reading

    func reviewedIds() -> Set<String> {
        Set(((try? context.fetch(FetchDescriptor<ReviewedItem>())) ?? []).map(\.assetId))
    }

    func pendingIds() -> Set<String> {
        Set(((try? context.fetch(FetchDescriptor<PendingAction>())) ?? []).map(\.assetId))
    }

    /// Photos that must not appear in the swipe stack: kept + queued.
    func hiddenIds() -> Set<String> {
        reviewedIds().union(pendingIds())
    }

    func reviewedCount() -> Int {
        (try? context.fetchCount(FetchDescriptor<ReviewedItem>())) ?? 0
    }

    func pendingCount() -> Int {
        (try? context.fetchCount(FetchDescriptor<PendingAction>())) ?? 0
    }

    /// The queue, oldest first.
    func pending() -> [PendingAction] {
        let descriptor = FetchDescriptor<PendingAction>(sortBy: [SortDescriptor(\.queuedAt)])
        return (try? context.fetch(descriptor)) ?? []
    }

    // MARK: - Keep

    func keep(_ id: String, at date: Date) {
        deleteReviewed(id)
        context.insert(ReviewedItem(assetId: id, reviewedAt: date))
        save()
    }

    func unkeep(_ id: String) {
        deleteReviewed(id)
        save()
    }

    func clearReviewed() {
        try? context.delete(model: ReviewedItem.self)
        save()
    }

    // MARK: - Queue

    /// Queues [action] for its photo, replacing an older entry for the same photo.
    func queue(_ action: PendingAction) {
        deletePending(action.assetId)
        context.insert(action)
        save()
    }

    func unqueue(_ id: String) {
        deletePending(id)
        save()
    }

    func unqueue(_ ids: [String]) {
        for id in ids { deletePending(id) }
        save()
    }

    /// Fills in the size of a queued photo once it is known (sizes are read in the background).
    func setSizeIfQueued(_ id: String, bytes: Int64) {
        guard let row = pendingRow(id), row.sizeBytes == nil else { return }
        row.sizeBytes = bytes
        save()
    }

    // MARK: - Deleted log (stats only)

    func logDeleted(_ ids: [String], sizes: [String: Int64], at date: Date) {
        for id in ids {
            context.insert(DeletedLog(assetId: id, sizeBytes: sizes[id], deletedAt: date))
        }
        save()
    }

    // MARK: - New albums

    /// Album names the user created that don't exist in Photos yet (they are created at Apply time).
    func createdAlbums() -> [CreatedAlbum] {
        (try? context.fetch(FetchDescriptor<CreatedAlbum>(sortBy: [SortDescriptor(\.name)]))) ?? []
    }

    func addCreatedAlbum(_ name: String, at date: Date) {
        let lower = name.lowercased()
        guard !createdAlbums().contains(where: { $0.name.lowercased() == lower }) else { return }
        context.insert(CreatedAlbum(name: name, createdAt: date))
        save()
    }

    func removeCreatedAlbum(_ name: String) {
        let lower = name.lowercased()
        for album in createdAlbums() where album.name.lowercased() == lower {
            context.delete(album)
        }
        save()
    }

    // MARK: - Cleaning up

    /// Forgets kept / queued photos whose id is not in [existing] (deleted in another app).
    func forgetAll(except existing: Set<String>) {
        var removed = 0
        for item in (try? context.fetch(FetchDescriptor<ReviewedItem>())) ?? [] where !existing.contains(item.assetId) {
            context.delete(item)
            removed += 1
        }
        for item in (try? context.fetch(FetchDescriptor<PendingAction>())) ?? [] where !existing.contains(item.assetId) {
            context.delete(item)
            removed += 1
        }
        if removed > 0 {
            save()
            appLog.debug("Pruned \(removed) kept/queued entries for photos that no longer exist")
        }
    }

    func save() {
        do {
            try context.save()
        } catch {
            appLog.error("Could not save the database: \(error.localizedDescription)")
        }
    }

    // MARK: - Private

    private func pendingRow(_ id: String) -> PendingAction? {
        var descriptor = FetchDescriptor<PendingAction>(predicate: #Predicate { $0.assetId == id })
        descriptor.fetchLimit = 1
        return try? context.fetch(descriptor).first
    }

    private func deletePending(_ id: String) {
        let rows = (try? context.fetch(FetchDescriptor<PendingAction>(predicate: #Predicate { $0.assetId == id }))) ?? []
        for row in rows { context.delete(row) }
    }

    private func deleteReviewed(_ id: String) {
        let rows = (try? context.fetch(FetchDescriptor<ReviewedItem>(predicate: #Predicate { $0.assetId == id }))) ?? []
        for row in rows { context.delete(row) }
    }
}
