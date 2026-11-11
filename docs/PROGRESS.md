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
- [ ] **M1 — Skeleton, permission, gallery loading**
- [ ] **M2 — Swipe stack, keep/delete queue, undo**
- [ ] **M3 — Touch-and-hold album picker**
- [ ] **M4 — Review & apply + Trash/restore**
- [ ] **M5 — Filters, viewer, settings, polish**
- [ ] **M6 — Shareable APK (internal only)**

## Notes

- Package name: `com.mirdula.swipesort`
- Test phone: Samsung Galaxy A55 5G (SM-A556E), connected over USB
- The wizard project was made with the **"No Activity"** template, not "Empty Activity": it has no screen, no MainActivity and no Jetpack Compose setup (only appcompat + material). It builds fine. **M1 must add** the Compose plugin and dependencies, `MainActivity` and the launcher entry in the manifest, and can drop appcompat/material if unused.
- compileSdk is 36.1, targetSdk 36, minSdk 30 (as the wizard set them).
- v2 idea (not building now): duplicate / similar-photo detection.

## Log

- 2026-11-11 — M0 started. Files prepared; waiting for the owner to run the PowerShell check and create the wizard project.
- 2026-11-11 — Environment checked by Claude. Environment variables and git settings fixed. Still waiting on the owner for: the wizard project in `android\` and plugging in the phone (`adb devices` was empty).
- 2026-11-11 — M0 finished. Owner created the wizard project and connected the phone; empty project builds; first commit made. Waiting for "next" before M1.
- Note: plain `java` in PowerShell finds an older Oracle Java 17 first. That is harmless — Gradle uses JAVA_HOME (Android Studio's Java 21).
