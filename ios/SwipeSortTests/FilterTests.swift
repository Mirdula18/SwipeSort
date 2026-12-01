import Foundation
import Testing
@testable import SwipeSort

/// Ports of android/.../domain/MediaFilterTest.kt.
struct MediaFilterTests {
    static let utc: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "UTC")!
        return calendar
    }()

    static func item(_ id: Int, _ date: String, video: Bool = false) -> MediaItem {
        let formatter = ISO8601DateFormatter()
        return MediaItem(id: String(id), isVideo: video, date: formatter.date(from: "\(date)T12:00:00Z")!)
    }

    let items = [
        item(1, "2024-03-15"),
        item(2, "2024-03-01", video: true),
        item(3, "2024-02-28"),
        item(4, "2023-12-31"),
        item(5, "2024-03-31"),
    ]
    /// Sizes: id × 100, except 2 = 9,000 and 4 = 5,000 (same as the Android test).
    let sizes: [String: Int64] = ["1": 100, "2": 9_000, "3": 300, "4": 5_000, "5": 500]
    /// "Screenshots" album holds 3 and 5.
    let screenshots: Set<String> = ["3", "5"]

    func ids(_ filter: Filter, seed: UInt64 = 1) -> [String] {
        let albumIds = filter.albumId == nil ? nil : screenshots
        return MediaFilter.apply(items, filter: filter, albumIds: albumIds, sizes: sizes, seed: seed, calendar: Self.utc).map(\.id)
    }

    @Test func defaultFilterShowsEverythingNewestFirst() {
        #expect(ids(Filter()) == ["5", "1", "2", "3", "4"])
        #expect(!Filter().isActive)
    }

    @Test func typeFilter() {
        #expect(ids(Filter(type: .photos)) == ["5", "1", "3", "4"])
        #expect(ids(Filter(type: .videos)) == ["2"])
    }

    @Test func orderOldestAndLargest() {
        #expect(ids(Filter(order: .oldest)) == ["4", "3", "2", "1", "5"])
        #expect(ids(Filter(order: .largest)) == ["2", "4", "5", "3", "1"])
    }

    @Test func randomOrderIsTheSameWithinASessionAndDiffersBetweenSessions() {
        let big = (1...200).map { Self.item($0, "2024-01-01") }
        func order(_ seed: UInt64) -> [String] {
            MediaFilter.apply(big, filter: Filter(order: .random), albumIds: nil, sizes: [:], seed: seed, calendar: Self.utc).map(\.id)
        }
        #expect(order(42) == order(42))
        #expect(order(42) != order(43))
        #expect(order(42) != big.map(\.id))
        #expect(Set(order(42)) == Set(big.map(\.id)))
    }

    @Test func albumFilterKeepsOnlyThatAlbum() {
        #expect(ids(Filter(albumId: "S", albumName: "Screenshots")) == ["5", "3"])
    }

    @Test func monthFilterKeepsOnlyThatMonth() {
        #expect(ids(Filter(month: MonthKey(year: 2024, month: 3))) == ["5", "1", "2"])
        #expect(ids(Filter(month: MonthKey(year: 2023, month: 12))) == ["4"])
        #expect(ids(Filter(month: MonthKey(year: 2020, month: 1))).isEmpty)
        #expect(Filter(month: MonthKey(year: 2024, month: 3)).isActive)
    }

    @Test func filtersCombine() {
        #expect(ids(Filter(type: .photos, albumId: "S", month: MonthKey(year: 2024, month: 3))) == ["5"])
    }

    @Test func timelineGroupsByMonthNewestFirstWithCountsAndPreviews() {
        let groups = MediaFilter.timeline(items, filter: Filter(), albumIds: nil, sizes: sizes, calendar: Self.utc, previewCount: 2)
        #expect(groups.map(\.month) == [MonthKey(year: 2024, month: 3), MonthKey(year: 2024, month: 2), MonthKey(year: 2023, month: 12)])
        let march = groups[0]
        #expect(march.count == 3)
        #expect(march.videoCount == 1)
        #expect(march.bytes == 100 + 9_000 + 500)
        // Previews are the newest items of the month.
        #expect(march.previews.map(\.id) == ["5", "1"])
    }

    @Test func timelineRespectsTypeAndAlbumButIgnoresTheSelectedMonth() {
        let groups = MediaFilter.timeline(items, filter: Filter(type: .photos, month: MonthKey(year: 2023, month: 12)),
                                          albumIds: nil, sizes: sizes, calendar: Self.utc)
        #expect(groups.map(\.count) == [2, 1, 1])
        #expect(groups.reduce(0) { $0 + $1.videoCount } == 0)
    }
}

