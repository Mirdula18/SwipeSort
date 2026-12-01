import SwiftData
import SwiftUI

@main
struct SwipeSortApp: App {
    @State private var container = AppContainer()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(container)
                .modelContainer(container.modelContainer)
                .tint(Theme.accent)
        }
    }
}
