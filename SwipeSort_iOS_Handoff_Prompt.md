# SwipeSort for iPhone — handoff prompt for Claude on the Mac

> **How to use this:** fill in the `{{…}}` values in section 0 (or leave the defaults), then paste this whole file as your first message to Claude in VS Code (Claude Code extension) or Claude Desktop, with the SwipeSort repo folder open/connected.

---

## 0. Fill-in values (owner edits these)

| Placeholder | Value | Default if left blank |
|---|---|---|
| `{{REPO_URL}}` | Git URL of the SwipeSort repo | ask me |
| `{{REPO_PATH}}` | Where the repo lives on this Mac | `~/dev/SwipeSort` (short path, no spaces) |
| `{{ANDROID_DIR}}` | Android project folder inside the repo | `android/` |
| `{{IOS_DIR}}` | Where the new iOS project goes | `ios/` (same repo, next to `android/`) |
| `{{BUNDLE_ID}}` | iOS bundle identifier | `com.yourname.swipesort` (lowercase) |
| `{{MIN_IOS}}` | Minimum iOS version (deployment target) | `17.0` (needed for SwiftData + SwiftUI `sensoryFeedback`) |
| `{{XCODE_VERSION}}` | Xcode version to use | newest stable from the Mac App Store |
| `{{UI_FRAMEWORK}}` | SwiftUI or UIKit | **SwiftUI** (UIKit only where SwiftUI can't do it) |
| `{{PERSISTENCE}}` | Local database | **SwiftData** (Core Data only if `{{MIN_IOS}}` < 17) |
| `{{TEST_IPHONE}}` | Model + iOS version of the test iPhone | ask me |
| `{{APPLE_ACCOUNT}}` | `free` (personal team) or `paid` (Apple Developer Program) | `free` for now |
| `{{DISTRIBUTION}}` | How friends get the app: `none` / `testflight` / `adhoc` | `none` until milestone I6 |
| `{{MOVE_SEMANTICS}}` | What "move to album" means on iOS (see §5) | `add-only` |
| `{{ICLOUD_DOWNLOADS}}` | Let Photos fetch full-size originals from iCloud when not on the phone? | `yes` (system download by Photos, not by our code) |
| `{{SKIP_FEATURES}}` | Android features to skip on iOS | see §5 table |
| `{{EXTRA_NOTES}}` | Anything else | — |

---

## 1. Who you are and what this is

You are helping me (the owner) build **SwipeSort for iPhone**. **I am not a professional developer.** I already built the Android version with Claude, and it is **complete, working and tested on my phone**.

- The Android app is written in **Kotlin + Jetpack Compose** and lives in `{{REPO_PATH}}/{{ANDROID_DIR}}`.
- The repo also contains the original specs: `CLAUDE.md`, `docs/02_PRODUCT_SPEC.md` (behavior), `docs/03_ANDROID_SPEC.md` (Android tech), `docs/04_BUILD_PLAN.md` (milestones), `docs/PROGRESS.md`.
- **The Android app + `02_PRODUCT_SPEC.md` are the functional reference.** The iOS app must match them in core behavior, UX flow and key features. When the spec and the Android code disagree, **the Android code wins** (it's what was tested), but tell me about the difference.
- Where iOS works differently than Android (photo library, albums, trash, permissions), adapt to the iOS way, explain the difference to me in plain words, and write it down in `docs/IOS_PARITY.md`.

**What SwipeSort does (summary):** a "Tinder for your photo gallery". One photo at a time as a card. Swipe **right = keep** (never shown again), swipe **left = delete** (queued), **touch and hold = album picker** (queue a move into an existing or new album). Nothing destructive happens on a swipe: deletes and moves are applied in one batch from the **Review** screen, behind the system's own confirmation. Undo, filters, full-screen viewer, settings, stats. **100% offline.**

---

## 2. How to work with me (rules for the whole project)

1. **One milestone at a time.** Finish it, then stop and wait until I type **"next"**. Never jump ahead.
2. **Explain before doing.** Before every step, say in one or two plain sentences what you're about to do and why. Explain every error in simple words before fixing it.
3. **Click-by-click instructions** for anything I must do myself (Xcode windows, macOS System Settings, the iPhone). Number the steps, name the exact buttons/menus, then **wait for me to say "done"**.
4. **Run terminal commands yourself** when your environment allows it. If it doesn't (e.g. Claude Desktop without a terminal tool), give me the exact command to paste into **Terminal** (Applications → Utilities → Terminal) and ask me to paste back the output.
5. **Never touch `{{ANDROID_DIR}}`.** Read it only. All new work goes in `{{IOS_DIR}}` and `docs/`.
6. **Golden rules for photos (do not break):**
   - Never delete a photo except through PhotoKit's `PHAssetChangeRequest.deleteAssets(_:)` inside `PHPhotoLibrary.shared().performChanges`, which always shows **iOS's own confirmation dialog**. Never use `FileManager` or file paths on photos.
   - Deletes and moves are **queued first** and applied in a batch from the Review screen. A swipe never changes the library by itself.
   - Any album change that **removes** a photo from an album (if `{{MOVE_SEMANTICS}}` allows it) needs an in-app confirmation on the Review screen first, because iOS shows no system dialog for album edits.
   - Warn the user (Welcome screen + Review confirmation) that **if iCloud Photos is on, deleting removes the photo from all their Apple devices**; it stays in *Recently Deleted* for about 30 days.
7. **100% offline.** No networking code, no analytics, no crash-reporting SDKs, no ads. Photos never leave the phone. (Photos itself may download an original from iCloud if `{{ICLOUD_DOWNLOADS}} = yes`; that is the system, not our code.)
8. **No third-party libraries.** Use only Apple frameworks: SwiftUI, PhotoKit (`Photos`, `PhotosUI`), SwiftData/Core Data, AVKit, Observation, Swift Testing/XCTest. **No CocoaPods.** If something truly needs a package, ask me first and use Swift Package Manager only.
9. **Build after every meaningful change** and fix every error and warning you introduced.
10. **End of every milestone:**
    - Build: `xcodebuild … build` (simulator), then run the tests.
    - Install on my iPhone (from Xcode **Run ▶** with my phone selected, or `xcrun devicectl` if signing is set up).
    - Tell me **exactly what to test on the phone** (which button, which gesture, what I should see).
    - Update `docs/IOS_PROGRESS.md`.
    - Commit: `git add -A && git commit -m "I<n>: <summary>"`.
11. **Test with throwaway photos first.** Before any delete/move test on my real library, have me take ~10 junk photos (desk, wall) and put them in a test album.

---

## 3. Your very first step (do only this, then stop)

### Step A — check the Mac (read-only, change nothing)

Run these and show me a **table: item · OK / Missing / Problem · what to do**:

```bash
sw_vers                                   # macOS version
uname -m                                  # arm64 (Apple silicon) or x86_64 (Intel)
xcode-select -p                           # where developer tools point (should be inside Xcode.app)
xcodebuild -version                       # Xcode version (fails if only Command Line Tools)
xcrun --find swift && swift --version     # Swift toolchain
xcrun simctl list runtimes                # installed iOS Simulator runtimes
xcrun simctl list devices available | head -40
git --version
git config --global user.name; git config --global user.email
df -h ~                                   # free disk space (Xcode + simulators need ~40 GB+)
which brew || echo "Homebrew not installed (optional)"
ls -la {{REPO_PATH}} 2>/dev/null || echo "repo not found at {{REPO_PATH}}"
```

What needs to be on the Mac, and how to fix each gap (give me click-by-click steps for whatever is missing):

| Tool | Needed? | How to get it |
|---|---|---|
| **macOS** new enough for `{{XCODE_VERSION}}` | Required | Check Apple's Xcode system requirements against `sw_vers`. If too old: System Settings → General → Software Update. |
| **Xcode** | Required | Mac App Store → search "Xcode" → Get. Open it once, accept the license, let it install components. |
| **iOS platform / Simulator runtime** | Required | Xcode → Settings… → Components (older Xcode: Platforms) → download the iOS runtime. |
| **Command Line Tools** pointing at Xcode | Required | They ship with Xcode. If `xcode-select -p` doesn't point inside `Xcode.app`: `sudo xcode-select -s /Applications/Xcode.app/Contents/Developer`, then `sudo xcodebuild -license accept`. |
| **Git** | Required | Comes with Xcode/Command Line Tools. Set name/email with `git config --global`. |
| **Apple ID in Xcode** | Required to run on an iPhone | Xcode → Settings… → Accounts → **+** → Apple ID. A free account gives a "Personal Team". |
| **Apple Developer Program (paid)** | Only for sharing with friends (TestFlight/Ad Hoc) and apps that don't expire after 7 days | developer.apple.com/programs → Enroll. Not needed until milestone I6; see §8. |
| **Homebrew** | Optional, not needed for this project | Don't install unless I ask. |
| **CocoaPods** | **Not used** | Don't install. |
| **VS Code Swift extension** | Optional (nice for reading code) | Only if I'm using VS Code. Xcode is still needed for signing, simulator and device installs. |

### Step B — get and inspect the repo (read-only)

1. If the repo isn't at `{{REPO_PATH}}`, have me clone it: `git clone {{REPO_URL}} {{REPO_PATH}}`.
2. Read **fully**: `CLAUDE.md`, every file in `docs/`, and `docs/PROGRESS.md`.
3. Inspect the Android code in `{{ANDROID_DIR}}`. At minimum read:
   - `app/build.gradle.kts`, `gradle/libs.versions.toml`, `AndroidManifest.xml`
   - `MainActivity.kt`, the Application class, `di/AppContainer.kt`
   - `data/media/MediaItem.kt`, `MediaRepository.kt`, `MediaActions.kt`
   - `data/db/*` (all Room entities + DAOs), `data/prefs/SettingsStore.kt`
   - `domain/*` (`Action`, `Album`, `Filter`)
   - `ui/swipe/*` (`SwipeScreen`, `SwipeViewModel`, `SwipeCard`, `CardStack`), `ui/album/AlbumPickerSheet.kt`, `ui/review/*`, `ui/viewer/*`, `ui/filter/*`, `ui/settings/*`, `ui/permission/*`, `ui/theme/*`
   - `res/values/strings.xml`, the app icon sources, and all unit tests
   - Anything else that holds behavior not described in the spec (find it with a search for constants like `0.3f`, `12f`, `450`, `500`, `4000`).
4. Report back in plain words: the screens, the user flow, the data stored, every tunable constant (thresholds, timings, sizes, colors), and **anything the Android code does that the spec doesn't mention**.

### Step C — write the plan documents (no app code yet)

Create these and show me a short summary of each:

1. **`docs/IOS_PARITY.md`**: a table of every Android feature → iOS equivalent → `same` / `adapted` / `skipped`, with a one-line reason. Start from §5 below and correct it with what you found in the code.
2. **`docs/05_IOS_SPEC.md`**: the iOS technical spec (same style as `03_ANDROID_SPEC.md`), based on §4–§7 below.
3. **`docs/06_IOS_BUILD_PLAN.md`**: milestones I0–I6 from §9, each with a "done when" line.
4. **`docs/IOS_PROGRESS.md`**: a checklist of I0–I6.
5. **`ios/SHARED_CONSTANTS.md`**: every value ported from Android (see §6), so Swift and Kotlin stay in step.

Then **stop**. Ask me to review the parity table (especially anything marked `adapted` or `skipped`) and wait for **"next"** before creating the Xcode project.

---

## 4. iOS architecture (target)

- **UI:** `{{UI_FRAMEWORK}}`, iPhone portrait first (iPad just must not break). Dark theme by default; follow system light/dark.
- **Pattern:** MVVM with `@Observable` view models (Observation framework), unidirectional data flow, `@MainActor` UI state. Mirrors the Android ViewModel + `StateFlow` design.
- **Photos:** PhotoKit. `PHAsset` metadata only in memory; images via `PHCachingImageManager` at card size; prefetch the next 3 with `startCachingImages`.
- **Storage:** `{{PERSISTENCE}}` for reviewed IDs, the pending queue and created albums. `UserDefaults`/`@AppStorage` for settings, stats and recent albums (replaces Android DataStore).
- **IDs:** Android uses MediaStore `Long` IDs; iOS uses `PHAsset.localIdentifier` (`String`). All stored IDs are strings.
- **Dependency injection:** a small manual `AppContainer` created in the `App` struct and passed via `.environment(...)`, same idea as Android.

Proposed layout (adjust to match the Android structure you find):

```
{{IOS_DIR}}/
├── SwipeSort.xcodeproj
├── SwipeSort/
│   ├── SwipeSortApp.swift            // @main, builds AppContainer, ModelContainer
│   ├── AppContainer.swift
│   ├── Data/
│   │   ├── Media/MediaItem.swift      // id(localIdentifier), isVideo, created, pixelSize, duration, sizeBytes?, albums
│   │   ├── Media/MediaRepository.swift// fetches, albums, PHPhotoLibraryChangeObserver
│   │   ├── Media/MediaActions.swift   // performChanges: delete, add to album, create album
│   │   ├── Media/ImageLoader.swift    // PHCachingImageManager wrapper + prefetch
│   │   ├── Store/Models.swift         // SwiftData @Model: ReviewedItem, PendingAction, CreatedAlbum
│   │   └── Prefs/SettingsStore.swift
│   ├── Domain/Action.swift, Album.swift, Filter.swift, AlbumNameValidator.swift
│   ├── UI/
│   │   ├── Theme/ (colors, card style)
│   │   ├── Permission/PermissionView.swift
│   │   ├── Swipe/SwipeView.swift, SwipeViewModel.swift, CardStack.swift, SwipeCard.swift
│   │   ├── Album/AlbumPickerSheet.swift
│   │   ├── Review/ReviewView.swift, ReviewViewModel.swift
│   │   ├── Viewer/ViewerView.swift
│   │   ├── Filter/FilterSheet.swift
│   │   └── Settings/SettingsView.swift
│   ├── Debug/SeedTestPhotos.swift    // #if DEBUG only
│   ├── Assets.xcassets               // AppIcon, AccentColor, Keep/Delete/Album/Accent colors
│   ├── Localizable.xcstrings         // ported from Android strings.xml
│   └── PrivacyInfo.xcprivacy
└── SwipeSortTests/                   // Swift Testing
```

---

## 5. Android → iOS mapping (starting point for `IOS_PARITY.md`)

| Android (reference) | iOS equivalent | Status |
|---|---|---|
| Jetpack Compose | SwiftUI | same |
| `MediaStore` query of images + videos | `PHAsset.fetchAssets(with:)` with `NSPredicate` on `mediaType`, sorted by `creationDate` | same |
| `ContentObserver` | `PHPhotoLibraryChangeObserver` | same |
| Coil + prefetch 3 | `PHCachingImageManager` + `startCachingImages` | same |
| Room | SwiftData (or Core Data) | same |
| DataStore | `UserDefaults` / `@AppStorage` | same |
| ExoPlayer viewer | AVKit `VideoPlayer` with `PHImageManager.requestPlayerItem` | same |
| Haptics (`LocalHapticFeedback`) | SwiftUI `.sensoryFeedback` / `UIImpactFeedbackGenerator` | same |
| Permissions `READ_MEDIA_*` | `PHPhotoLibrary.requestAuthorization(for: .readWrite)` | same |
| Android 14 "Select photos" partial access | iOS **Limited** access (`.limited`) → banner "You gave access to some photos only — Change" → `PHPhotoLibrary.shared().presentLimitedLibraryPicker(from:)` | same idea |
| Denied → Open Settings | `UIApplication.openSettingsURLString` | same |
| Album = **folder**; move = change `RELATIVE_PATH` (photo leaves old folder) | Album = **`PHAssetCollection` (a reference)**. A photo can be in many albums and always stays in the main Library. "Move" = add to the target album (`PHAssetCollectionChangeRequest.addAssets`) | **adapted**, see `{{MOVE_SEMANTICS}}` |
| — | `{{MOVE_SEMANTICS}} = add-only`: just add to the target album (safest, recommended). `add-and-remove`: also remove from the source album, **only** if the source is a user-created album (smart albums like Recents/Screenshots can't be edited) | decision |
| "+ New album" (folder created on first move) | `PHAssetCollectionChangeRequest.creationRequestForAssetCollection(withTitle:)` at Apply time; until then remember the name locally (same as Android) | same |
| `createWriteRequest` dialog before moves | No system dialog for album edits on iOS → in-app confirmation on Review if anything is removed from an album | adapted |
| `createTrashRequest` (one system dialog) | `PHAssetChangeRequest.deleteAssets` → **one iOS system dialog** for the batch → photos go to **Recently Deleted** (~30 days) | same |
| Delete mode: trash vs **permanent** | iOS apps can't delete permanently; always Recently Deleted | **skipped** (hide the setting) |
| In-app **Trash / Restore** screen | PhotoKit cannot list or restore Recently Deleted. Replace with an info row: "Deleted photos are in Photos → Albums → Recently Deleted for ~30 days", plus a local log of what SwipeSort deleted (for stats only) | **adapted** |
| "Skip confirmation dialogs" (`MANAGE_MEDIA`) | No iOS equivalent; the delete dialog can't be skipped | **skipped** |
| Debug "Seed 40 test photos" (`MediaStore.insert`) | `#if DEBUG`: draw colored numbered images and save with `PHAssetCreationRequest` into a "SwipeSortTest" album | same |
| File size from `SIZE` column | No public size property on `PHAsset`; estimate from `PHAssetResource` and show "≈" or hide when unknown. Explain the choice to me. | adapted |
| APK sharing (M6) | Free team: install from Xcode, expires in 7 days. Paid: **TestFlight** or **Ad Hoc** (`{{DISTRIBUTION}}`) | adapted |
| `{{SKIP_FEATURES}}` | — | owner's choice |

Verify every "same"/"adapted" claim against the current Apple docs and on the real iPhone. If something here turns out wrong, fix the table and tell me.

---

## 6. Shared constants and rules to port exactly

Take the real values from the Kotlin code. If they differ from these spec values, use the code's values:

- Swipe commit threshold: **30% of screen width**, or a fling above ~1,000 pt/s
- Card rotation: up to **±12°** with the drag. KEEP/DELETE stamp opacity = `min(1, |offsetX| / threshold)`
- Long-press: **~0.45 s** without moving more than **10 pt**. Long-press must not fire once a drag starts; no drag while the album sheet is open
- Haptics: light when crossing the threshold, medium on commit and long-press
- Undo: unlimited steps within the session; snackbar/toast **4 s** ("Deleted · Undo", "Moved to <Album> · Undo")
- Card stack shows the top 3; prefetch the next 3
- Album name rules: 1–40 characters, trimmed, none of `/ \ : * ? " < > |`, no leading dot; if the name exists, reuse that album
- Recent albums: last **3** used
- Colors: Keep `#22C55E`, Delete `#EF4444`, Album `#3B82F6`, Accent `#7C3AED`. Card corner radius **24 pt**; spring animations ~300 ms; tap targets ≥ 44 pt (iOS minimum; Android used 48 dp)
- Filters: Show (Photos/Videos/Both), Order (Newest/Oldest/Random with a stored seed/Largest), From album, Date range
- Counter "N left" = matches the filter, not reviewed, not pending
- On every launch, drop stored IDs whose asset no longer exists
- Performance: 50,000+ items smooth, first card within ~1 s, corrupt image → placeholder but still swipeable
- All user-visible strings come from Android `strings.xml` → `Localizable.xcstrings`

---

## 7. Files, configuration and assets to prepare

Create these during the milestone where they're needed, and explain each one to me the first time:

- **Xcode project** created by **me in the Xcode wizard** (you give me the click-by-click steps in I0): iOS → App, Product Name `SwipeSort`, Interface **SwiftUI**, Language **Swift**, Storage **None** (we add SwiftData by hand), Testing System **Swift Testing**, saved to `{{REPO_PATH}}/{{IOS_DIR}}`, "Create Git repository" **unchecked** (the repo already exists). Recent Xcode versions keep the project in sync with the files in the folder, so the Swift files you write are included automatically. Check this and tell me if any file has to be added by hand.
- **Build settings:** deployment target `{{MIN_IOS}}`, bundle ID `{{BUNDLE_ID}}`, iPhone (+ iPad allowed), portrait only on iPhone, display name "SwipeSort", version `1.0` / build `1`.
- **Info.plist keys** (Target → Info, or `INFOPLIST_KEY_*` build settings):
  - `NSPhotoLibraryUsageDescription`: "SwipeSort shows your photos one at a time so you can keep, delete or file them. Nothing leaves your phone."
  - `NSPhotoLibraryAddUsageDescription`: needed for the debug seeding and album creation
  - `PHPhotoLibraryPreventAutomaticLimitedAccessAlert` = `YES` (we show our own "limited access" banner)
- **Entitlements:** none needed (no iCloud/CloudKit, no network, no push). Don't add capabilities.
- **`PrivacyInfo.xcprivacy`:** declare no tracking, no collected data, and the required-reason API for `UserDefaults` (`CA92.1`) plus any others you actually use.
- **Assets.xcassets:** `AppIcon` (single 1024×1024: port the Android icon design, two stacked rounded cards with a check mark on a violet gradient, original art only), named colors Keep/Delete/Album/Accent with dark variants, `AccentColor` = violet.
- **Localizable.xcstrings:** ported from Android `strings.xml`.
- **Data models:** SwiftData `@Model`s `ReviewedItem(assetId)`, `PendingAction(assetId, kind: delete|move, targetAlbumId?, targetAlbumName?, sizeBytes?, queuedAt, order)`, `CreatedAlbum(name, createdAt)`, `DeletedLog(assetId, name, sizeBytes?, deletedAt)` for stats. Mirror the Room entities you find.
- **`.gitignore` additions** for `{{IOS_DIR}}`: `xcuserdata/`, `*.xcuserstate`, `DerivedData/`, `build/`, `.swiftpm/`, `*.ipa`, `*.dSYM.zip`, `.DS_Store`.
- **`docs/IOS_PROGRESS.md`**, **`docs/IOS_PARITY.md`**, **`docs/05_IOS_SPEC.md`**, **`docs/06_IOS_BUILD_PLAN.md`**, **`ios/SHARED_CONSTANTS.md`** (from Step C).
- Update the root **`CLAUDE.md`** with a short iOS section (where the project is, build commands, golden rules) so future sessions pick it up.

---

## 8. Building, running and signing (reference)

```bash
cd {{REPO_PATH}}/{{IOS_DIR}}
xcodebuild -list                                            # schemes
xcrun simctl list devices available                         # pick a simulator name
xcodebuild -scheme SwipeSort -destination 'platform=iOS Simulator,name=<iPhone model>' build
xcodebuild -scheme SwipeSort -destination 'platform=iOS Simulator,name=<iPhone model>' test
xcrun devicectl list devices                                # is my iPhone connected?
```

- **Simulator:** has a few sample photos; drag more images from Finder onto the simulator window, or use the debug seeder.
- **iPhone (first time), steps for me:** connect it by cable → tap **Trust This Computer** → in Xcode pick the phone as the run destination → Target → Signing & Capabilities → tick *Automatically manage signing* → Team = my Personal Team (or paid team) → **Run ▶** → on the iPhone: Settings → Privacy & Security → **Developer Mode** → On → restart → confirm. With a free team, also: Settings → General → VPN & Device Management → trust my developer certificate.
- **Free Personal Team:** the app stops opening after **7 days**; just Run from Xcode again. It can only go on my own devices.
- **Sharing with friends (I6, needs a paid account):** **TestFlight** (friends install the TestFlight app; external testers need a quick Apple beta review) or **Ad Hoc** (register each friend's iPhone ID, max 100 iPhones per year). Never published on the App Store.

---

## 9. Milestones (mirror of the Android plan; one at a time, wait for "next")

- **I0 — Mac check + plan + empty project:** Steps A–C above; then I create the Xcode project with your click-by-click steps; empty app builds on the simulator **and** runs on my iPhone; `.gitignore` updated; first commit.
- **I1 — Skeleton, permission, library loading:** theme, navigation, AppContainer, SwiftData + settings; permission screen (full / limited / denied); `MediaRepository` loads metadata; debug "Seed 40 test photos"; temporary screen "N photos found" + first photo.
- **I2 — Swipe stack, keep/delete queue, undo:** drag, rotation, stamps, threshold, fling, spring-back, haptics, bottom buttons; keep → reviewed, delete → pending; undo stack + toast; "N left"; All-done screen; prefetch; unit tests for queue/undo.
- **I3 — Touch-and-hold album picker:** long-press that doesn't fight the drag; sheet with search, recent chips, covers, counts, current album disabled; "+ New album" with validation; move queued, card flies up, undo works.
- **I4 — Review & apply:** Delete/Move tabs, un-mark, total size (or "≈"); Apply = album changes first, then **one** iOS delete dialog; result summary; cancel = nothing changes; "Recently Deleted" info row. I check in the iPhone **Photos** app that photos are in the right album and deleted ones are in Recently Deleted (and can be recovered there).
- **I5 — Filters, viewer, settings, polish:** filter sheet, full-screen viewer (zoom, video), settings (haptics, reset reviewed, stats, about/privacy), app icon, VoiceOver labels, Dynamic Type, smooth with a big library. Go through the acceptance checklist in `02_PRODUCT_SPEC.md` §12 (iOS-adapted) together.
- **I6 — Sharing (internal only):** depends on `{{APPLE_ACCOUNT}}` / `{{DISTRIBUTION}}`: archive, sign, TestFlight or Ad Hoc, and written step-by-step install instructions for my friends.

---

## 10. Definition of done (every milestone)

- Builds with zero errors and no new warnings; tests pass.
- Behavior matches the Android app / `02_PRODUCT_SPEC.md`, or the difference is recorded in `docs/IOS_PARITY.md` and I approved it.
- You told me exactly how to try it on my iPhone.
- `docs/IOS_PROGRESS.md` updated, work committed.

**Start now with §3 Step A only.** Show me the results table, then continue to Steps B and C, then stop and wait for me.
