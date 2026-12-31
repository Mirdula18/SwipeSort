# SwipeSort (Android) — instructions for Claude Code

SwipeSort is a "Tinder for your photo gallery" for **Android phones**. The user sees one photo at a time as a card:

| Gesture | Action |
|---|---|
| Swipe **right** | **Keep** (never show this photo again) |
| Swipe **left** | **Delete** (queued, then moved to the Android system trash after one confirmation) |
| **Touch and hold** | Open the **album picker** → move the photo into an existing album (folder) or a new one |

- **Platform:** Android only, native **Kotlin + Jetpack Compose**, in `android/`.
- **Dev machine:** **Windows** PC (PowerShell). Use `.\gradlew.bat`, Windows paths, and PowerShell syntax in anything you tell the owner to run.
- **Google Play (decided 2026-12-14).** The app is being prepared for Google Play: see `docs/07_PLAY_STORE.md` (checklist) and `docs/play/` (listing texts, policy answers, privacy policy, graphics). Uploads are App Bundles (`bundleRelease`); every upload needs a higher `versionCode`. Still no Play Billing, ads, analytics, in-app review/update or Play Integrity. Any new permission or data use must also be reflected in `docs/play/listing.md` (Data safety) and the privacy policy.

## Read these before writing any code

1. `docs/02_PRODUCT_SPEC.md` — what the app does. **Source of truth for behavior.**
2. `docs/03_ANDROID_SPEC.md` — architecture, APIs, permissions, build commands, Windows gotchas.
3. `docs/04_BUILD_PLAN.md` — the milestones, in order. Work on **one milestone at a time**.
4. `docs/01_SETUP_WINDOWS.md` — how the PC was set up (paths, env vars). Use it to fix tool problems.
5. `docs/PROGRESS.md` — create it if missing; update it at the end of every milestone.
6. `docs/07_PLAY_STORE.md` — Google Play readiness checklist.

## Who you are working with

The owner is **not a professional developer**. So:

- When a step needs a click in Android Studio, Windows Settings, or on the phone, give **exact, numbered click-by-click instructions** and wait for them to confirm.
- Explain errors in plain language before fixing them.
- Never ask them to "just fix the Gradle config" — do it yourself.
- There is **no Python, Node, or other dev tooling** on this PC beyond what `01_SETUP_WINDOWS.md` installs (Android Studio, Git for Windows, Claude Code). Don't use or install anything else. Generate test data inside the app (debug-only seeding), not with scripts.

## Golden rules (do not break these)

1. **Never delete or move a user's photo without Android's own confirmation dialog** (`MediaStore.createTrashRequest` / `createDeleteRequest` / `createWriteRequest`), unless the user granted the "Media management" special access. No `File.delete()`, no raw file paths.
2. Deletes and moves are **queued first** and applied in a batch from the Review screen. A swipe never performs a destructive action by itself.
3. Default delete = **system trash** (recoverable ~30 days, with a Restore screen in the app). Permanent delete only if the user turns it on in Settings.
4. **100% offline.** No `INTERNET` permission, no network calls, no analytics, no ads, no crash-reporting SDKs. Photos never leave the phone.
5. Only the dependencies listed in `03_ANDROID_SPEC.md`. Ask before adding any other library.
6. **Build after every meaningful change** (`.\gradlew.bat assembleDebug`) and fix every error and warning you introduced before saying you're done.
7. Commit to git at the end of every milestone with a clear message (`git add -A; git commit -m "M3: album picker"`).

## Repository layout

```
C:\dev\SwipeSort\
├── CLAUDE.md                 ← this file
├── .gitattributes            ← you create it (see 03_ANDROID_SPEC.md §10)
├── docs\
│   ├── 01_SETUP_WINDOWS.md
│   ├── 02_PRODUCT_SPEC.md
│   ├── 03_ANDROID_SPEC.md
│   ├── 04_BUILD_PLAN.md
│   └── PROGRESS.md           ← you maintain this
└── android\                  ← created with the Android Studio "Empty Activity" wizard
    ├── gradlew.bat
    └── app\
```

