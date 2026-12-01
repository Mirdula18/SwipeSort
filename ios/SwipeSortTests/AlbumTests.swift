import Foundation
import Testing
@testable import SwipeSort

/// Ports of android/.../domain/AlbumNamesTest.kt.
struct AlbumNamesTests {
    @Test func normalNamesAreAccepted() {
        #expect(AlbumNames.validate("Trips") == nil)
        #expect(AlbumNames.validate("Goa 2026 - beach & food") == nil)
        #expect(AlbumNames.validate("குடும்பம்") == nil) // other alphabets are fine
        #expect(AlbumNames.validate("a") == nil)
        #expect(AlbumNames.validate(String(repeating: "x", count: 40)) == nil)
    }

    @Test func spacesAroundTheNameAreRemovedBeforeChecking() {
        #expect(AlbumNames.clean("  Trips  ") == "Trips")
        #expect(AlbumNames.validate("  " + String(repeating: "x", count: 40) + "  ") == nil)
    }

    @Test func emptyAndTooLongNamesAreRejected() {
        #expect(AlbumNames.validate("") != nil)
        #expect(AlbumNames.validate("    ") != nil)
        #expect(AlbumNames.validate(String(repeating: "x", count: 41)) != nil)
    }

    @Test(arguments: Array("/\\:*?\"<>|"))
    func forbiddenCharactersAreRejected(_ c: Character) {
        #expect(AlbumNames.validate("my\(c)album") != nil)
    }

    @Test func lineBreaksAreRejected() {
        #expect(AlbumNames.validate("line\nbreak") != nil)
    }

    @Test func aLeadingDotIsRejectedButDotsElsewhereAreFine() {
        #expect(AlbumNames.validate(".hidden") != nil)
        #expect(AlbumNames.validate("  .hidden") != nil)
        #expect(AlbumNames.validate("v1.2 photos") == nil)
    }

    @Test func recentAlbumsKeepTheLastThreeNewestFirstWithoutDuplicates() {
        var list: [String] = []
        for key in ["a", "b", "c", "a", "d"] { list = RecentAlbums.updated(list, adding: key) }
        #expect(list == ["d", "a", "c"])
    }
}

/// Ports of the album-picker tests in android/.../ui/swipe/SwipeViewModelTest.kt.
@MainActor
struct AlbumPickerTests {
    let library = FakeLibrary()
    let store = makeStore()
    let settings = makeSettings()

    func newViewModel() -> SwipeViewModel {
        SwipeViewModel(source: library, store: store, sizes: FakeSizes(), settings: settings,
                       now: { Date(timeIntervalSince1970: 1_000) })
    }

    @Test func movingToAnAlbumOnlyQueuesTheMoveAndCanBeUndone() async {
        library.photos(3)
        library.albums = [Album(albumId: "A1", name: "Trips", coverId: "2", count: 5)]
        let vm = newViewModel()
        await vm.refresh()
        vm.openAlbumPicker()
        #expect(vm.albumPicker?.item.id == "1")

        vm.act(.move(albumId: "A1", albumName: "Trips"))

        let rows = store.pending()
        #expect(rows.count == 1)
        #expect(rows.first?.assetId == "1")
        #expect(rows.first?.kind == PendingAction.move)
        #expect(rows.first?.targetAlbumId == "A1")
        #expect(rows.first?.targetAlbumName == "Trips")
        #expect(vm.albumPicker == nil)
        #expect(vm.cards.first?.id == "2")
        #expect(vm.pendingCount == 1)
        #expect(vm.session.moved == 1)
        #expect(vm.toast?.text == "Moved to Trips")
        #expect(settings.recentAlbumKeys == ["A1"])

        vm.undo()
        #expect(store.pendingIds().isEmpty)
        #expect(vm.cards.first?.id == "1")
        #expect(vm.session.moved == 0)
    }

    @Test func pickerListsAlbumsAndCreatedOnesAlphabeticallyWithRecentOnes() async {
        library.photos(3)
        library.albums = [
            Album(albumId: "C", name: "Camera", coverId: "1", count: 3),
            Album(albumId: "B", name: "beach", coverId: "2", count: 2),
        ]
        library.albumsOfPhoto["1"] = ["C"]
        store.addCreatedAlbum("Trips", at: .now)
        store.addCreatedAlbum("camera", at: .now) // same name as a real album: not listed twice
        settings.recentAlbumKeys = [Album.newKey("Trips"), "GONE"]
        let vm = newViewModel()
        await vm.refresh()

        vm.openAlbumPicker()
        await settle()

        let picker = try! #require(vm.albumPicker)
        #expect(!picker.loading)
        #expect(picker.albums.map(\.name) == ["beach", "Camera", "Trips"])
        #expect(picker.albums[1].count == 3)
        #expect(picker.albums[2].albumId == nil)
        // The album the photo is already in is shown but disabled.
        #expect(picker.isCurrent(picker.albums[1]))
        #expect(!picker.isCurrent(picker.albums[0]))
        // Recent albums that no longer exist are left out.
        #expect(picker.recent.map(\.name) == ["Trips"])

        vm.dismissAlbumPicker()
        #expect(vm.albumPicker == nil)
        #expect(store.pendingIds().isEmpty)
    }

    @Test func newAlbumNameReusesAnExistingAlbumOrRemembersANewOne() async {
        library.photos(2)
        library.albums = [Album(albumId: "C", name: "Camera", coverId: "1", count: 2)]
        let vm = newViewModel()
        await vm.refresh()
        vm.openAlbumPicker()
        await settle()

        // Same name as an existing album (any letter case): use that album, create nothing.
        let existing = vm.albumForNewName("  camera ")
        #expect(existing?.albumId == "C")
        #expect(store.createdAlbums().isEmpty)

        let fresh = vm.albumForNewName(" Trips 2026 ")
        #expect(fresh?.name == "Trips 2026")
        #expect(fresh?.albumId == nil)
        #expect(store.createdAlbums().map(\.name) == ["Trips 2026"])

        #expect(vm.albumForNewName("bad/name") == nil)
        #expect(vm.albumForNewName("   ") == nil)
    }

    @Test func movingToANewAlbumRemembersItAsRecent() async {
        library.photos(2)
        let vm = newViewModel()
        await vm.refresh()

        vm.act(.move(albumId: nil, albumName: "Trips"))

        #expect(store.pending().first?.targetAlbumId == nil)
        #expect(store.pending().first?.targetAlbumName == "Trips")
        #expect(settings.recentAlbumKeys == [Album.newKey("Trips")])
    }
}
