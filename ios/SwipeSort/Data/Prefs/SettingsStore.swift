import Foundation
import Observation

/// Small key-value storage for settings and stats (replaces Android DataStore, see SettingsStore.kt).
@Observable
final class SettingsStore {
    @ObservationIgnored private let defaults: UserDefaults

    /// "Vibration (haptics)". Default on.
    var haptics: Bool {
        didSet { defaults.set(haptics, forKey: Keys.haptics) }
    }

    /// "Include videos". Off = the swipe stack shows photos only. Default on.
    var includeVideos: Bool {
        didSet { defaults.set(includeVideos, forKey: Keys.includeVideos) }
    }

    /// DEBUG builds only: show nothing but the "SwipeSortTest" album, so real photos are safe while testing.
    /// Release builds have no switch for it, so it is always false there.
    var testMode: Bool {
        didSet { defaults.set(testMode, forKey: Keys.testMode) }
    }

    /// Keys of the last 3 albums used (album id, or "new:<name>" for an album created at Apply time).
    var recentAlbumKeys: [String] {
        didSet { defaults.set(recentAlbumKeys, forKey: Keys.recentAlbums) }
    }

    /// All-time totals of what Apply really did.
    private(set) var statsDeleted: Int
    private(set) var statsMoved: Int
    private(set) var statsFreedBytes: Int64

    func addStats(deleted: Int, moved: Int, freedBytes: Int64) {
        statsDeleted += deleted
        statsMoved += moved
        statsFreedBytes += freedBytes
        defaults.set(statsDeleted, forKey: Keys.statsDeleted)
        defaults.set(statsMoved, forKey: Keys.statsMoved)
        defaults.set(statsFreedBytes, forKey: Keys.statsFreed)
    }

    func addRecentAlbum(_ key: String) {
        recentAlbumKeys = RecentAlbums.updated(recentAlbumKeys, adding: key)
    }

    init(defaults: UserDefaults = .standard) {
        recentAlbumKeys = defaults.stringArray(forKey: Keys.recentAlbums) ?? []
        statsDeleted = defaults.integer(forKey: Keys.statsDeleted)
        statsMoved = defaults.integer(forKey: Keys.statsMoved)
        statsFreedBytes = (defaults.object(forKey: Keys.statsFreed) as? NSNumber)?.int64Value ?? 0
        self.defaults = defaults
        haptics = defaults.object(forKey: Keys.haptics) as? Bool ?? true
        includeVideos = defaults.object(forKey: Keys.includeVideos) as? Bool ?? true
        #if DEBUG
        testMode = defaults.bool(forKey: Keys.testMode)
        #else
        testMode = false
        #endif
    }

    private enum Keys {
        static let haptics = "haptics"
        static let includeVideos = "includeVideos"
        static let testMode = "debugTestMode"
        static let recentAlbums = "recentAlbums"
        static let statsDeleted = "statsDeleted"
        static let statsMoved = "statsMoved"
        static let statsFreed = "statsFreed"
    }
}
