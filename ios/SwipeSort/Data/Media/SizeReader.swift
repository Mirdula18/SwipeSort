import Foundation
import Photos

/// Gives the file size of a photo, when it can be found out.
protocol SizeSource: AnyObject {
    func size(for id: String) async -> Int64?
}

/// Decision D2: iOS has no official "file size" for photos. Like most photo apps, SwipeSort reads the
/// size PhotoKit keeps for each file (`PHAssetResource`, key "fileSize"). It is shown with "≈".
/// If it can't be read, the size is simply not shown.
final class PhotoSizeReader: SizeSource {
    private var cache: [String: Int64] = [:]

    func size(for id: String) async -> Int64? {
        if let cached = cache[id] { return cached }
        let bytes = await Task.detached(priority: .utility) { Self.read(id) }.value
        if let bytes { cache[id] = bytes }
        return bytes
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
