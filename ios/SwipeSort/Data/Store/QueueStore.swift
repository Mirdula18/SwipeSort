import Foundation
import OSLog
import SwiftData

/// Reads and writes the kept ("reviewed") photos and the pending queue in the local database.
/// Nothing here touches the photo library itself.
final class QueueStore {
    let context: ModelContext

    init(context: ModelContext) {
        self.context = context
    }

    func reviewedIds() -> Set<String> {
        let items = (try? context.fetch(FetchDescriptor<ReviewedItem>())) ?? []
        return Set(items.map(\.assetId))
    }

    func pendingIds() -> Set<String> {
        let items = (try? context.fetch(FetchDescriptor<PendingAction>())) ?? []
        return Set(items.map(\.assetId))
    }

    /// Photos that must not appear in the swipe stack: kept + queued.
    func hiddenIds() -> Set<String> {
        reviewedIds().union(pendingIds())
    }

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
}
