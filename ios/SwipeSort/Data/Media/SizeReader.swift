import Foundation
import OSLog
import Photos
import SwiftData

/// Gives file sizes of photos, when they can be found out.
protocol SizeSource: AnyObject {
    /// All sizes known so far.
    var known: [String: Int64] { get }
    func size(for id: String) async -> Int64?
    /// Reads the sizes of [ids] that are not known yet (for "Largest first").
    func measure(_ ids: [String], progress: @escaping (Int, Int) -> Void) async
}

/// Decision D2: iOS has no official "file size" for photos. Like most photo apps, SwipeSort reads the
/// size PhotoKit keeps for each file (`PHAssetResource`, key "fileSize"). It is shown with "≈".
/// If it can't be read, the size is simply not shown. Sizes are remembered in the database
/// (`SizeCache`), so "Largest first" only has to measure a photo once.
final class SizeIndex: SizeSource {
    private(set) var known: [String: Int64] = [:]
    private let context: ModelContext?

    init(context: ModelContext?) {
        self.context = context
        if let context {
            for row in (try? context.fetch(FetchDescriptor<SizeCache>())) ?? [] {
                known[row.assetId] = row.bytes
            }
        }
    }

    func size(for id: String) async -> Int64? {
        if let bytes = known[id] { return bytes }
        let bytes = await Task.detached(priority: .utility) { Self.read(id) }.value
        if let bytes { remember([id: bytes]) }
        return bytes
    }

    func measure(_ ids: [String], progress: @escaping (Int, Int) -> Void) async {
        let missing = ids.filter { known[$0] == nil }
        guard !missing.isEmpty else { return }
        var done = 0
        var start = 0
        while start < missing.count, !Task.isCancelled {
            let chunk = Array(missing[start..<min(start + 200, missing.count)])
            let found = await Task.detached(priority: .userInitiated) { () -> [String: Int64] in
                var sizes: [String: Int64] = [:]
                for id in chunk {
                    if let bytes = Self.read(id) { sizes[id] = bytes }
                }
                return sizes
            }.value
            remember(found)
            done += chunk.count
            progress(done, missing.count)
            start += 200
        }
        appLog.debug("Measured \(done) photo sizes")
    }

    private func remember(_ sizes: [String: Int64]) {
        guard !sizes.isEmpty else { return }
        let now = Date()
        for (id, bytes) in sizes {
            known[id] = bytes
            context?.insert(SizeCache(assetId: id, bytes: bytes, modified: now))
        }
        try? context?.save()
    }

    /// Sum of the files that make up the photo (a Live Photo has a picture and a short video).
    nonisolated static func read(_ id: String) -> Int64? {
        guard let asset = PHAsset.fetchAssets(withLocalIdentifiers: [id], options: nil).firstObject else { return nil }
        var total: Int64 = 0
        for resource in PHAssetResource.assetResources(for: asset) {
            if let number = resource.value(forKey: "fileSize") as? NSNumber {
                total += number.int64Value
            }
        }
        return total > 0 ? total : nil
    }
}
