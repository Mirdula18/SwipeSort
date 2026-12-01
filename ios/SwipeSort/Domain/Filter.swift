import Foundation

/// Which kinds of items the stack shows.
nonisolated enum MediaKind: Sendable, CaseIterable {
    case both, photos, videos
}

nonisolated enum SortOrder: Sendable, CaseIterable {
    case newest, oldest, random, largest
}

/// A calendar month, e.g. March 2024.
nonisolated struct MonthKey: Hashable, Comparable, Sendable {
    let year: Int
    let month: Int

    init(year: Int, month: Int) {
        self.year = year
        self.month = month
    }

    init(_ date: Date, calendar: Calendar) {
        let parts = calendar.dateComponents([.year, .month], from: date)
        self.init(year: parts.year ?? 0, month: parts.month ?? 0)
    }

    static func < (a: MonthKey, b: MonthKey) -> Bool {
        (a.year, a.month) < (b.year, b.month)
    }

    /// A date inside the month (for formatting).
    func date(calendar: Calendar) -> Date {
        calendar.date(from: DateComponents(year: year, month: month, day: 15)) ?? .distantPast
    }
}

/// What the swipe stack shows and in which order (android/.../domain/Filter.kt).
nonisolated struct Filter: Equatable, Sendable {
    var type: MediaKind = .both
    var order: SortOrder = .newest
    /// One album (PHAssetCollection id), or nil for all.
    var albumId: String?
    /// Display name for [albumId] (only for showing).
    var albumName: String?
    /// Only this month, or nil for any date. Picked from the timeline.
    var month: MonthKey?

    /// True when something other than the defaults is selected.
    var isActive: Bool {
        type != .both || order != .newest || albumId != nil || month != nil
    }
}

/// One month in the timeline, with a few photos to preview.
nonisolated struct MonthGroup: Identifiable, Equatable, Sendable {
    let month: MonthKey
    let count: Int
    let videoCount: Int
    /// Known size of the month's items (sizes that are not known yet count as 0).
    let bytes: Int64
    /// The newest few items of the month.
    let previews: [MediaItem]

    var id: MonthKey { month }
}

nonisolated enum MediaFilter {
    /// Applies [filter] to [items].
    /// - Parameters:
    ///   - albumIds: ids of the items in the filter's album (nil = no album filter).
    ///   - sizes: known file sizes, for "Largest first" (unknown sizes go last).
    ///   - seed: keeps the Random order the same for the whole session.
    static func apply(
        _ items: [MediaItem],
        filter: Filter,
        albumIds: Set<String>?,
        sizes: [String: Int64],
        seed: UInt64,
        calendar: Calendar
    ) -> [MediaItem] {
        let matching = items.filter { item in
            matchesTypeAndAlbum(item, filter: filter, albumIds: albumIds)
                && (filter.month == nil || MonthKey(item.date, calendar: calendar) == filter.month)
        }
        switch filter.order {
        case .newest:
            return matching.sorted { $0.date > $1.date }
        case .oldest:
            return matching.sorted { $0.date < $1.date }
        case .largest:
            return matching.sorted { a, b in
                let sa = sizes[a.id] ?? -1
                let sb = sizes[b.id] ?? -1
                return sa != sb ? sa > sb : a.date > b.date
            }
        case .random:
            return matching
                .map { ($0, scramble($0.id, seed: seed)) }
                .sorted { $0.1 < $1.1 }
                .map(\.0)
        }
    }

    /// Groups [items] by month, newest month first, for the timeline.
    /// The type and album parts of [filter] are respected; its month is ignored.
    static func timeline(
        _ items: [MediaItem],
        filter: Filter,
        albumIds: Set<String>?,
        sizes: [String: Int64],
        calendar: Calendar,
        previewCount: Int = 8
    ) -> [MonthGroup] {
        var byMonth: [MonthKey: [MediaItem]] = [:]
        for item in items where matchesTypeAndAlbum(item, filter: filter, albumIds: albumIds) {
            byMonth[MonthKey(item.date, calendar: calendar), default: []].append(item)
        }
        return byMonth
            .map { month, list in
                let newestFirst = list.sorted { $0.date > $1.date }
                return MonthGroup(
                    month: month,
                    count: list.count,
                    videoCount: list.reduce(0) { $0 + ($1.isVideo ? 1 : 0) },
                    bytes: list.reduce(0) { $0 + (sizes[$1.id] ?? 0) },
                    previews: Array(newestFirst.prefix(previewCount))
                )
            }
            .sorted { $0.month > $1.month }
    }

    private static func matchesTypeAndAlbum(_ item: MediaItem, filter: Filter, albumIds: Set<String>?) -> Bool {
        switch filter.type {
        case .photos where item.isVideo: return false
        case .videos where !item.isVideo: return false
        default: break
        }
        if filter.albumId != nil, let albumIds, !albumIds.contains(item.id) { return false }
        return true
    }

    /// Mixes the id with the seed so that sorting by the result looks random but is repeatable.
    static func scramble(_ id: String, seed: UInt64) -> UInt64 {
        // FNV-1a hash of the id (stable between launches, unlike Swift's hashValue)...
        var hash: UInt64 = 0xcbf2_9ce4_8422_2325
        for byte in id.utf8 {
            hash ^= UInt64(byte)
            hash = hash &* 0x0000_0100_0000_01b3
        }
        // ...then a SplitMix64 step with the session seed.
        var x = hash ^ seed
        x = (x ^ (x >> 30)) &* 0xbf58_476d_1ce4_e5b9
        x = (x ^ (x >> 27)) &* 0x94d0_49bb_1331_11eb
        return x ^ (x >> 31)
    }
}