## Quick commands (run from `C:\dev\SwipeSort\android`)

```powershell
.\gradlew.bat assembleDebug           # build
.\gradlew.bat installDebug            # build + install on the connected phone/emulator
.\gradlew.bat lint testDebugUnitTest  # checks
adb devices                           # is a phone connected?
adb logcat -s SwipeSort               # app logs
```

## Definition of done for any task

- `.\gradlew.bat assembleDebug` succeeds with zero errors.
- The behavior matches `docs/02_PRODUCT_SPEC.md`.
- You told the owner exactly how to try it on the phone (which button, which gesture).
- `docs/PROGRESS.md` is updated and the work is committed.

---

# SwipeSort for iPhone (iOS) — `ios/`

A second version of the same app for **iPhone**, built on a **Mac** (Intel, macOS 26, zsh). The Android rules above about Windows/PowerShell/Gradle apply only to `android/`. **Never change `android/`** while working on iOS — read it only.

## Read these first (iOS)

1. `docs/02_PRODUCT_SPEC.md` + the Android code — the functional reference (the Android code wins when they disagree).
2. `docs/IOS_PARITY.md` — what is the same / adapted / skipped on iOS, and the owner's decisions D1–D4.
3. `docs/05_IOS_SPEC.md` — iOS architecture, PhotoKit, build commands.
4. `docs/06_IOS_BUILD_PLAN.md` — milestones I0–I6, **one at a time**, wait for the owner's "next".
5. `docs/IOS_PROGRESS.md` — update it at the end of every milestone.
6. `ios/SHARED_CONSTANTS.md` — every number/colour shared with Android.

## Facts

