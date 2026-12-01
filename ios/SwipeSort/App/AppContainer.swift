import Foundation
import Observation
import OSLog
import SwiftData

/// App log. View it with Console.app (filter "com.mirdula.swipesort").
nonisolated let appLog = Logger(subsystem: "com.mirdula.swipesort", category: "SwipeSort")

/// Manual dependency injection: one place that builds the app's shared objects
/// (same idea as android/.../di/AppContainer.kt).
@Observable
final class AppContainer {
    @ObservationIgnored let modelContainer: ModelContainer
    @ObservationIgnored let settings: SettingsStore
    @ObservationIgnored let queue: QueueStore
    @ObservationIgnored let media: MediaRepository
    @ObservationIgnored let images: ImageLoader
    @ObservationIgnored let sizes: SizeIndex
    @ObservationIgnored let actions: MediaActions

    @ObservationIgnored private var pruned = false

    init(inMemory: Bool = false) {
        let schema = Schema(AppSchema.models)
        let configuration = ModelConfiguration(schema: schema, isStoredInMemoryOnly: inMemory)
        do {
            modelContainer = try ModelContainer(for: schema, configurations: [configuration])
        } catch {
            // The database could not be opened: keep working for this session without saving.
            appLog.error("Database could not be opened: \(error.localizedDescription)")
            modelContainer = try! ModelContainer(
                for: schema,
                configurations: [ModelConfiguration(schema: schema, isStoredInMemoryOnly: true)]
            )
        }
        settings = SettingsStore()
        queue = QueueStore(context: modelContainer.mainContext)
        media = MediaRepository(settings: settings)
        images = ImageLoader()
        sizes = SizeIndex(context: modelContainer.mainContext)
        actions = MediaActions()
    }

    /// Once per launch, with full access only: forget kept/queued photos that no longer exist.
    func pruneOnce() async {
        guard !pruned else { return }
        pruned = true
        await media.pruneMissing(queue: queue)
    }
}
