# iOS parity — Android feature → iOS equivalent

The Android app (`android/`) and `02_PRODUCT_SPEC.md` are the reference. When they disagree, the **Android code wins** (it is what was tested on the phone). This table lists every Android feature and what the iPhone version does instead.

Status: **same** = works the same way · **adapted** = same goal, done the iOS way · **skipped** = not possible or not useful on iOS · **decision** = the owner must choose.

Owner review: ☑ reviewed 2026-12-01. Decisions: D1 add-only · D2 read size ("≈") · D3 `com.mirdula.swipesort` · D4 yes, local copy first, iCloud download only when needed.

---

## 1. Platform and libraries

| Android | iOS | Status | Why |
|---|---|---|---|
| Kotlin + Jetpack Compose + Material 3 | Swift + SwiftUI | same | Apple's equivalent UI toolkit. |
| `MainActivity` + Navigation Compose (routes: swipe, settings, review, trash, timeline, viewer) | `NavigationStack` with the same screens (no Trash, see §8) | same | |
| `SwipeSortApp` + manual `AppContainer` | `@main SwipeSortApp` + manual `AppContainer` passed with `.environment` | same | |
| ViewModel + `StateFlow` | `@Observable @MainActor` view models | same | |
| Coil 3 + `coil-video` (frames from videos) | `PHCachingImageManager` (gives video frames too) | same | No library needed. |
| Room (4 tables) | SwiftData | same | |
| DataStore (settings, stats, recent albums) | `UserDefaults` / `@AppStorage` | same | |
| Media3 ExoPlayer | AVKit `VideoPlayer` + `PHImageManager.requestPlayerItem` | same | |
| `LocalHapticFeedback` | `.sensoryFeedback` | same | |
| Unit tests (JUnit, 42 tests) | Swift Testing, same test cases ported | same | |
| Minimum Android 11 | Minimum **iOS 17.0** | same idea | Needed for SwiftData, `@Observable` and `.sensoryFeedback`. |

## 2. Permission / welcome screen

| Android | iOS | Status | Why |
|---|---|---|---|
| Welcome: icon, "SwipeSort", "Clean your gallery one swipe at a time.", 3-line gesture legend, "Nothing is deleted until you confirm. Your photos never leave your phone.", **Allow access to photos** | Same screen and texts | same | |
| `READ_MEDIA_*` permission request | `PHPhotoLibrary.requestAuthorization(for: .readWrite)` | same | |
| Android 14+ "Allow limited access" → banner "You gave access to some photos only · Change" → re-asks | iOS **Limited** access → same banner → `presentLimitedLibraryPicker` | same | iOS opens its own "choose more photos" picker. |
| Denied: "SwipeSort can't see your photos", **Open Settings** + **Ask me again** | Denied: **Open Settings** only | adapted | iOS never shows the permission popup a second time; "Ask me again" would do nothing. Settings → Privacy → Photos is the only way. |
| Settings text "tap Permissions, then Photos and videos, choose Allow all" | "tap Photos, then choose Full Access" | adapted | iOS wording. |
| — | Extra line on Welcome: "If iCloud Photos is on, deleting a photo removes it from all your Apple devices. It stays in Recently Deleted for about 30 days." | adapted | Golden rule from the handoff. |
| Permission re-checked every time the app comes back (`ON_RESUME`) | Re-checked on `scenePhase == .active` | same | |

## 3. Swipe screen

| Android | iOS | Status | Why |
|---|---|---|---|
| Top bar: Settings ⚙, Filters (tune icon, violet when active), Timeline (calendar icon, violet when a month is picked), "N left" + scope line ("March 2024 · Screenshots"), **Review N** pill | Same layout | same | |
| Card stack: top card + 2 behind (scale −5 %, 14 pt lower per level, move forward while dragging) | Same | same | |
| Card: whole photo (aspect-fit) on dark `#15151B`, info strip "12 Mar 2024 · 3.2 MB" + album name or "No album" | Same, but **size** and **album** are adapted (rows below) | adapted | |
| Size on the card | `PHAssetResource` file size, shown as "≈ 3.2 MB"; hidden if unknown | **decision** | iOS has no official "file size" for photos. See decision D2. |
| "Album" line = the photo's folder | The first **user album** the photo is in, or "No album" | adapted | On iOS a photo can be in many albums (or none) and always stays in the Library. |
| Drag: 30 % of width or fling > 1,000 pt/s commits; rotation up to ±12°; KEEP / DELETE stamps (opacity = drag / threshold); spring back otherwise | Same numbers | same | |
| Light haptic at the threshold, stronger one on commit and on touch-and-hold | Same | same | |
| Touch and hold 0.45 s → card lifts (×1.04), haptic, album picker. A drag cancels the hold. No drag while the picker is open. | Same | same | Android uses the phone's own "touch slop" (~8 dp); iOS uses 10 pt. |
| Tap → full-screen viewer | Same | same | |
| Bottom buttons: Delete (red, 68), Undo (52), Album (blue, 52), Keep (green, 68) | Same sizes (all ≥ 44 pt) | same | |
| Fly-off: keep → right, delete → left (0.22 s), move → up (0.26 s) | Same | same | |
| Snackbar 4 s with **Undo**: "Kept" / "Marked to delete" / "Moved to <Album>" | Same texts, 4 s toast | same | Android code shows a snackbar after **Keep** too, and says "Marked to delete" (the spec said "Deleted · Undo"). Code wins. |
| Unlimited undo for the session | Same | same | |
| "N left" counter | Same | same | |
| All caught up 🎉 + session stats (Kept / Marked to delete / Marked to move / Space to free) + "N photos are waiting…" + **Review & apply** | Same | same | |
| "Nothing left for this filter" / "<Month> is done 🎉" + **Pick another month** + **Show everything** | Same | same | Not in the spec; added in Android M5. |
| No photos at all: "No photos found. Take a few photos with the camera, or open Settings (top left) to add test photos." | Same | same | |
| Next 3 cards' images pre-loaded at card size | `startCachingImages` for the next 3 | same | |
| Corrupt image → broken-image icon, card still swipeable | Same (SF Symbol) | same | |
| Photos stored only on iCloud | **Local first:** every card first asks for the copy on the phone only. Only if the photo isn't on the phone does Photos download it from iCloud (spinner meanwhile). | adapted | The system downloads it, not our code. The app still has no network code. Decision D4. |

