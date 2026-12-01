# 05 — iOS technical spec (built on a Mac)

The iPhone version of SwipeSort. Behaviour follows `02_PRODUCT_SPEC.md` and the Android code, with the differences listed in `IOS_PARITY.md`. Exact numbers are in `ios/SHARED_CONSTANTS.md`.

## 1. Targets and machine

| Setting | Value |
|---|---|
| Project folder | `ios/` in this repo (next to `android/`) |
| Mac | Intel (`x86_64`), macOS 26.5.2 |
| Xcode | **26.6** (build 17F113), installed from developer.apple.com (the App Store's Xcode no longer supports Intel Macs). Lives at `/Applications/Xcode.app`. |
| Simulator | iOS 26.5 runtime (iPhone 17 / 17 Pro / Air / 17e…) |
| Test iPhone | iPhone 13 Pro Max, iOS 26.6.2 (428 × 926 pt, 120 Hz) |
| Deployment target | **iOS 17.0** |
| Devices | iPhone (portrait only); iPad allowed, just must not break |
| Language / UI | Swift 6 (language mode 5 if strict concurrency gets in the way), **SwiftUI** (UIKit only where SwiftUI can't do it) |
| Storage | **SwiftData** + `UserDefaults` |
| Bundle ID | `com.mirdula.swipesort` (decision D3) |
| Display name / version | "SwipeSort", version `1.0`, build `1` |
| Signing | Automatic, owner's Personal Team (free) until I6 |

Repo path note: the repo is at `/Users/sathyasheela/mir projects/SwipeSort` — the folder name has a space, so **always quote paths** in shell commands.

## 2. Allowed frameworks

Apple only: SwiftUI, Photos (PhotoKit), PhotosUI, SwiftData, AVKit/AVFoundation, Observation, UIKit (only for `presentLimitedLibraryPicker` and similar gaps), Swift Testing / XCTest.

**No third-party libraries, no CocoaPods.** If something truly needs a package, ask the owner first and use Swift Package Manager.

No networking code, no analytics, no crash reporting, no ads.

## 3. Info.plist keys and privacy

Set as `INFOPLIST_KEY_*` build settings (or Target → Info):

| Key | Value |
|---|---|
| `NSPhotoLibraryUsageDescription` | "SwipeSort shows your photos one at a time so you can keep, delete or file them. Nothing leaves your phone." |
| `NSPhotoLibraryAddUsageDescription` | "SwipeSort adds photos to albums you choose and, in test builds, creates sample photos." |
| `PHPhotoLibraryPreventAutomaticLimitedAccessAlert` | `YES` (we show our own "limited access" banner) |
| `UISupportedInterfaceOrientations` (iPhone) | Portrait only |

- **Entitlements:** none. No iCloud/CloudKit, push or network capabilities.
- **`PrivacyInfo.xcprivacy`:** `NSPrivacyTracking = false`, no tracking domains, no collected data types; required-reason API `NSPrivacyAccessedAPICategoryUserDefaults` with reason `CA92.1`. Add others only if actually used (e.g. file timestamps → `C617.1`).

## 4. Architecture

MVVM with `@Observable` view models on the main actor, one-way data flow — same shape as Android.

```
ios/
├── SwipeSort.xcodeproj
├── SwipeSort/
│   ├── SwipeSortApp.swift             // @main, builds AppContainer + ModelContainer, root navigation
│   ├── AppContainer.swift             // manual DI (like Android di/AppContainer.kt)
│   ├── Data/
│   │   ├── Media/MediaItem.swift      // id, isVideo, created, pixelWidth/Height, duration, sizeBytes?, firstAlbumName?
│   │   ├── Media/MediaSource.swift    // protocol (tests use a fake), like Android MediaSource.kt
│   │   ├── Media/MediaRepository.swift// PHAsset fetches, albums, PHPhotoLibraryChangeObserver, prune
│   │   ├── Media/MediaActions.swift   // the ONLY code that changes the library (performChanges)
│   │   ├── Media/ImageLoader.swift    // PHCachingImageManager wrapper + prefetch
│   │   ├── Media/SizeIndex.swift      // file sizes (decision D2), cached
│   │   ├── Store/Models.swift         // SwiftData @Model types
│   │   └── Prefs/SettingsStore.swift  // UserDefaults: settings, stats, recent albums
│   ├── Domain/Action.swift, Album.swift, AlbumNames.swift, Filter.swift, MediaFilter.swift
│   ├── UI/
│   │   ├── Theme/ (Color+SwipeSort.swift, formatting helpers)
│   │   ├── Permission/PermissionView.swift, MediaPermissions.swift
│   │   ├── Swipe/SwipeView.swift, SwipeViewModel.swift, CardStack.swift, SwipeCard.swift, UndoToast.swift
│   │   ├── Album/AlbumPickerSheet.swift
│   │   ├── Review/ReviewView.swift, ReviewViewModel.swift
│   │   ├── Timeline/TimelineView.swift
│   │   ├── Viewer/ViewerView.swift
│   │   ├── Filter/FilterSheet.swift
│   │   └── Settings/SettingsView.swift
│   ├── Debug/SeedTestPhotos.swift     // whole file inside #if DEBUG
│   ├── Assets.xcassets                // AppIcon, AccentColor, Keep/Delete/Album/Accent colours
│   ├── Localizable.xcstrings
│   └── PrivacyInfo.xcprivacy
└── SwipeSortTests/                    // Swift Testing: ports of the 42 Android unit tests
```

Navigation: `NavigationStack` with routes `settings`, `review`, `timeline`, `viewer`. The swipe screen is the root. Album picker and filters are `.sheet`s with `.presentationDetents([.large])`.

The project uses **folder-synchronised groups** (checked in I0): any file written into `ios/SwipeSort/` or `ios/SwipeSortTests/` is built automatically; nothing has to be added by hand in Xcode. Extra Info.plist keys that have no build setting live in `ios/SwipeSort-Info.plist` (outside the synced folder, merged into the generated Info.plist).

## 5. Reading the library (PhotoKit)

- Authorisation: `PHPhotoLibrary.authorizationStatus(for: .readWrite)` → `.authorized` = full, `.limited` = limited (banner), `.denied/.restricted` = denied screen, `.notDetermined` = welcome screen. Request with `requestAuthorization(for: .readWrite)`.
- Assets: `PHAsset.fetchAssets(with: options)` with `predicate = mediaType == image || mediaType == video`, `includeHiddenAssets = false`, sorted by `creationDate` descending. Fallback date when `creationDate` is nil: `modificationDate`, else distant past.
- Load **metadata only** into memory (`MediaItem` structs) on a background task; 50,000+ assets must be fine. Remove reviewed and pending ids.
- `MediaItem.id` = `PHAsset.localIdentifier` (String). Keep a `[String: PHAsset]` lookup for image requests and changes.
- **Albums** (picker): `PHAssetCollection.fetchAssetCollections(with: .album, subtype: .albumRegular)` — the user's own albums. Count = `PHAsset.fetchAssets(in:options:)` with the same image/video predicate (`.count`); cover = newest asset. Merge with `CreatedAlbum` names not yet on the phone.
- **Albums** (filter "From album"): the user's albums plus smart albums `.smartAlbumScreenshots`, `.smartAlbumSelfPortraits`, `.smartAlbumFavorites`, `.smartAlbumVideos`, `.smartAlbumLivePhotos`. Filter by album = set of asset ids in that collection.
- **"Current album"** for the card strip and for disabling rows in the picker: `PHAssetCollection.fetchAssetCollectionsContaining(asset, with: .album, options:)` — only for the top card when it appears (not for all 50k).
- **Changes:** register a `PHPhotoLibraryChangeObserver`; on change, reload (debounced) like Android's `ContentObserver`.
- **Prune at launch** (full access only): drop `ReviewedItem` / `PendingAction` rows whose `localIdentifier` no longer resolves (`PHAsset.fetchAssets(withLocalIdentifiers:)` in chunks).
- **File size (decision D2 = a):** `PHAssetResource.assetResources(for:)` → the primary resource (`.photo`/`.video`/`.fullSizePhoto`) → `value(forKey: "fileSize") as? Int64`. This key is not in Apple's public documentation but is widely used; wrap it so a nil result just shows no size. Read it for the top cards on demand, and in a low-priority background scan (cached in SwiftData `SizeCache` keyed by id + modificationDate) so "Largest first" and "Frees ≈" work. If D2 = b: no sizes, no Largest first.

## 6. Images

- `PHCachingImageManager` with `targetSize` = card size × screen scale, `contentMode = .aspectFit`, `deliveryMode = .opportunistic` (a quick low-res image first, then the sharp one).
- **Decision D4 = local first:** the first request uses `isNetworkAccessAllowed = false`. If the result's info says `PHImageResultIsInCloudKey == true` (the full image is only in iCloud), keep showing whatever preview came back and make a second request with `isNetworkAccessAllowed = true`, showing a small spinner until it arrives. Photos on the phone never wait for iCloud.
- Prefetch: `startCachingImages(for: next3, targetSize:…)` with network access **off** (prefetch never triggers iCloud downloads); `stopCachingImages` for cards that left.
- Video cards use the same image request (gives the first frame) + ▶ badge with duration.
- Errors / nil image → `photo.badge.exclamationmark` placeholder; the card can still be swiped.
- Viewer: request `PHImageManagerMaximumSize` (or 3× screen size) for zoom; videos via `requestPlayerItem(forVideo:options:)` → `VideoPlayer(player:)`. Same local-first rule: try without network, then allow it only if the original is in iCloud.

## 7. Swipe card implementation (SwiftUI)

- `CardStack` draws the top 3 cards; the 4th is only prefetched.
- Top card gestures, **one** combined gesture so they don't fight:
  - `LongPressGesture(minimumDuration: 0.45, maximumDistance: 10)` **sequenced before / exclusive with** `DragGesture(minimumDistance: 10)`. Once the drag passes 10 pt the long-press fails; once the long-press fires the drag is ignored until the finger lifts.
  - Implementation tip: a `DragGesture(minimumDistance: 0)` + a timer task is the most reliable way to get "hold without moving" and "drag" in one handler; test both on the device.
  - `TapGesture` for the viewer (only if neither fired).
- Drag: `offset = translation`; rotation = `offset.width / width × 12°`, clamped. Commit if `|x| > 0.30 × width` or the predicted velocity (`value.velocity.width`, iOS 17) > 1,000 pt/s in the drag direction; else spring back.
- Stamps "KEEP" (left, −14°) / "DELETE" (right, +14°) with opacity `min(1, |x| / threshold)`.
- Haptics: `.sensoryFeedback(.impact(weight: .light), trigger: crossedThreshold)` when crossing (into "past"), `.impact(weight: .medium)` on commit and on long-press; all gated by the haptics setting.
- Fly-off with `withAnimation(.easeIn(duration: 0.22))` (keep/delete) / `0.26` (move up), then the view model's `act(action)`.
- Picker open → card scale 1.04 (spring) and gestures disabled.
- Buttons and picker choices send the same fly-off command to the stack (Android uses a `SharedFlow`; on iOS a small `@Observable` command or `PassthroughSubject`).

## 8. Applying actions (the important part)

All library changes live in `MediaActions`, called from `ReviewViewModel.apply()`. Order: **album changes first, then deletes**.

**Album additions (no system dialog on iOS):**
1. For each target album that is new (from `CreatedAlbum`): `PHAssetCollectionChangeRequest.creationRequestForAssetCollection(withTitle:)` inside `performChanges`; keep the placeholder's `localIdentifier`. If an album with the same name (case-insensitive) exists by then, use it.
2. `PHAssetCollectionChangeRequest(for: album)?.addAssets(assets)` per album, in one `performChanges` call.
3. If D1 = add-and-remove: before Apply, an in-app confirmation; then `removeAssets` from the source album **only** if that source is a user album (`canPerform(.removeContent)`).
4. Per-item success/failure as on Android (`MoveOutcome`).

**Deletes:**
- `PHPhotoLibrary.shared().performChanges { PHAssetChangeRequest.deleteAssets(assets) }` → iOS shows **one** confirmation for the whole batch. Cancel → `performChanges` fails with `PHPhotosError.userCancelled` (code 3072) → nothing changes, queue stays.
- Photos go to **Recently Deleted** (~30 days). There is no permanent delete and no way to skip the dialog.
- On success: remove the pending rows, write `DeletedLog`, add stats (deleted, moved, freed bytes).

Progress text, result summary and failed-items list as on Android ("Deleted 48 · Moved 12 · Freed 412 MB").

**Never** use `FileManager` or file paths on photos.

## 9. Data model (SwiftData)

```swift
@Model final class ReviewedItem  { @Attribute(.unique) var assetId: String; var reviewedAt: Date }
@Model final class PendingAction { @Attribute(.unique) var assetId: String
                                   var kind: String            // "delete" | "move"
                                   var targetAlbumId: String?  // nil for a new album until Apply
                                   var targetAlbumName: String?
                                   var sizeBytes: Int64?
                                   var queuedAt: Date }
@Model final class CreatedAlbum  { @Attribute(.unique) var name: String; var createdAt: Date }
@Model final class DeletedLog    { var assetId: String; var sizeBytes: Int64?; var deletedAt: Date }
@Model final class SizeCache     { @Attribute(.unique) var assetId: String; var bytes: Int64; var modified: Date }  // D2 = a
```

`UserDefaults` keys: `permissionAsked`, `haptics` (true), `includeVideos` (true), `statsDeleted`, `statsMoved`, `statsFreed`, `recentAlbums` (array of album ids, max 3).

Undo stack: in memory only (session).

## 10. Debug-only test data

`#if DEBUG` Settings row **"Seed 40 test photos"**: draw coloured, numbered 1080×1440 images (every 3rd one landscape) with `UIGraphicsImageRenderer`, save with `PHAssetCreationRequest` setting `creationDate` = now − i × 5 days, and add them to an album "SwipeSortTest" (created if missing). Must not exist in Release builds.

The Simulator also accepts images dragged from Finder onto its window.

## 11. Build, run, test

From the `ios/` folder (quote the path because of the space):

```bash
cd "/Users/sathyasheela/mir projects/SwipeSort/ios"
xcodebuild -list
xcrun simctl list devices available
xcodebuild -scheme SwipeSort -destination 'platform=iOS Simulator,name=iPhone 17' build
xcodebuild -scheme SwipeSort -destination 'platform=iOS Simulator,name=iPhone 17' test
xcrun devicectl list devices            # is the iPhone connected?
```

- Logs: `Logger(subsystem: "com.mirdula.swipesort", category: "SwipeSort")`; view with Console.app or `xcrun simctl spawn booted log stream --predicate 'subsystem == "com.mirdula.swipesort"'`.
- iPhone install: Xcode **Run ▶** with the phone selected (first time: Trust This Computer, Developer Mode, trust the developer certificate — see handoff §8).
- Intel Mac: builds and the Simulator are slower than on Apple silicon; that's expected.

Unit tests to port (Swift Testing): album-name rules (5), swipe queue/undo/filters/album picker (16), review/apply order/cancel/failures (9; "permanent delete mode" and "500 per dialog" are adapted to iOS), filter/timeline (9). The 2 trash/restore tests are skipped (no Restore screen on iOS).

## 12. Distribution (internal only, never the App Store)

- Free Personal Team: Run from Xcode onto the owner's iPhone; it expires after 7 days → Run again.
- I6 (paid Apple Developer Program): TestFlight or Ad Hoc. Note: uploads may require a newer Xcode than 26.6 at some point; that would need an Apple-silicon Mac.
