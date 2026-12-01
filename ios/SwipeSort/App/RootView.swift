import SwiftUI

/// Chooses between the welcome / no-access screen and the app itself (like SwipeSortRoot in MainActivity.kt).
struct RootView: View {
    @Environment(AppContainer.self) private var container
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.openURL) private var openURL

    @State private var access = MediaPermissions.check()
    /// Bumped when access may have changed, so the library is read again.
    @State private var accessVersion = 0

    var body: some View {
        Group {
            switch access {
            case .notDetermined:
                PermissionView(denied: false, onAllow: requestAccess, onOpenSettings: openSettings)
            case .denied:
                PermissionView(denied: true, onAllow: requestAccess, onOpenSettings: openSettings)
            case .full, .limited:
                NavigationStack {
                    SwipeView(container: container, limited: access == .limited, accessVersion: accessVersion)
                }
                .task(id: access) {
                    container.media.startObserving()
                    if access == .full { await container.pruneOnce() }
                }
            }
        }
        // The user may change the permission in iOS Settings while SwipeSort is in the background.
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { recheck() }
        }
    }

    private func recheck() {
        access = MediaPermissions.check()
        accessVersion += 1
    }

    private func requestAccess() {
        Task {
            access = await MediaPermissions.request()
            accessVersion += 1
        }
    }

    private func openSettings() {
        if let url = URL(string: UIApplication.openSettingsURLString) {
            openURL(url)
        }
    }
}
