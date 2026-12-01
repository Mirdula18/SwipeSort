import Foundation
import Testing
@testable import SwipeSort

/// Ports of android/.../ui/swipe/SwipeViewModelTest.kt (queue and undo).
@MainActor
struct SwipeViewModelTests {
    let library = FakeLibrary()
    let store = makeStore()
    let settings = makeSettings()
    let fixedNow = Date(timeIntervalSince1970: 1_000)

    func newViewModel() -> SwipeViewModel {
        SwipeViewModel(source: library, store: store, sizes: FakeSizes(), settings: settings, now: { [fixedNow] in fixedNow })
    }

    func topId(_ vm: SwipeViewModel) -> String? { vm.cards.first?.id }

    @Test func loadsTheLibraryNewestFirstAndCountsWhatIsLeft() async {
        library.photos(5)
        let vm = newViewModel()
        await vm.refresh()

        #expect(!vm.loading)
        #expect(vm.remaining == 5)
        #expect(vm.cards.map(\.id) == ["1", "2", "3", "4"])
        #expect(!vm.canUndo)
        #expect(!vm.emptyGallery)
    }

    @Test func keepStoresThePhotoAsReviewedAndShowsTheNextCard() async {
        library.photos(3)
        let vm = newViewModel()
        await vm.refresh()

        vm.act(.keep)

        #expect(store.reviewedIds() == ["1"])
        #expect(store.pendingIds().isEmpty)
        #expect(topId(vm) == "2")
        #expect(vm.remaining == 2)
        #expect(vm.pendingCount == 0)
        #expect(vm.toast?.text == "Kept")
    }

    @Test func deleteOnlyQueuesThePhotoWithItsSize() async {
        library.photos(3)
        let vm = newViewModel()
        await vm.refresh()
        await settle() // sizes of the cards on screen are read in the background

        vm.act(.delete)

        #expect(store.reviewedIds().isEmpty)
        let rows = store.pending()
        #expect(rows.count == 1)
        #expect(rows.first?.assetId == "1")
        #expect(rows.first?.kind == PendingAction.delete)
        #expect(rows.first?.sizeBytes == 1_000_000)
        #expect(rows.first?.queuedAt == fixedNow)
        #expect(vm.pendingCount == 1)
        #expect(topId(vm) == "2")
        #expect(vm.toast?.text == "Marked to delete")
    }

    @Test func undoGoesBackSeveralStepsInReverseOrderAndRemovesTheStoredEntries() async {
        library.photos(4)
        let vm = newViewModel()
        await vm.refresh()
        vm.act(.keep)   // photo 1
        vm.act(.delete) // photo 2
        vm.act(.keep)   // photo 3
        #expect(topId(vm) == "4")

        vm.undo()
        #expect(topId(vm) == "3")
        #expect(store.reviewedIds() == ["1"])

        vm.undo()
        #expect(topId(vm) == "2")
        #expect(store.pendingIds().isEmpty)
        #expect(vm.pendingCount == 0)

        vm.undo()
        #expect(topId(vm) == "1")
        #expect(store.reviewedIds().isEmpty)
        #expect(vm.remaining == 4)
        #expect(!vm.canUndo)
        #expect(vm.toast == nil)
    }

    @Test func undoWithNothingToUndoDoesNothing() async {
        library.photos(2)
        let vm = newViewModel()
        await vm.refresh()

        vm.undo()

        #expect(topId(vm) == "1")
        #expect(vm.remaining == 2)
    }

    @Test func actingOnAnEmptyStackDoesNothing() async {
        let vm = newViewModel()
        await vm.refresh()

        vm.act(.delete)

        #expect(store.pendingIds().isEmpty)
        #expect(topId(vm) == nil)
        #expect(vm.emptyGallery)
    }

    @Test func keptAndQueuedPhotosStayHiddenAfterTheAppRestarts() async {
        library.photos(4)
        let first = newViewModel()
        await first.refresh()
        first.act(.keep)   // photo 1
        first.act(.delete) // photo 2

        let afterRestart = newViewModel()
        await afterRestart.refresh()

        #expect(afterRestart.cards.map(\.id) == ["3", "4"])
        #expect(afterRestart.remaining == 2)
        #expect(afterRestart.pendingCount == 1)
        // The undo stack is session-only.
        #expect(!afterRestart.canUndo)
    }

    @Test func sessionStatsAndTheAllDoneState() async {
        library.photos(3)
        let vm = newViewModel()
        await vm.refresh()
        await settle()

        vm.act(.keep)
        vm.act(.delete)
        vm.act(.delete)

        #expect(vm.cards.isEmpty)
        #expect(vm.remaining == 0)
        #expect(vm.session == SessionStats(kept: 1, toDelete: 2, moved: 0, bytesToFree: 5_000_000))
        // Reviewed everything is not the same as "no photos on the phone".
        #expect(!vm.emptyGallery)

        vm.undo()
        #expect(vm.session == SessionStats(kept: 1, toDelete: 1, moved: 0, bytesToFree: 2_000_000))
    }

    @Test func libraryChangesReloadTheStackWithoutLosingUndo() async {
        library.photos(3)
        let vm = newViewModel()
        await vm.refresh()
        vm.act(.keep) // photo 1

        library.photos(5) // two new photos arrived
        await vm.refresh()
        #expect(vm.remaining == 4)
        #expect(vm.canUndo)

        vm.undo()
        #expect(topId(vm) == "1")
        #expect(vm.remaining == 5)
    }
}
