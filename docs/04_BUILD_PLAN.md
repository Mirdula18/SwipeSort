# 04 — Build plan (milestones)

Work **one milestone at a time**. At the end of each: build passes, owner has tried it on the phone, `docs/PROGRESS.md` updated, git commit.

Each milestone has a **prompt** the owner can paste into Claude Code. Tip: after each commit, type `/clear` to start the next milestone fresh.

---

## M0 — Environment check (no app code)

Claude runs (PowerShell) and reports:

```powershell
[Environment]::OSVersion.VersionString
git --version
java -version
$env:JAVA_HOME
$env:ANDROID_HOME; Get-ChildItem "$env:ANDROID_HOME\platforms"
adb version; adb devices
Test-Path C:\dev\SwipeSort\android\gradlew.bat
cd C:\dev\SwipeSort\android; .\gradlew.bat --version; .\gradlew.bat assembleDebug
```

Also: create `.gitattributes` (see `03_ANDROID_SPEC.md` §10) and check `android\.gitignore` excludes `build/`, `.gradle/`, `local.properties`, `keystore.properties`, `*.jks`.

Done when the empty wizard project builds and `adb devices` shows the phone.

> **Prompt:** Read CLAUDE.md and docs/. I'm on Windows. Do Milestone 0 from docs/04_BUILD_PLAN.md. Report what works and what's missing, and fix what you can.

---

## M1 — Skeleton, permission, gallery loading
- Dependencies, theme (dark, colors from spec), navigation, AppContainer, Room + DataStore.
- Permission screen: granted / limited (Android 14+ "Select photos") / denied.
- `MediaRepository` loads metadata; debug-only "Seed 40 test photos" in Settings.
- Temporary screen: "N photos found" + the first photo.

> **Prompt:** Do Milestone M1. Build it, install it on my phone with installDebug, and tell me what to check.

## M2 — Swipe stack, keep/delete queue, undo
- Card stack: drag, rotation, KEEP/DELETE stamps, 30% threshold, fling, spring-back, haptics, bottom buttons.
- Keep → Room "reviewed"; Delete → Room pending queue. Undo stack + snackbar.
- "N left" counter, All-done screen, prefetch next 3 images.
- Unit tests for queue/undo.

> **Prompt:** Do Milestone M2.

## M3 — Touch-and-hold album picker
- Long-press (no conflict with drag), album sheet: search, recent chips, covers, counts.
- "+ New album" with name validation; remember created albums locally.
- Move queued, card flies up, undo works.

> **Prompt:** Do Milestone M3.

## M4 — Review & apply + Trash/restore
- Review screen (Delete / Move tabs, un-mark, total size).
- Apply: `createWriteRequest` + RELATIVE_PATH moves, then `createTrashRequest`; result summary; cancel = nothing changes.
- Trash screen with Restore.
- Owner checks in the phone's own gallery app that moved photos are in the new album and deleted ones are gone (and come back after Restore).

> **Prompt:** Do Milestone M4. Then give me a step-by-step test with throwaway photos to confirm moving, deleting and restoring really work.

## M5 — Filters, viewer, settings, polish
- Filter sheet (type, order, album, date), full-screen viewer (zoom, ExoPlayer video), Settings (haptics, delete mode, "Skip confirmation dialogs" → Media management access, reset, stats), app icon, TalkBack labels, smooth with a big gallery.
- Go through the acceptance checklist in `02_PRODUCT_SPEC.md` §12 together.

> **Prompt:** Do Milestone M5 and go through the acceptance checklist with me.

## M6 — Shareable APK (internal only)
- Keystore (outside the repo, backed up), signing config via `keystore.properties`, R8, version bump, `assembleRelease`.
- Install on own phone; written instructions for installing on other people's phones (see `03_ANDROID_SPEC.md` §11).

> **Prompt:** Do Milestone M6 — make a signed release APK I can share internally. Walk me through creating and backing up the keystore.

---

## Tips for the owner

- If something looks wrong on the phone, describe exactly what you did and what you saw, or paste a screenshot into Claude Code.
- If Claude hits the same error 3 times, ask it to explain the error simply and propose two different approaches.
- `git log --oneline` shows saved checkpoints. To throw away unfinished changes: ask Claude to "go back to the last commit".
