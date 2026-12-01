# SwipeSort iOS — progress

Updated at the end of every milestone. One milestone at a time; the next one starts only when the owner says "next". Plan: `06_IOS_BUILD_PLAN.md`.

Repo on this Mac: `/Users/sathyasheela/mir projects/SwipeSort` (not the default `~/dev/SwipeSort`; the owner chose to keep it here. The folder name has a space, so commands quote the path.)

## Milestones

- [x] **I0 — Mac check, plan, empty project** (done 2026-12-01)
  - [x] Step A: Mac checked (2026-12-01)
    - macOS 26.5.2 on an **Intel** Mac (`x86_64`), 16 GB RAM, ~390 GB free
    - App Store Xcode is "not compatible with your Mac" → installed **Xcode 26.6** (Universal .xip from developer.apple.com) into `/Applications/Xcode.app`
    - `xcode-select` → Xcode, license accepted, first-launch done, iOS 26.5 Simulator runtime downloaded
    - git 2.50.1, name/email already set (kept)
    - Homebrew and CocoaPods not installed (not needed)
  - [x] Step B: repo and Android code read; differences reported
  - [x] Step C: `IOS_PARITY.md`, `05_IOS_SPEC.md`, `06_IOS_BUILD_PLAN.md`, this file, `ios/SHARED_CONSTANTS.md`
  - [x] Owner reviewed the parity table and answered decisions D1–D4
  - [x] Xcode project created in `ios/` — written by Claude instead of the wizard (owner's request): `SwipeSort.xcodeproj` (folder-synchronised groups), app + Swift Testing target, shared scheme
  - [x] Build settings (iOS 17.0, `com.mirdula.swipesort`, iPhone portrait only, display name, 1.0 / 1), photo-library texts, `SwipeSort-Info.plist` (limited-access alert off), `PrivacyInfo.xcprivacy`, violet AccentColor, `.gitignore` / `.gitattributes`, `CLAUDE.md` iOS section
  - [x] Empty app builds (0 errors, 0 warnings), 1 test passes, runs on the iPhone 17 Pro Max Simulator
  - [x] Apple ID added in Xcode (Personal Team "Mirdula R"); iPhone 13 Pro Max paired, Developer Mode on
  - [x] Empty app runs on the iPhone (owner trusted the developer certificate in VPN & Device Management)
  - [x] First iOS commit
- [x] **I1 — Skeleton, permission, library loading** (done 2026-12-01, owner confirmed on the iPhone)
  - [x] Theme (Android colours, follows system light/dark), NavigationStack, `AppContainer`, SwiftData models (ReviewedItem, PendingAction, CreatedAlbum, DeletedLog, SizeCache), `SettingsStore` (UserDefaults)
  - [x] Welcome screen with gesture legend, "Nothing is deleted…", iCloud warning; Full / Limited (banner + Change → iOS picker) / Denied (Open Settings); re-checked when the app comes back to the front
  - [x] `MediaRepository` / `PhotoLibraryReader`: metadata only, off the main thread; `PHPhotoLibraryChangeObserver`; prune of missing ids at launch (full access only)
  - [x] `ImageLoader`: local copy first, iCloud download only when needed (D4)
  - [x] DEBUG only: "Seed 40 test photos" (album SwipeSortTest, dated 5 days apart) and "Test mode: only show SwipeSortTest album". Checked: the Release build contains neither.
  - [x] Temporary screen "N photos found" + newest photo
  - [x] 0 warnings; 1 placeholder test passes; tried in the Simulator; installed on the iPhone
- [x] **I2 — Swipe stack, keep/delete queue, undo** (done 2026-12-01, owner confirmed on the iPhone)
  - [x] Card stack: top + 2 behind, drag with rotation (±12°), KEEP/DELETE stamps, 30 % threshold or 1,000 pt/s fling, spring-back, fly-off 0.22 s; one touch handler for drag / hold / tap
  - [x] Haptics: light at the threshold, medium on commit (follows the haptics setting)
  - [x] Buttons ✕ ↶ 📁 ✓ (📁 enabled in I3)
  - [x] Keep → `ReviewedItem`; Delete → `PendingAction` (saved at once, survives closing the app)
  - [x] Unlimited undo + 4 s message ("Kept" / "Marked to delete", as in the Android code)
  - [x] "N left" (navigation title), Review badge, All-caught-up screen with session stats, empty-library text
  - [x] Card info strip: date · ≈ size (D2, `PHAssetResource` fileSize) and first user album or "No album"; videos: first frame + ▶ + duration; next 3 images pre-loaded
  - [x] 9 unit tests (ports of the Android queue/undo tests) pass; 0 warnings
- [x] **I3 — Touch-and-hold album picker** (done 2026-12-01, owner confirmed on the iPhone)
  - [x] Touch and hold 0.45 s without moving > 10 pt (same touch handler as the drag, so they never fight); haptic; card lifts ×1.04; no drag while the sheet is open
  - [x] Sheet: search, "+ New album" (name rules, "n / 40", errors), Recent chips (last 3), user albums alphabetical with cover + count, albums the photo is already in disabled ("This photo is here now")
  - [x] New album names remembered in `CreatedAlbum` until Apply; an existing name (any capitals) is reused
  - [x] Pick → sheet closes → card flies up → MOVE queued (album id or new name) → "Moved to <Album> · Undo"; blue 📁 button opens the same sheet
  - [x] 28 tests pass (album-name rules, recent albums, picker list, new-name reuse, move + undo); 0 warnings
- [x] **I4 — Review & apply** (done 2026-12-01, owner checked in the Photos app with SwipeSortTest photos)
  - [x] Review screen: Delete / Move tabs, 3-column grid, tap to un-mark, "Frees ≈ …" (+ "or more" when a size is unknown), moves grouped by album ("New album" marked)
  - [x] Apply: in-app summary with the iCloud warning first; then album additions (creates new albums; never removes from an album), then ONE `PHAssetChangeRequest.deleteAssets` → iOS's own dialog
  - [x] Cancel in iOS's dialog → deletes stay queued ("Partly done" / "Cancelled"); failed album additions listed and dropped; result "Deleted · Moved · Freed ≈"
  - [x] Stats (all time) and a `DeletedLog`; Settings row explaining Photos → Recently Deleted (~30 days)
  - [x] Test mode safety: Review only shows / touches SwipeSortTest photos; other queued photos stay untouched
  - [x] 36 tests pass (8 new Review tests); tried for real in the Simulator (cancel + delete)
- [x] **I5 — Filters, timeline, viewer, settings, polish** (done 2026-12-01; acceptance checklist 13/13 pass)
  - [x] Filter sheet: Show / Order (Largest measures sizes once, then remembered) / Date (timeline) / From album (own + Screenshots, Selfies, Favourites, Videos, Live Photos); "Clear all"; violet icons + "March 2024 · Album" line when active
  - [x] Timeline: months newest first, counts, ≈ size, 8 previews, year chips, "All dates"; "<Month> is done 🎉" / "Nothing left for this filter" screen
  - [x] Viewer: pinch zoom to 5×, double-tap 2.5×, pan; videos with AVKit (local first, iCloud only if needed); pauses in background
  - [x] Settings: haptics, include videos, Recently Deleted info, reset reviewed (with confirmation), all-time stats, about; Android-only items left out
  - [x] App icon from `logo/`; VoiceOver labels + card actions; system text styles (Dynamic Type)
  - [x] 50 tests pass (incl. 9 filter/timeline ports, 4 stack-filter tests, a 50,000-item speed test: 0.9 s for filter + shuffle + timeline in a debug build)

### Acceptance checklist (02_PRODUCT_SPEC.md §12, iOS-adapted)

| # | Check | Result |
|---|---|---|
| 1 | First launch shows the welcome screen; denied and limited access both handled | **pass** (welcome seen in I1; denied + limited re-checked 2026-12-01) |
| 2 | Right swipe keeps; a kept photo never reappears after closing and reopening the app | **pass** |
| 3 | Left swipe queues a delete; nothing is deleted until Review → Apply → iOS's dialog | **pass** |
| 4 | Touch-and-hold opens the album picker; picking queues a move; a new album works | **pass** |
| 5 | Undo works for keep, delete and move, several steps back | **pass** |
| 6 | Apply: photos are in the right album in Photos; deleted ones are in Recently Deleted and can be recovered | **pass** |
| 7 | Tested on the owner's iPhone 13 Pro Max (iOS 26.6.2) | **pass** (all checks done on it) |
| 8 | Cancelling iOS's delete dialog deletes nothing (queue stays) | **pass** |
| 9 | Queue survives closing and reopening the app | **pass** |
| 10 | Filters (type, order, album, month) work and the counter updates | **pass** |
| 11 | Videos show a frame + duration and play in the viewer | **pass** |
| 12 | Smooth with a large library (no jank while swiping) | **pass** (owner's real library, swipe right + undo only; 50,000-item speed test) |
| 13 | No network code; nothing leaves the phone | **pass** (code search + built app: no network APIs; works in Airplane Mode) |
- [x] **I6 — Sharing (internal only)** (done 2026-12-01)
  - [x] Owner is on the **free** Apple account → no sharing with friends possible; 7-day limit explained; weekly refresh (also over Wi‑Fi) written down in `docs/IOS_SHARING.md`, with what changes on the paid program
  - [x] Release build checked: no seeding, no Test mode, no Test-mode text, no network APIs, only Apple frameworks, no extra entitlements, privacy manifest included; Release permission text without "test builds"
  - [x] `CLAUDE.md` iOS section updated (status, account, code map, install commands); tagged `ios-v1.0`

## Decisions

| # | Decision | Answer |
|---|---|---|
| D1 | Move semantics | **add-only** (2026-12-01) |
| D2 | Photo sizes | **a)** read the size, shown as "≈" (2026-12-01) |
| D3 | Bundle ID | **`com.mirdula.swipesort`** (2026-12-01) |
| D4 | iCloud-only photos | **yes, local first**: always use the copy on the phone; only when a photo isn't on the phone, let Photos download it from iCloud (2026-12-01) |

## Notes

- Test iPhone: **iPhone 13 Pro Max**, iOS 26.6.2 (screen 428 × 926 pt, ProMotion 120 Hz). Closest Simulator: iPhone 17 Pro Max.
- Xcode 26.6 is the newest Xcode that runs on this Intel Mac. It fully supports iOS 26. Later TestFlight uploads (I6) may need a newer Xcode on an Apple-silicon Mac.
- The Android `strings.xml` only holds the app name; all texts are written inside the Kotlin screens. iOS texts are ported from there.

## Log

- 2026-12-01 — I0 started. Step A done (Xcode 26.6 installed by hand because the App Store version needs Apple silicon). Steps B and C done. Waiting for the owner to review `IOS_PARITY.md`.
- 2026-12-01 — Owner asked Claude to create the Xcode project instead of using the wizard; Claude wrote `ios/SwipeSort.xcodeproj` by hand. Builds with 0 warnings, test passes, runs on the Simulator.
- 2026-12-01 — `.xcodeproj` files open in VS Code by default on this Mac; open the project with `open -a Xcode ios/SwipeSort.xcodeproj` (or Xcode → Open Existing Project).
- 2026-12-01 — Owner added the Apple ID, paired the iPhone 13 Pro Max, turned on Developer Mode and ran the app from Xcode. **I0 done.** Waiting for "next" before I1.
- 2026-12-01 — I1 built, tried in the Simulator, installed on the iPhone; owner said "next". Committed.
- 2026-12-01 — I2 built, installed on the iPhone; owner said "next". Committed.
- 2026-12-01 — I3 built, installed on the iPhone; owner said "next". Committed.
- 2026-12-01 — I4 built and installed; owner checked albums and Recently Deleted in the Photos app and said "next". Committed.
- 2026-12-01 — I5 built and installed; acceptance checklist 13/13 pass on the iPhone; owner said "next". Committed.
- 2026-12-01 — I6 done on the free account: Release build checked, IOS_SHARING.md written, CLAUDE.md updated, tagged ios-v1.0.
