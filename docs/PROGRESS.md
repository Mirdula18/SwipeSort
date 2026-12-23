# SwipeSort — progress

Updated at the end of every milestone. One milestone at a time; the next one starts only when the owner says "next".

Project folder on this PC: `C:\Users\joeda\Documents\Miru\SwipeSort` (the docs say `C:\dev\SwipeSort`; this path is also short and has no spaces, so it is fine).

## Milestones

- [x] **M0 — Environment check** (done 2026-11-11)
  - [x] Docs read (CLAUDE.md, 01–04)
  - [x] CLAUDE.md and docs/ moved to the project root (they were inside `SwipeSort-Android-Windows\SwipeSort-Android-Windows\`)
  - [x] `.gitattributes` created
  - [x] `.gitignore` created at the project root (build/, .gradle/, local.properties, keystore.properties, *.jks)
  - [x] Android Studio + its Java (jbr) found on the PC
  - [x] Android SDK found (platforms: android-33, 34, 36, 37.0)
  - [x] git 2.53 works; git `core.autocrlf=true` and `core.longpaths=true` set
  - [x] JAVA_HOME (Android Studio jbr, Java 21), ANDROID_HOME and PATH (adb, emulator) saved as user environment variables — need a **new** PowerShell / VS Code window to take effect
  - [x] adb 37.0.0 works (called by full path)
  - [x] Android project created with the wizard in `android\`
  - [x] `android\.gitignore` checked (added `build/`, `.gradle/`, `keystore.properties`, `*.jks`)
  - [x] `.\gradlew.bat assembleDebug` passes on the empty project (Gradle 9.4.1, AGP 9.2.1, Java 21)
  - [x] `adb devices` shows the phone
  - [x] First git commit
- [x] **M1 — Skeleton, permission, gallery loading** (done 2026-11-11, owner confirmed)
  - [x] Jetpack Compose added through the version catalog (Compose BOM 2026.09.00 + Kotlin Compose compiler plugin 2.3.21, same version as the Kotlin Gradle plugin)
  - [x] Dependencies: activity-compose, lifecycle, navigation-compose, Coil 3 (+ coil-video), Room (KSP), DataStore, coroutines
  - [x] `MainActivity` registered as the launcher activity; `SwipeSortApp` + `AppContainer`
  - [x] Theme (follows system light/dark, spec colours)
  - [x] Room database (reviewed, pending, created_album) + `SettingsStore`
  - [x] Permission screen: welcome / limited banner / denied with Open Settings; re-checked on resume
  - [x] `MediaRepository` loads metadata, hides reviewed + pending IDs, watches for gallery changes
  - [x] Temporary home screen: "N photos found" + newest photo
  - [x] Debug-only "Seed 40 test photos" in Settings (`src/debug`, empty twin in `src/release`)
  - [x] `assembleDebug`, `lintDebug` (0 errors), `testDebugUnitTest` pass; `installDebug` on the A55 OK
  - [x] Owner tested on the phone (photo count + seeding confirmed)
- [x] **M2 — Swipe stack, keep/delete queue, undo** (done 2026-11-11, owner confirmed)
  - [x] Card stack: top card + 2 peeking, drag with rotation (max 12°), KEEP/DELETE stamps, 30% threshold or fling (1000 dp/s), spring-back
  - [x] Haptics: light tick at the threshold, stronger one on commit (follows the stored haptics setting)
  - [x] Bottom buttons: delete, undo, keep (album button comes with M3)
  - [x] Keep -> Room `reviewed`; Delete -> Room `pending` queue (nothing is deleted)
  - [x] Undo stack (session only, any number of steps) + 4-second snackbar with Undo
  - [x] "N left" counter, pending badge, All-caught-up screen with session stats, empty-gallery message
  - [x] Pre-loads the next cards' images
  - [x] At launch (full access only): forgets kept/queued photos that no longer exist
  - [x] Settings: "Reset reviewed photos" with confirmation (brought forward from M5 to make testing easy)
  - [x] 10 unit tests for queue/undo (`SwipeViewModelTest`) pass; lint 0 errors
  - [x] Owner tested on the phone ("good")
- [x] **M3 — Touch-and-hold album picker** (done 2026-11-11, owner said "next")
  - [x] Touch and hold 0.45 s opens the picker (haptic, card lifts); a drag cancels the hold, and no drag can start while the picker is open
  - [x] Album sheet: search, "+ New album", Recent chips (last 3), all albums alphabetical with cover, folder path and count; current album shown but disabled
  - [x] New album: name rules from the spec; an existing name is reused; new names remembered in Room (`created_album`); new albums go to `Pictures/<name>/`
  - [x] Choosing an album: card flies up, MOVE queued in `pending`, snackbar "Moved to <Album> · Undo"; undo works
  - [x] Blue album button in the bottom row; top-right badge now counts deletes + moves
  - [x] Unit tests: 14 queue/undo/album tests + 5 album-name tests pass; lint 0 errors
  - [x] Checked on the A55 by Claude: hold opens the picker with the phone's albums, Back closes it, nothing queued
  - [x] Owner tested on the phone
- [x] **M4 — Review & apply + Trash/restore** (done 2026-11-11; owner said "next" and had emptied the queue, but did not report the move/delete/restore results in detail — re-check in the M5 acceptance pass)
  - [x] Review screen: Delete / Move tabs, thumbnails, "Frees ≈ …", tap to un-mark, moves grouped by album
  - [x] Apply: moves first (`createWriteRequest` then RELATIVE_PATH update, with DCIM/ and Movies/ fallbacks), then deletes (`createTrashRequest`, or `createDeleteRequest` in permanent mode); max 500 photos per Android dialog
  - [x] Cancel in Android's dialog = nothing changes, queue stays; result dialog "Deleted · Moved · Freed" with failed items listed
  - [x] Trash screen (Settings -> Trash): items from the last 30 days, Restore / Restore all via `createTrashRequest(false)`
  - [x] Room database v2 (new `trashed` table) with a migration, so the existing queue survived the update
  - [x] "Review N" button in the top bar and "Review & apply" on the All-caught-up screen
  - [x] Unit tests: 11 new (apply order, cancel, failed move, permanent mode, 500-chunks, trash/restore); 31 total pass; lint 0 errors
  - [x] Checked on the A55 by Claude: app opens after the database update, Review shows the owner's queue (51 deletes, 7 moves) with thumbnails. Apply was NOT pressed by Claude.
  - [ ] Owner tested moving, deleting and restoring with throwaway photos
- [ ] **M5 — Filters, viewer, settings, polish** (built 2026-11-11; owner said "next" on 2026-11-12 without reporting acceptance results)
  - [x] Filter sheet (tune icon): Show (both/photos/videos), Order (newest/oldest/random/largest), Date, From album; applied immediately; "Clear all"
  - [x] **Timeline** (calendar icon; owner's request): every month that still has photos, newest first, with photo/video counts, size and up to 8 preview thumbnails; year chips jump to a year; tap a month to clean only that month; "All dates" clears it. The chosen month is shown under "N left".
  - [x] "<Month> is done" screen with "Pick another month" when a filter runs empty
  - [x] Full-screen viewer: tap a card; photos pinch/double-tap zoom up to 5x, videos play with ExoPlayer controls
  - [x] Settings: haptics switch, include videos, delete permanently (with warning), "Skip confirmation dialogs" (opens Android's Media management page), Trash, Reset, all-time stats, About/privacy
  - [x] App icon from the owner's logo (done with M4)
  - [x] Seeded test photos now carry real dates (EXIF), spread 5 days apart, so the timeline/date filter can be tested
  - [x] Unit tests: 42 total pass (9 new filter/timeline tests, 2 new stack-filter tests); lint 0 errors
  - [x] Checked on the A55 by Claude: timeline (40 months), filter sheet, viewer and settings open without crashes
  - [ ] Acceptance checklist (02_PRODUCT_SPEC.md §12) gone through with the owner
- [ ] **M6 — Shareable APK (internal only)** (built and installed 2026-11-12; waiting for the owner's check of the release app)
  - [x] Keystore created by the owner with `tools\make-keystore.ps1` -> `C:\dev\keys\swipesort.jks` (alias `swipesort`); settings in `android\keystore.properties` (git-ignored)
  - [x] Signing config reads `keystore.properties`; debug builds use the same key so debug and release install over each other
  - [x] R8 minify + resource shrinking on for release (`isMinifyEnabled` / `isShrinkResources`): 4.5 MB vs 71 MB debug
  - [x] `assembleRelease` -> `release\SwipeSort-1.0.apk` (versionCode 1, versionName 1.0; git-ignored)
  - [x] Installed on the A55 keeping the app's data (backed up with run-as, reinstalled with the new key, restored, then release installed over it). Photo permission re-granted with adb. Log shows the gallery loading with the 92 kept/queued photos still hidden and no crashes.
  - [x] Sharing and key-backup instructions: `docs/05_SHARING.md`
  - [ ] Owner confirmed the key backup
  - [ ] Owner tried the release app's screens (Claude could not: the phone was in use, so only start-up and the log were checked)
- [ ] **UX update — group move + animations** (built 2026-12-14 on the Linux PC; waiting for the owner's test)
  - [x] Album picker: **"Select more"** → grid of the next photos (up to 300, grouped by day, "Select" per day, Select all / Clear) → "Choose album for N photos" → one album for all of them; one Undo takes the whole group back (`SwipeViewModel.moveGroup`)
  - [x] Swipe **up** on a card also opens the album picker (blue MOVE stamp while dragging up / while the picker is open)
  - [x] Animations: undone card flies back in from where it left; group cards fly up together; buttons squash on press and grow while the card is dragged towards them; green/red glow and tint while dragging; stamps grow in; "N left" counter rolls; Review badge bounces; session progress bar; screens cross-fade; All-caught-up screen with pulsing icon and stat tiles that slide in
  - [x] Card info strip redesigned (gradient over the photo, size chip, folder icon)
  - [x] Unit tests: 4 new (group candidates, group move + undo, group without the top card, undo marker)
  - [x] Built on the Linux PC (SDK in `~/Android/Sdk`): compile with 0 errors / 0 warnings, 46 unit tests pass
  - [x] Installed on the A55 by Claude. The owner chose to UNINSTALL the release app first (its key `swipesort.jks` is only on Windows), so the queue, kept list and Trash list were reset. The app on the phone is now signed with the Linux debug key: installing from Windows later needs an uninstall again (or copy the key to Linux).
  - [x] Checked by screenshot: card screen, album picker header with "Select more", photo grid with day headers, "Select" a day -> "19 photos" + "2 already here · 17 will move". Nothing was queued or moved by Claude.
  - [x] Fix after the phone check: empty selection circle had no backing and was invisible on white screenshots
  - [ ] Owner tried it on the A55

## Notes

- Package name: `com.mirdula.swipesort`
- Test phone: Samsung Galaxy A55 5G (SM-A556E), connected over USB
- The wizard project was made with the **"No Activity"** template, not "Empty Activity": it has no screen, no MainActivity and no Jetpack Compose setup (only appcompat + material). It builds fine. **M1 must add** the Compose plugin and dependencies, `MainActivity` and the launcher entry in the manifest, and can drop appcompat/material if unused.
- compileSdk is **37** (changed from 36.1 in M1: the current Compose/Navigation libraries refuse to build below 37). targetSdk 36, minSdk 30.
- The A55 runs **Android 17**. Its permission popup offers "Allow limited access / Allow all / Don't allow".
- Kotlin is pinned to 2.3.21 in the root `build.gradle.kts` (AGP 9.2.1 would default to 2.2.10). Keep `kotlin` in the version catalog equal for the Kotlin Gradle plugin and the Compose compiler plugin.
- Lint only reports "newer version available" notes (AGP 9.5.1, Kotlin 2.4.21, Coil 3.6.3, test libs). Left alone on purpose: the current set builds and works.
- The first build after adding libraries is slow (10–15 min of downloads) and once stalled; `.\gradlew.bat --stop` then building again fixed it.
- `android:allowBackup` is off and the wizard's backup-rule files were removed: stored photo IDs only make sense on the phone they came from.
- Seeded test photos all show today's date: MediaStore ignores the DATE_TAKEN we set because the JPEGs have no EXIF date. Fix before the date filter in M5 (write EXIF with the platform `android.media.ExifInterface`; no new library needed).
- New library in M5: Media3 1.11.1 (`media3-exoplayer`, `media3-ui`) — on the approved list. All-time stats only count what Apply did from M5 onward.
- Lint shows 2 "missing monochrome icon" notes for the new logo; harmless.
- The owner's phone has two different folders both named "Collage" (DCIM/Collage and Pictures/Collage); the picker shows the folder path under each name so they can be told apart. M4 must move by `targetRelativePath`, not by name.
- v2 idea (not building now): duplicate / similar-photo detection.

## Log

- 2026-11-11 — M0 started. Files prepared; waiting for the owner to run the PowerShell check and create the wizard project.
- 2026-11-11 — Environment checked by Claude. Environment variables and git settings fixed. Still waiting on the owner for: the wizard project in `android\` and plugging in the phone (`adb devices` was empty).
- 2026-11-11 — M0 finished. Owner created the wizard project and connected the phone; empty project builds; first commit made. Waiting for "next" before M1.
- 2026-11-11 — M1 built, installed on the A55 and committed. Welcome screen and system permission popup confirmed by screenshot. Waiting for the owner's test results.
- 2026-11-11 — M2 built, installed and committed. Waiting for the owner's test results.
- 2026-11-11 — M3 built, installed and committed. Waiting for the owner's test results.
- 2026-11-11 — App icon replaced with the owner's logo (`logo/Swipe, Sort, Save Photos.png`): scaled to 70% on a matching dark gradient so it fits Android's adaptive-icon safe zone; saved as `mipmap-xxxhdpi/ic_launcher_foreground.png`. No monochrome (themed) icon.
- 2026-11-11 — M4 built, installed and committed. Waiting for the owner's throwaway-photo test.
- 2026-11-11 — M5 built, installed and committed. Waiting for the acceptance pass with the owner.
- 2026-11-12 — Gradle's own files in `%USERPROFILE%\.gradle\wrapper\dists\gradle-9.4.1-bin` were corrupt (35 unreadable jars, `NoClassDefFoundError: org/apache/ivy/...`). Fix: stop the VS Code "Gradle for Java" helper (it locks the files), delete that folder, run `.\gradlew.bat --version` to re-download.
- 2026-11-12 — `optimization { enable = true }` (the wizard's new R8 DSL) fails in AGP 9.2.1 without an experimental flag; the classic `isMinifyEnabled` is used instead.
- 2026-11-12 — M6 release APK built, installed and committed.
- Note: plain `java` in PowerShell finds an older Oracle Java 17 first. That is harmless — Gradle uses JAVA_HOME (Android Studio's Java 21).
- 2026-12-14 — UX update (group move in the album picker, swipe up, animations) built on Linux, installed on the A55 (after uninstalling the release app, owner's choice) and committed. `android/local.properties` on the Linux PC points to `~/Android/Sdk` (Windows copy saved as `local.properties.windows-backup`).
- 2026-12-14 — Owner decided to publish on Google Play (replaces "internal use only"). Play readiness started: versionCode 2 / 1.1, release App Bundle builds and passes lint vital, 16 KB alignment checked, privacy policy + listing texts + Play Console answers + icon/feature graphic in `docs/play/`, checklist in `docs/07_PLAY_STORE.md`. Waiting on the owner: developer account, key, privacy-policy hosting, screenshot choice.
- 2026-12-22 — Play release check: in-app Privacy policy and Help links added; bundleRelease, lint, tests and assembleDebug pass. Blocked: upload key not on the Linux PC, website privacy/support pages return 404, decision needed on the Buy Me a Coffee button.
- 2026-12-22 — Buy Me a Coffee button removed. MECXN UTILITIES branding: shimmer loader (launch and photo loading), welcome screen and Settings footers. Not yet tried on a phone.
- 2026-12-23 — UPI tip button added, hidden until TIP_CREATORS in SettingsScreen.kt has a UPI ID. Untested with a real ID. Tips must go 100% to the creators with no perks (Play payments policy).
- 2026-12-23 — Creator UPI ID set; tip button now shows in Settings. Test a ₹1 payment on a real phone before release.
- 2026-12-23 — UPI link payment declined ("bank limit") while manual payment works; tip item now copies the UPI ID instead.
- 2026-12-23 — Owner put tipping on hold: TIP_CREATORS emptied (button hidden, code kept). Proceeding with the Play build.
- 2026-12-23 — applicationId changed to com.mecxn.swipesort before the first Play upload (Kotlin namespace unchanged).
- 2026-12-23 — New upload key created; first signed App Bundle built (com.mecxn.swipesort, 1.1 / code 2), tests pass, lint 0 errors.