## 4. Album picker (touch and hold)

| Android | iOS | Status | Why |
|---|---|---|---|
| Album = **folder**. Move = the file changes folder and leaves the old one. | Album = a **list that points to photos** (`PHAssetCollection`). A photo can be in many albums and always stays in "Recents"/Library. | adapted | iOS works this way; files can't be moved. |
| "Move to album" | **Add to album** only (the photo stays in any other albums it is in) | **decision** | Decision D1 (`MOVE_SEMANTICS`). Recommended: add-only. |
| Album list = every folder with photos, alphabetical, with cover, count and folder path | Your **own albums** (the ones you made in Photos), alphabetical, with cover and count. No folder path line. | adapted | Smart albums (Recents, Favourites, Screenshots…) can't receive photos. |
| Search box, "+ New album", Recent chips (last 3), current album shown but disabled ("This photo is here now") | Same. Every album the photo is **already in** is disabled. | same | |
| New album: 1–40 characters, trimmed, no `/ \ : * ? " < > |`, no leading dot; existing name (any capitals) is reused; counter "n / 40" | Same rules | same | The forbidden characters are an Android file-name limit, kept so both apps behave the same. |
| New album is only remembered locally until Apply (no empty folders on Android) | Same: created for real at Apply (`creationRequestForAssetCollection`) | same | |
| Picking → sheet closes, card flies up, MOVE queued | Same | same | |

## 5. Review & apply

| Android | iOS | Status | Why |
|---|---|---|---|
| Tabs **Delete (N)** / **Move (M)**; 3-column grid; tap a photo to un-mark it; "Frees ≈ 412 MB · Tap a photo to keep it instead"; moves grouped "To <Album> (n)" | Same (tab is called **Move** in the UI; size per D2) | same | |
| **Apply (N)** button; "Android will ask you to confirm…" | "iPhone will ask you to confirm before anything is deleted." | adapted | |
| Moves first: one `createWriteRequest` dialog, then folder change; failures listed | Album additions first, **no system dialog** (iOS has none for albums) | adapted | Adding to an album is harmless and can be undone in Photos. |
| — | If D1 = add-and-remove: an in-app confirmation ("Remove 5 photos from their current album?") before Apply | adapted | Golden rule: anything that removes needs a confirmation. |
| Deletes: one `createTrashRequest` dialog (max 500 per dialog) | One `PHAssetChangeRequest.deleteAssets` → **one iOS dialog** for the whole batch → photos go to **Recently Deleted** | same | |
| Cancel the dialog = nothing changes, queue stays | Same | same | |
| Progress "Moving 3 of 12…", result "Deleted 48 · Moved 12 · Freed 412 MB", failed items listed (max 8 names) and dropped from the queue | Same | same | |
| Result dialog "Open Trash" button | "Deleted photos are in Photos → Albums → Recently Deleted for about 30 days." No button. | adapted | See §8. |
| — | Before Apply, extra line if iCloud Photos may be on: "Deleting also removes them from your other Apple devices." | adapted | Golden rule. |

## 6. Filters and timeline

| Android | iOS | Status | Why |
|---|---|---|---|
| Show: Both / Photos / Videos | Same | same | |
| Order: Newest / Oldest / Random (same order all session) / Largest | Same; Largest depends on D2 | same / decision | |
| Date: **one month** picked from the Timeline (not a date range as the spec says) | Same | same | Code wins over the spec (the I5 prompt also said "date range"; the Android month picker was kept). |
| Largest first: sorted by the file size column (instant) | Sizes are measured once with a progress line "Finding the largest photos… n of N", then remembered (`SizeCache`) | adapted | iOS has no size column to sort on (decision D2). |
| App icon from the owner's logo (`logo/`), scaled into the adaptive-icon safe zone | Same logo, cropped to fill iOS's rounded square | same | |
| Tap a card → viewer; TalkBack labels | Same; VoiceOver: card has actions Keep / Delete / Move to album / View full screen | same | |
| From album: any folder | Your albums **plus** Screenshots, Selfies, Favourites, Videos, Live Photos (iOS smart albums) | adapted | iOS has no folders; these are the useful ready-made groups. |
| **Timeline** screen (not in the spec): every month with photos left, newest first; counts, size, 8 previews (4 per row); year chips; "All dates" | Same | same | Added in Android M5 at the owner's request. |
| Filter is not saved: it resets when the app restarts | Same | same | |

