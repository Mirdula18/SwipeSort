import Photos
import PhotosUI
import UIKit

/// How much of the photo library SwipeSort may read.
enum MediaAccess {
    /// Never asked yet: show the welcome screen.
    case notDetermined
    /// All photos and videos.
    case full
    /// The user chose "Limited Access" (only some photos).
    case limited
    /// Denied or restricted: SwipeSort can't see anything.
    case denied
}

enum MediaPermissions {
    static func check() -> MediaAccess {
        switch PHPhotoLibrary.authorizationStatus(for: .readWrite) {
        case .notDetermined: .notDetermined
        case .authorized: .full
        case .limited: .limited
        case .denied, .restricted: .denied
        @unknown default: .denied
        }
    }

    /// Shows iOS's permission popup (only the first time; after that iOS answers by itself).
    static func request() async -> MediaAccess {
        _ = await PHPhotoLibrary.requestAuthorization(for: .readWrite)
        return check()
    }

    /// Limited access: opens iOS's own "choose photos" picker so the user can give access to more photos.
    static func presentLimitedPicker(onDone: @escaping () -> Void) {
        guard let controller = topViewController() else { return }
        PHPhotoLibrary.shared().presentLimitedLibraryPicker(from: controller) { _ in
            DispatchQueue.main.async(execute: onDone)
        }
    }

    private static func topViewController() -> UIViewController? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let scene = scenes.first { $0.activationState == .foregroundActive } ?? scenes.first
        var controller = scene?.keyWindow?.rootViewController
        while let presented = controller?.presentedViewController {
            controller = presented
        }
        return controller
    }
}
