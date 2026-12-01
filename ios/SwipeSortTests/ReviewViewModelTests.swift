import Foundation
import Testing
@testable import SwipeSort

/// Ports of android/.../ui/review/ReviewViewModelTest.kt, adapted to iOS
/// (no dialog for album changes; one delete dialog; no permanent delete, no trash/restore screen).
@MainActor
struct ReviewViewModelTests {
    let library = FakeLibrary()
    let store = makeStore()
    let settings = makeSettings()
    let changer = FakeChanger()
    let fixedNow = Date(timeIntervalSince1970: 5_000)

    init() {
        library.photos(6) // photo n is n MB (sizes are stored with the queue entries below)
    }

    func newViewModel() -> ReviewViewModel {
        ReviewViewModel(source: library, store: store, changer: changer, settings: settings, now: { [fixedNow] in fixedNow })
    }

    func queueDelete(_ n: Int) {
        store.queue(PendingAction(assetId: String(n), kind: PendingAction.delete,
                                  sizeBytes: Int64(n) * 1_000_000, queuedAt: Date(timeIntervalSince1970: Double(n))))
    }

    func queueMove(_ n: Int, albumId: String?, name: String) {
        store.queue(PendingAction(assetId: String(n), kind: PendingAction.move, targetAlbumId: albumId,
                                  targetAlbumName: name, sizeBytes: Int64(n) * 1_000_000,
                                  queuedAt: Date(timeIntervalSince1970: Double(n))))
    }

    @Test func showsDeletesWithTotalSizeAndMovesGroupedByAlbum() async {
        queueDelete(1)
        queueDelete(2)
        queueMove(3, albumId: nil, name: "Trips")
        queueMove(4, albumId: "C", name: "Camera")
        queueMove(5, albumId: nil, name: "Trips")
        let vm = newViewModel()
        await vm.reload()

        #expect(!vm.loading)
        #expect(vm.deletes.map(\.id) == ["1", "2"])
        #expect(vm.deleteBytes == 3_000_000)
        #expect(!vm.sizeIncomplete)
        #expect(vm.moveGroups.map(\.albumName) == ["Camera", "Trips"])
        #expect(vm.moveGroups[1].items.map(\.id) == ["3", "5"])
        #expect(vm.total == 5)
    }

    @Test func photosThatNoLongerExistAreDroppedFromTheQueue() async {
        queueDelete(1)
        queueDelete(2)
        library.items.removeAll { $0.id == "2" } // deleted in the Photos app meanwhile
        let vm = newViewModel()
        await vm.reload()

        #expect(vm.deletes.map(\.id) == ["1"])
        #expect(store.pendingIds() == ["1"])
    }

    @Test func tappingAThumbnailTakesThePhotoOutOfTheQueue() async {
        queueDelete(1)
        queueDelete(2)
        let vm = newViewModel()
        await vm.reload()

        await vm.unmark("1")

        #expect(vm.deletes.map(\.id) == ["2"])
        #expect(store.pendingIds() == ["2"])
        #expect(changer.calls.isEmpty)
    }

    @Test func applyAddsToAlbumsFirstThenDeletesWithOneRequest() async {
        queueDelete(1)
        queueDelete(2)
        queueMove(3, albumId: nil, name: "Trips")
        store.addCreatedAlbum("Trips", at: .now)
        let vm = newViewModel()
        await vm.reload()
        // Nothing may happen before Apply.
        #expect(changer.calls.isEmpty)

        await vm.apply()

        #expect(changer.calls == ["add:Trips", "delete"])
        #expect(changer.added.first?.ids == ["3"])
        #expect(changer.added.first?.albumId == nil)
        #expect(changer.deleted == [["1", "2"]])
        #expect(!vm.applying)
        #expect(vm.result == ApplyResult(deleted: 2, moved: 1, freedBytes: 3_000_000))
        #expect(store.pendingIds().isEmpty)
        #expect(store.createdAlbums().isEmpty, "the album exists for real now")
        #expect(settings.statsDeleted == 2)
        #expect(settings.statsMoved == 1)
        #expect(settings.statsFreedBytes == 3_000_000)
    }

    @Test func cancellingTheDeleteDialogKeepsTheDeletesQueued() async {
        queueDelete(1)
        queueDelete(2)
        changer.deleteOutcome = .cancelled
        let vm = newViewModel()
        await vm.reload()

        await vm.apply()

        #expect(changer.deleted.isEmpty)
        #expect(vm.result?.cancelled == true)
        #expect(vm.result?.deleted == 0)
        #expect(store.pendingIds() == ["1", "2"])
        #expect(vm.deletes.map(\.id) == ["1", "2"])
        #expect(settings.statsDeleted == 0)
    }

    @Test func aFailedDeleteKeepsTheQueue() async {
        queueDelete(1)
        changer.deleteOutcome = .failed
        let vm = newViewModel()
        await vm.reload()

        await vm.apply()

        #expect(vm.result?.deleteFailed == true)
        #expect(store.pendingIds() == ["1"])
    }

    @Test func anAlbumThatFailsIsListedAndDroppedFromTheQueue() async {
        queueMove(3, albumId: "A", name: "Broken")
        queueMove(4, albumId: "B", name: "Fine")
        changer.failingAlbums = ["Broken"]
        let vm = newViewModel()
        await vm.reload()

        await vm.apply()

        #expect(vm.result?.moved == 1)
        #expect(vm.result?.failed.count == 1)
        #expect(store.pendingIds().isEmpty)
    }

    @Test func testModeHidesAndNeverTouchesPhotosOutsideTheTestAlbum() async {
        queueDelete(1) // a "real" photo queued before Test mode was turned on
        queueDelete(2)
        library.allowedIds = ["2"]
        let vm = newViewModel()
        await vm.reload()

        #expect(vm.deletes.map(\.id) == ["2"])
        #expect(vm.hiddenByTestMode == 1)

        await vm.apply()

        #expect(changer.deleted == [["2"]])
        #expect(store.pendingIds() == ["1"], "the real photo stays queued and untouched")
    }
}