## 7. Viewer

| Android | iOS | Status | Why |
|---|---|---|---|
| Black screen, ✕ close; pinch zoom up to 5×, double-tap 2.5×; video plays with controls, pauses in background | Same | same | |

## 8. Settings

| Android | iOS | Status | Why |
|---|---|---|---|
| Vibration (haptics) on/off | Same | same | |
| Include videos | Same | same | |
| **Delete permanently** (with warning) | — | skipped | iOS apps can't delete permanently; everything goes to Recently Deleted. |
| **Skip confirmation dialogs** (Media management) | — | skipped | iOS always shows its delete dialog; there's no way to skip it. |
| **Trash (restore)** screen with Restore / Restore all | Info row: "Deleted photos are in Photos → Albums → Recently Deleted for about 30 days. Restore them there." (opens nothing) | adapted | PhotoKit can't list or restore Recently Deleted. |
| Reset reviewed photos (with confirmation) | Same | same | |
| Stats (all time): Reviewed, Kept, Deleted, Moved, Space freed | Same ("Moved" = "Added to album" if D1 = add-only) | same | |
| Debug "Seed 40 test photos" (debug builds only) | Same, `#if DEBUG`, saved into an album "SwipeSortTest" with real dates | same | |
| — | DEBUG only: **"Test mode: only show SwipeSortTest album"** switch; an orange label on the main screen while it's on | adapted (new) | Owner's request: keeps real photos out of the app while testing on the owner's own iPhone. Not in Release builds. |
| Empty library text "…or open Settings (top left) to add test photos." | Release: "Take a few photos with the camera, then come back." (the test-photo hint only in debug builds) | adapted | Release builds have no test-photo tool to point to. |
| About: version + privacy text | Same | same | |

## 9. Data stored on the phone

| Android (Room / DataStore) | iOS (SwiftData / UserDefaults) | Status | Why |
|---|---|---|---|
| `reviewed(mediaId: Long, reviewedAt)` | `ReviewedItem(assetId: String, reviewedAt)` | same | iOS ids are text (`localIdentifier`). |
| `pending(mediaId, action, targetAlbumName, targetRelativePath, sizeBytes, queuedAt)` — one entry per photo | `PendingAction(assetId, kind, targetAlbumId?, targetAlbumName, sizeBytes?, queuedAt)` | same | Album id replaces the folder path. |
| `created_album(name, createdAt)` | `CreatedAlbum(name, createdAt)` | same | |
| `trashed(mediaId, isVideo, name, sizeBytes, trashedAt)` (for Restore) | `DeletedLog(assetId, sizeBytes?, deletedAt)` — stats only | adapted | No Restore screen on iOS. |
| Settings: permission asked, haptics, delete permanently, include videos, stats, recent albums | Same minus "delete permanently" | same | |
| At launch (full access only): forget kept/queued photos that no longer exist | Same | same | |
| Undo stack in memory only | Same | same | |

## 10. Sharing

| Android | iOS | Status | Why |
|---|---|---|---|
| Signed APK sent by WhatsApp/Drive (M6) | Free account: install from Xcode on your own iPhone; the app stops opening after **7 days** (just Run again). Paid account (99 USD/year): TestFlight or Ad Hoc for friends. | adapted | iPhones can't install app files like APKs. Milestone I6. |
| — | This Mac is Intel, so it uses **Xcode 26.6** (the last Intel-compatible Xcode). TestFlight uploads may later need a newer Xcode on an Apple-silicon Mac. | adapted | Found in Step A. |

---

## Decisions for the owner

| # | Question | Options | Recommended |
|---|---|---|---|
| D1 | What does "move to album" do on iPhone? | **add-only**: add the photo to the album; it stays wherever else it was. **add-and-remove**: also take it out of its old album (only if you made that album yourself), after an in-app confirmation. | **add-only** (safest; nothing is ever removed from an album) |
| D2 | Photo size (card, "Frees ≈", Largest first) | **a)** Read the size the way most iPhone apps do (an unofficial but widely used method), shown as "≈ 3.2 MB"; Largest first works after a quick background scan. **b)** Hide sizes completely and drop "Largest first". | **a** |
| D3 | Bundle ID (the app's unique name for Apple) | `com.mirdula.swipesort` (same as Android) or your own | `com.mirdula.swipesort` |
| D4 | Photos only in iCloud | **yes**: let the Photos app download them when shown. **no**: show a "Stored in iCloud" placeholder instead. | **yes** |
