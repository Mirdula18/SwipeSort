import AVFoundation
import Photos
import UIKit

/// What an image view should show right now.
enum ImageState {
    case loading
    /// [downloading] = Photos is fetching the full image from iCloud; a preview is shown meanwhile.
    case image(UIImage, downloading: Bool)
    case failed
}

/// Loads photo images at the size they are shown, with PHCachingImageManager.
///
/// Decision D4 ("local first"): every image is first requested WITHOUT network access, so photos
/// stored on the iPhone never wait for iCloud. Only when Photos says the full image is in iCloud
/// is a second request made that lets Photos download it (the system downloads it, not our code).
final class ImageLoader {
    private let manager = PHCachingImageManager()
    private var assets: [String: PHAsset] = [:]

    func asset(for id: String) -> PHAsset? {
        if let cached = assets[id] { return cached }
        guard let asset = PHAsset.fetchAssets(withLocalIdentifiers: [id], options: nil).firstObject else {
            return nil
        }
        if assets.count > 200 { assets.removeAll(keepingCapacity: true) }
        assets[id] = asset
        return asset
    }

    /// Image updates for one photo: a quick preview first, then the sharp image.
    /// Cancelling the task that reads the stream cancels the PhotoKit requests.
    func images(for id: String, targetSize: CGSize, contentMode: PHImageContentMode) -> AsyncStream<ImageState> {
        AsyncStream { continuation in
            guard let asset = asset(for: id) else {
                continuation.yield(.failed)
                continuation.finish()
                return
            }
            let job = ImageJob(asset: asset, targetSize: targetSize, contentMode: contentMode, continuation: continuation)
            request(job, network: false)
            continuation.onTermination = { [weak self] _ in
                guard let self else { return }
                Task { @MainActor in self.cancel(job) }
            }
        }
    }

    /// Pre-loads the next cards' images (never from iCloud).
    func startCaching(ids: [String], targetSize: CGSize) {
        let list = ids.compactMap { asset(for: $0) }
        guard !list.isEmpty else { return }
        manager.startCachingImages(for: list, targetSize: targetSize, contentMode: .aspectFit, options: Self.options(network: false))
    }

    func stopCaching() {
        manager.stopCachingImagesForAllAssets()
    }

    /// A playable video, local copy first; only if it isn't on the phone may Photos download it (D4).
    func playerItem(for id: String) async -> AVPlayerItem? {
        if let local = await Self.requestPlayerItem(id: id, network: false).item { return local }
        return await Self.requestPlayerItem(id: id, network: true).item
    }

    private nonisolated static func requestPlayerItem(id: String, network: Bool) async -> PlayerItemBox {
        guard let asset = PHAsset.fetchAssets(withLocalIdentifiers: [id], options: nil).firstObject else {
            return PlayerItemBox(item: nil)
        }
        let options = PHVideoRequestOptions()
        options.isNetworkAccessAllowed = network
        options.deliveryMode = .automatic
        return await withCheckedContinuation { continuation in
            PHImageManager.default().requestPlayerItem(forVideo: asset, options: options) { item, _ in
                continuation.resume(returning: PlayerItemBox(item: item))
            }
        }
    }

    // MARK: - Private

    private func request(_ job: ImageJob, network: Bool) {
        let handler = Self.handler { [weak self, job] image, degraded, inCloud, cancelled in
            guard !cancelled, !job.finished else { return }
            self?.handle(job, image: image, degraded: degraded, inCloud: inCloud, network: network)
        }
        let id = manager.requestImage(
            for: job.asset,
            targetSize: job.targetSize,
            contentMode: job.contentMode,
            options: Self.options(network: network),
            resultHandler: handler
        )
        job.requestIds.append(id)
    }

    private func handle(_ job: ImageJob, image: UIImage?, degraded: Bool, inCloud: Bool, network: Bool) {
        if !network && inCloud {
            // Not on the phone in full quality: show what we have and let Photos download the rest.
            if let image { job.yield(.image(image, downloading: true)) }
            if !job.startedCloud {
                job.startedCloud = true
                request(job, network: true)
            }
            return
        }
        if let image {
            job.yield(.image(image, downloading: degraded && network))
            if !degraded { job.finish() }
        } else if !degraded {
            if !job.hasImage { job.yield(.failed) }
            job.finish()
        }
    }

    private func cancel(_ job: ImageJob) {
        job.finished = true
        for id in job.requestIds {
            manager.cancelImageRequest(id)
        }
    }

    private nonisolated static func options(network: Bool) -> PHImageRequestOptions {
        let options = PHImageRequestOptions()
        options.deliveryMode = .opportunistic
        options.resizeMode = .fast
        options.isNetworkAccessAllowed = network
        return options
    }

    /// Wraps a PhotoKit result handler so that our code always runs on the main thread.
    private nonisolated static func handler(
        _ body: @escaping @MainActor @Sendable (UIImage?, Bool, Bool, Bool) -> Void
    ) -> (UIImage?, [AnyHashable: Any]?) -> Void {
        { image, info in
            let degraded = (info?[PHImageResultIsDegradedKey] as? Bool) ?? false
            let inCloud = (info?[PHImageResultIsInCloudKey] as? Bool) ?? false
            let cancelled = (info?[PHImageCancelledKey] as? Bool) ?? false
            if Thread.isMainThread {
                MainActor.assumeIsolated { body(image, degraded, inCloud, cancelled) }
            } else {
                DispatchQueue.main.async {
                    MainActor.assumeIsolated { body(image, degraded, inCloud, cancelled) }
                }
            }
        }
    }
}

/// Carries a video player item from PhotoKit's background queue to the app.
private nonisolated final class PlayerItemBox: @unchecked Sendable {
    let item: AVPlayerItem?
    init(item: AVPlayerItem?) { self.item = item }
}

/// One image being loaded (main thread only).
private final class ImageJob {
    let asset: PHAsset
    let targetSize: CGSize
    let contentMode: PHImageContentMode
    let continuation: AsyncStream<ImageState>.Continuation
    var requestIds: [PHImageRequestID] = []
    var startedCloud = false
    var hasImage = false
    var finished = false

    init(asset: PHAsset, targetSize: CGSize, contentMode: PHImageContentMode, continuation: AsyncStream<ImageState>.Continuation) {
        self.asset = asset
        self.targetSize = targetSize
        self.contentMode = contentMode
        self.continuation = continuation
    }

    func yield(_ state: ImageState) {
        guard !finished else { return }
        if case .image = state { hasImage = true }
        continuation.yield(state)
    }

    func finish() {
        guard !finished else { return }
        finished = true
        continuation.finish()
    }
}