- Repo on the Mac: `/Users/sathyasheela/mir projects/SwipeSort` — **the path has a space, always quote it**.
- Xcode **26.6** at `/Applications/Xcode.app` (the App Store Xcode doesn't run on this Intel Mac). Simulator runtime iOS 26.5.
- Project: `ios/SwipeSort.xcodeproj`, app target `SwipeSort`, tests `SwipeSortTests` (Swift Testing). Folder-synchronised groups: Swift files added under `ios/SwipeSort/` are built automatically.
- Bundle ID `com.mirdula.swipesort`, iOS 17.0+, SwiftUI + SwiftData + PhotoKit. **Apple frameworks only, no CocoaPods, no third-party packages** without asking.
- Test iPhone: iPhone 13 Pro Max, iOS 26.6.2. Closest Simulator: iPhone 17 Pro Max.
- **Status: iOS v1.0 done** (milestones I0–I6 complete, git tag `ios-v1.0`; acceptance checklist 13/13 pass).
- Apple account: **free Personal Team** (team `5YBF789YKS`). Installs expire after **7 days** → the owner presses Run in Xcode again (data is kept). No sharing with friends unless they join the paid program — see `docs/IOS_SHARING.md`.
- `.xcodeproj` opens in VS Code by default on this Mac: open it with `open -a Xcode ios/SwipeSort.xcodeproj`.
- DEBUG builds have "Seed 40 test photos" and "Test mode" (only the SwipeSortTest album) in Settings; Release builds contain neither (checked in I6). Keep Test mode ON when testing deletes/moves on the owner's phone.

## Code map (iOS)

- `App/` — `SwipeSortApp`, `RootView` (permission gate), `AppContainer` (manual DI, `appLog`).
- `Data/Media/` — `PhotoLibraryReader` (PhotoKit reads, off main), `MediaRepository` (`MediaSource`), `ImageLoader` (local first, D4), `SizeReader` (`SizeIndex`, D2), `MediaActions` (the ONLY code that changes the library).
- `Data/Store/` — SwiftData models + `QueueStore`; `Data/Prefs/SettingsStore` (UserDefaults).
- `Domain/` — `Action`, `Album` (+ `AlbumNames`, `RecentAlbums`), `Filter` (+ `MediaFilter`, timeline).
- `UI/` — `Swipe` (view, view model, `CardStack`, `SwipeCard`), `Album`, `Review`, `Filter`, `Timeline`, `Viewer`, `Settings`, `Permission`, `Common`, `Theme`. `Debug/SeedTestPhotos` is `#if DEBUG`.
- `SwipeSortTests/` — Swift Testing; fakes in `TestSupport.swift` (fake library, sizes, library changer, in-memory store).

## iOS golden rules

1. Delete photos **only** with `PHAssetChangeRequest.deleteAssets` inside `PHPhotoLibrary.shared().performChanges` (iOS shows its own confirmation). Never `FileManager` or file paths on photos.
2. Deletes and album changes are **queued** and applied in one batch from Review. A swipe never changes the library.
3. "Move to album" = **add to album only** (decision D1). Nothing is ever removed from an album.
4. Warn that with iCloud Photos on, deleting removes the photo from all devices; it stays in Recently Deleted ~30 days.
5. **100% offline**: no networking code. Images load **local first**; only if a photo isn't on the phone may Photos download it from iCloud (decision D4).
6. Build after every meaningful change and fix every error and warning you introduced.

## Commands (from `ios/`)

```bash
cd "/Users/sathyasheela/mir projects/SwipeSort/ios"
xcodebuild -scheme SwipeSort -destination 'platform=iOS Simulator,name=iPhone 17 Pro Max' -derivedDataPath build/DerivedData build
xcodebuild -scheme SwipeSort -destination 'platform=iOS Simulator,name=iPhone 17 Pro Max' -derivedDataPath build/DerivedData test
xcrun devicectl list devices
# install on the owner's iPhone (Debug, automatic signing with the Personal Team):
xcodebuild -scheme SwipeSort -configuration Debug -destination 'platform=iOS,name=iPhone' -derivedDataPath build/DerivedData -allowProvisioningUpdates build
xcrun devicectl device install app --device <id from 'list devices'> build/DerivedData/Build/Products/Debug-iphoneos/SwipeSort.app
```

End of every iOS milestone: build, tests, install on the iPhone, tell the owner exactly what to try, update `docs/IOS_PROGRESS.md`, `git add -A && git commit -m "I<n>: <summary>"`.

---

# SwipeSort for Linux — `linux/`

A desktop version for the owner's **Fedora Linux** PC (Hyprland), same idea as the Windows app in `desktop/`: open a folder, keep / delete / move each file, everything is queued and applied from Review. See `linux/README.md`.

- **Stack:** Python 3 + GTK 4 + libadwaita (PyGObject), GStreamer for video, Poppler for PDF. All come with Fedora; **no pip packages**, nothing else to install. The "no Python" rule above is about the Windows PC only.
- **Never change `android/`, `ios/` or `desktop/`** while working on `linux/`.
- `linux/swipesort/applier.py` is the ONLY code that moves or deletes files. Deletes go through `Gio.File.trash` only. A file without a Trash (`TrashUnsupported`) stays queued until the user answers "Delete for good" in its own dialog. Moves never overwrite.
- Data: `~/.local/share/swipesort/` (`$SWIPESORT_DATA` overrides it for tests). Write files atomically (`store._write_atomic`).
- Run: `./linux/swipesort.sh` · install to the app menu: `./linux/install.sh` (`--remove` to undo).
- Tests: `python3 -m unittest discover -s linux/tests` — must pass before committing.
- GUI checks without opening windows on the owner's screen: start `gtk4-broadwayd :7` and run with `GDK_BACKEND=broadway BROADWAY_DISPLAY=:7 WAYLAND_DISPLAY= DISPLAY=`; turn off `gtk-enable-animations` for screenshots.
- Commits: author `joedanields <joedanielajd@gmail.com>`, trailer `Co-authored-by: Mirdula18 <mirdula1801@gmail.com>`.
