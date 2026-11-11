# SwipeSort (Android) — instructions for Claude Code

SwipeSort is a "Tinder for your photo gallery" for **Android phones**. The user sees one photo at a time as a card:

| Gesture | Action |
|---|---|
| Swipe **right** | **Keep** (never show this photo again) |
| Swipe **left** | **Delete** (queued, then moved to the Android system trash after one confirmation) |
| **Touch and hold** | Open the **album picker** → move the photo into an existing album (folder) or a new one |

- **Platform:** Android only, native **Kotlin + Jetpack Compose**, in `android/`.
- **Dev machine:** **Windows** PC (PowerShell). Use `.\gradlew.bat`, Windows paths, and PowerShell syntax in anything you tell the owner to run.
- **Internal use only.** Never published to Google Play. Shared as an APK file. Don't add Play-only things (App Bundles, Play Billing, in-app review/update, Play Integrity, store listing assets).

## Read these before writing any code

1. `docs/02_PRODUCT_SPEC.md` — what the app does. **Source of truth for behavior.**
2. `docs/03_ANDROID_SPEC.md` — architecture, APIs, permissions, build commands, Windows gotchas.
3. `docs/04_BUILD_PLAN.md` — the milestones, in order. Work on **one milestone at a time**.
4. `docs/01_SETUP_WINDOWS.md` — how the PC was set up (paths, env vars). Use it to fix tool problems.
5. `docs/PROGRESS.md` — create it if missing; update it at the end of every milestone.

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