/// Ports of the stack-filter tests in android/.../ui/swipe/SwipeViewModelTest.kt.
@MainActor
struct StackFilterTests {
    let library = FakeLibrary()
    let store = makeStore()
    let settings = makeSettings()

    func newViewModel() -> SwipeViewModel {
        SwipeViewModel(source: library, store: store, sizes: FakeSizes(), settings: settings,
                       now: { Date(timeIntervalSince1970: 1_000) }, calendar: MediaFilterTests.utc, seed: 7)
    }

    @Test func aFilterNarrowsTheStackAndUndoStillWorks() async {
        library.photos(4) // photo n is n MB; photo 1 is the newest
        let vm = newViewModel()
        await vm.refresh()

        await vm.setFilter(Filter(order: .largest))
        #expect(vm.cards.map(\.id) == ["4", "3", "2", "1"])
        #expect(vm.measuring == nil)

        vm.act(.keep) // photo 4
        #expect(vm.cards.first?.id == "3")
        vm.undo()
        #expect(vm.cards.first?.id == "4")
    }

    @Test func anEmptyFilterResultIsNotTheSameAsAllCaughtUp() async {
        library.photos(3)
        library.albumContents["A"] = ["2"]
        let vm = newViewModel()
        await vm.refresh()

        await vm.setFilter(Filter(albumId: "A", albumName: "Trips"))
        #expect(vm.cards.map(\.id) == ["2"])
        vm.act(.keep)

        #expect(vm.cards.isEmpty)
        #expect(vm.filteredOut, "other photos are still waiting outside the filter")
        #expect(!vm.emptyGallery)

        await vm.setFilter(Filter())
        #expect(vm.cards.map(\.id) == ["1", "3"])
        #expect(!vm.filteredOut)
    }

    @Test func includeVideosOffShowsPhotosOnly() async {
        library.photos(2)
        library.items.append(MediaItem(id: "v", isVideo: true, date: Date(timeIntervalSince1970: 2_000_000_000)))
        let vm = newViewModel()
        await vm.refresh()
        #expect(vm.cards.first?.id == "v")

        await vm.setIncludeVideos(false)
        #expect(vm.cards.map(\.id) == ["1", "2"])
        #expect(vm.filter.type == .photos)
    }

    @Test func undoAfterAResetOfReviewedPhotosDoesNotShowTheCardTwice() async {
        library.photos(3)
        let vm = newViewModel()
        await vm.refresh()
        vm.act(.keep) // photo 1

        store.clearReviewed()
        await vm.refresh() // photo 1 is back in the stack
        vm.undo()

        #expect(vm.cards.map(\.id) == ["1", "2", "3"])
        #expect(vm.remaining == 3)
    }
}

/// "Smooth with a large library": filtering and sorting 50,000 items must stay quick.
struct LargeLibraryTests {
    @Test func filteringFiftyThousandItemsIsFast() {
        let start = Date(timeIntervalSince1970: 1_500_000_000)
        let items = (0..<50_000).map { i in
            MediaItem(id: "id-\(i)", isVideo: i % 10 == 0, date: start.addingTimeInterval(Double(i) * 3_600))
        }
        let clock = ContinuousClock()
        let elapsed = clock.measure {
            _ = MediaFilter.apply(items, filter: Filter(), albumIds: nil, sizes: [:], seed: 1, calendar: MediaFilterTests.utc)
            _ = MediaFilter.apply(items, filter: Filter(type: .photos, order: .random), albumIds: nil, sizes: [:], seed: 1, calendar: MediaFilterTests.utc)
            _ = MediaFilter.timeline(items, filter: Filter(), albumIds: nil, sizes: [:], calendar: MediaFilterTests.utc)
        }
        #expect(elapsed < .seconds(3), "took \(elapsed)")
        print("50,000 items: filter + random + timeline took \(elapsed)")
    }
}
