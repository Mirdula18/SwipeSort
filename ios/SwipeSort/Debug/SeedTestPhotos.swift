#if DEBUG
import OSLog
import Photos
import UIKit

/// DEBUG BUILDS ONLY (the whole file is inside `#if DEBUG`, so Release builds don't contain it).
/// Creates coloured, numbered test pictures in the album "SwipeSortTest" so the app can be tried
/// without touching real photos. It only ADDS new photos; it never changes or deletes anything.
/// Same pictures as android/.../debug/SeedTestPhotos.kt.
nonisolated enum SeedTestPhotos {
    static let albumTitle = MediaRepository.testAlbumTitle
    private static let day: TimeInterval = 24 * 60 * 60

    /// @return how many pictures were added.
    static func seed(count: Int) async -> Int {
        await Task.detached(priority: .userInitiated) {
            await seedNow(count: count)
        }.value
    }

    private static func seedNow(count: Int) async -> Int {
        let now = Date()
        let dateFormatter = DateFormatter()
        dateFormatter.dateFormat = "d MMM yyyy"

        // 1. Draw the pictures. Spread the dates over the past months (5 days apart).
        var pictures: [(data: Data, date: Date)] = []
        for i in 1...count {
            let taken = now.addingTimeInterval(-Double(i) * 5 * day)
            let image = draw(number: i, date: dateFormatter.string(from: taken), landscape: i % 3 == 0)
            if let data = image.jpegData(compressionQuality: 0.9) {
                pictures.append((data, taken))
            }
        }

        do {
            // 2. Find or create the album.
            let albumId = Box<String?>(PhotoLibraryReader.findAlbum(titled: albumTitle)?.localIdentifier)
            if albumId.value == nil {
                try await PHPhotoLibrary.shared().performChanges {
                    let request = PHAssetCollectionChangeRequest.creationRequestForAssetCollection(withTitle: albumTitle)
                    albumId.value = request.placeholderForCreatedAssetCollection.localIdentifier
                }
            }
            guard let id = albumId.value else { return 0 }

            // 3. Save the pictures with their dates and put them in the album.
            let list = pictures
            try await PHPhotoLibrary.shared().performChanges {
                guard let album = PHAssetCollection.fetchAssetCollections(withLocalIdentifiers: [id], options: nil).firstObject,
                      let albumRequest = PHAssetCollectionChangeRequest(for: album) else { return }
                var placeholders: [PHObjectPlaceholder] = []
                for picture in list {
                    let request = PHAssetCreationRequest.forAsset()
                    request.addResource(with: .photo, data: picture.data, options: nil)
                    request.creationDate = picture.date
                    if let placeholder = request.placeholderForCreatedAsset {
                        placeholders.append(placeholder)
                    }
                }
                albumRequest.addAssets(placeholders as NSArray)
            }
            appLog.debug("Seed: added \(list.count) test photos to \(albumTitle)")
            return list.count
        } catch {
            appLog.error("Seed failed: \(error.localizedDescription)")
            return 0
        }
    }

    private static func draw(number: Int, date: String, landscape: Bool) -> UIImage {
        let size = landscape ? CGSize(width: 1440, height: 1080) : CGSize(width: 1080, height: 1440)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        return UIGraphicsImageRenderer(size: size, format: format).image { context in
            let hue = CGFloat((number * 47) % 360) / 360
            UIColor(hue: hue, saturation: 0.65, brightness: 0.80, alpha: 1).setFill()
            context.fill(CGRect(origin: .zero, size: size))

            func drawCentered(_ text: String, fontSize: CGFloat, baseline: CGFloat) {
                let font = UIFont.boldSystemFont(ofSize: fontSize)
                let attributes: [NSAttributedString.Key: Any] = [.font: font, .foregroundColor: UIColor.white]
                let textSize = (text as NSString).size(withAttributes: attributes)
                let origin = CGPoint(x: (size.width - textSize.width) / 2, y: baseline - font.ascender)
                (text as NSString).draw(at: origin, withAttributes: attributes)
            }
            drawCentered(String(number), fontSize: 520, baseline: size.height / 2 + 150)
            drawCentered(date, fontSize: 72, baseline: size.height - 170)
            drawCentered("SwipeSort test photo", fontSize: 48, baseline: size.height - 90)
        }
    }
}

/// A mutable value that can be set inside PhotoKit's change block.
private nonisolated final class Box<Value>: @unchecked Sendable {
    var value: Value
    init(_ value: Value) { self.value = value }
}
#endif
