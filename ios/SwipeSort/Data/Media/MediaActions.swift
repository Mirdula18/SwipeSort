import Foundation
import OSLog
import Photos

/// Result of asking iOS to delete photos.
enum DeleteOutcome: Equatable {
    /// iOS showed its dialog, the user confirmed, the photos are in Recently Deleted.
    case deleted
    /// The user tapped "Don't Allow" / Cancel in iOS's dialog. Nothing changed.
    case cancelled
    /// Something else went wrong. Nothing changed.
    case failed
}

/// Changes the photo library. [MediaActions] is the real one; tests use a fake.
protocol LibraryChanger: AnyObject {
    /// Adds photos to an album (creating it first if [albumId] is nil and no album has that name).
    /// Never removes a photo from any album (decision D1 = add-only).
    func addToAlbum(albumId: String?, albumName: String, assetIds: [String]) async -> Bool

    /// Deletes photos. iOS ALWAYS shows its own confirmation dialog for this; the photos go to
    /// Recently Deleted (about 30 days).
    func delete(assetIds: [String]) async -> DeleteOutcome
}

/// The ONLY place in SwipeSort that changes the user's photo library.
/// Everything goes through PhotoKit (`PHPhotoLibrary.performChanges`). No files, no paths.
final class MediaActions: LibraryChanger {

    func addToAlbum(albumId: String?, albumName: String, assetIds: [String]) async -> Bool {
        guard !assetIds.isEmpty else { return true }
        do {
            let targetId = try await albumIdCreatingIfNeeded(albumId: albumId, name: albumName)
            try await PHPhotoLibrary.shared().performChanges {
                guard let album = PHAssetCollection.fetchAssetCollections(withLocalIdentifiers: [targetId], options: nil).firstObject,
                      let request = PHAssetCollectionChangeRequest(for: album) else { return }
                let assets = PHAsset.fetchAssets(withLocalIdentifiers: assetIds, options: nil)
                request.addAssets(assets)
            }
            appLog.debug("Added \(assetIds.count) photos to album \(albumName)")
            return true
        } catch {
            appLog.error("Adding photos to \(albumName) failed: \(error.localizedDescription)")
            return false
        }
    }

    func delete(assetIds: [String]) async -> DeleteOutcome {
        guard !assetIds.isEmpty else { return .deleted }
        do {
            try await PHPhotoLibrary.shared().performChanges {
                let assets = PHAsset.fetchAssets(withLocalIdentifiers: assetIds, options: nil)
                PHAssetChangeRequest.deleteAssets(assets)
            }
            appLog.debug("Deleted \(assetIds.count) photos (now in Recently Deleted)")
            return .deleted
        } catch {
            let nsError = error as NSError
            if nsError.domain == PHPhotosErrorDomain && nsError.code == PHPhotosError.userCancelled.rawValue {
                appLog.debug("Delete cancelled in the iOS dialog")
                return .cancelled
            }
            appLog.error("Delete failed: \(error.localizedDescription)")
            return .failed
        }
    }

    /// The album to add to: the given one if it still exists, else one with the same name
    /// (any capitals), else a newly created album.
    private func albumIdCreatingIfNeeded(albumId: String?, name: String) async throws -> String {
        if let albumId,
           PHAssetCollection.fetchAssetCollections(withLocalIdentifiers: [albumId], options: nil).firstObject != nil {
            return albumId
        }
        if let existing = Self.userAlbum(named: name) {
            return existing.localIdentifier
        }
        let created = IdBox()
        try await PHPhotoLibrary.shared().performChanges {
            let request = PHAssetCollectionChangeRequest.creationRequestForAssetCollection(withTitle: name)
            created.value = request.placeholderForCreatedAssetCollection.localIdentifier
        }
        guard let id = created.value else { throw CocoaError(.featureUnsupported) }
        appLog.debug("Created album \(name)")
        return id
    }

    private static func userAlbum(named name: String) -> PHAssetCollection? {
        let lower = name.lowercased()
        var found: PHAssetCollection?
        PHAssetCollection.fetchAssetCollections(with: .album, subtype: .albumRegular, options: nil)
            .enumerateObjects { collection, _, stop in
                if collection.localizedTitle?.lowercased() == lower {
                    found = collection
                    stop.pointee = true
                }
            }
        return found
    }
}

/// Holds the id of a newly created album (set inside PhotoKit's change block).
private nonisolated final class IdBox: @unchecked Sendable {
    var value: String?
}
