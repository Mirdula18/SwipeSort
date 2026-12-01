# 06 — iOS build plan (milestones)

Work **one milestone at a time**. At the end of each: builds with zero errors and no new warnings, tests pass, the owner has tried it on the iPhone, `docs/IOS_PROGRESS.md` updated, git commit `I<n>: <summary>`. Then stop and wait for the owner to type **"next"**.

Specs: `05_IOS_SPEC.md` (how), `IOS_PARITY.md` (what differs from Android), `ios/SHARED_CONSTANTS.md` (numbers).

Test deletes and album changes with ~10 throwaway photos in a test album first, never with real photos.

---

## I0 — Mac check, plan, empty project

- Step A: Mac environment check (done: Xcode 26.6 on an Intel Mac, iOS 26.5 Simulator).
- Step B: read the repo and the Android code; report screens, flow, data, constants, code-vs-spec differences.
- Step C: `IOS_PARITY.md`, `05_IOS_SPEC.md`, this file, `IOS_PROGRESS.md`, `ios/SHARED_CONSTANTS.md`.
- Owner reviews the parity table and answers decisions D1–D4.
- Owner creates the Xcode project in `ios/` with the wizard (click-by-click steps from Claude): iOS App, SwipeSort, SwiftUI, Swift, Storage None, Swift Testing, no Git repository.
- Claude sets the build settings (iOS 17.0, bundle ID, portrait iPhone, display name, version) and Info.plist keys, adds `PrivacyInfo.xcprivacy`, updates `.gitignore` and adds an iOS section to `CLAUDE.md`.
- Owner adds their Apple ID in Xcode (Settings → Accounts) and connects the iPhone.

**Done when:** the empty app builds and runs on the Simulator **and** on the owner's iPhone, and the first iOS commit is made.

## I1 — Skeleton, permission, library loading

- Theme (colours, dark default, follows system), navigation, `AppContainer`, SwiftData models, `SettingsStore`.
- Permission screen: welcome / limited banner / denied with Open Settings; iCloud warning line.
- `MediaRepository` loads metadata, hides reviewed + pending ids, observes library changes, prunes missing ids (full access only).
- Debug-only "Seed 40 test photos" in Settings.
- Temporary screen: "N photos found" + the newest photo.

**Done when:** on the iPhone the welcome screen asks for access, "N photos found" matches the Photos app, limited access shows the banner, and seeding adds 40 dated photos in "SwipeSortTest" (Simulator).

## I2 — Swipe stack, keep/delete queue, undo

- Card stack: drag, rotation, KEEP/DELETE stamps, 30 % threshold, fling, spring-back, haptics, cards behind.
- Bottom buttons (delete, undo, album placeholder, keep); keep → `ReviewedItem`, delete → `PendingAction`.
- Unlimited undo + 4 s toast; "N left"; Review badge; All-caught-up and empty-library screens; prefetch next 3.
- Card info strip with date, size (D2) and album; iCloud spinner (D4).
- Unit tests for queue/undo (ports of the Android tests).

**Done when:** swiping right/left works smoothly on the iPhone, kept photos never come back after relaunch, nothing is deleted, undo goes back several steps, tests pass.

## I3 — Touch-and-hold album picker

- Long-press 0.45 s that never fights the drag; card lifts; no drag while the sheet is open.
- Sheet: search, "+ New album" with name rules and counter, Recent chips (3), user albums with covers and counts, albums the photo is already in disabled.
- Move queued, card flies up, toast "Moved to <Album> · Undo", undo works; album button in the bottom row.
- Unit tests: album names, picker list, recent albums, new-name reuse.

**Done when:** holding a card on the iPhone opens the picker every time without accidental swipes, a new album name can be queued, and undo brings the card back.

## I4 — Review & apply

- Review screen: Delete / Move tabs, 3-column grid, tap to un-mark, "Frees ≈ …", moves grouped by album.
- Apply: album additions (and new albums) first, then **one** iOS delete dialog; progress; result summary; failed items; cancel = nothing changes; "Recently Deleted" info; iCloud warning.
- If D1 = add-and-remove: in-app confirmation before removing from albums.
- Unit tests: apply order, cancel, failures.

**Done when:** with throwaway photos, the owner checks in the iPhone **Photos** app that photos are in the right album, deleted ones are in **Recently Deleted** and can be recovered there, and cancelling the iOS dialog changed nothing.

## I5 — Filters, timeline, viewer, settings, polish

- Filter sheet (Show, Order, Date via timeline, From album incl. smart albums), "Clear all"; Timeline screen (months, previews, year chips); "<Month> is done" screen.
- Full-screen viewer: pinch/double-tap zoom, video playback.
- Settings: haptics, include videos, Recently Deleted info row, reset reviewed, all-time stats, about/privacy, debug seed.
- App icon (from `logo/`), VoiceOver labels, Dynamic Type, smooth with a big library (test with seeded + real library).
- Go through the acceptance checklist (`02_PRODUCT_SPEC.md` §12, iOS-adapted) together.

**Done when:** every checklist item is ticked on the iPhone.

## I6 — Sharing (internal only)

- Depends on the Apple account: free = install from Xcode (7-day limit, written instructions for re-running); paid = archive, sign, TestFlight or Ad Hoc, plus step-by-step install instructions for friends (`docs/07_IOS_SHARING.md`).
- Check whether Xcode 26.6 is still accepted for TestFlight uploads; if not, plan the upload from an Apple-silicon Mac.

**Done when:** the chosen sharing route works for at least one other iPhone (or the owner decides to stay on the free route).
