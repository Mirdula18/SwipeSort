# 05 — Sharing SwipeSort (internal only)

SwipeSort is never published to Google Play. It is shared as one file: `SwipeSort-<version>.apk`.

The current file is in the project folder: `release\SwipeSort-1.0.apk`

---

## Installing on another Android phone

Needs Android 11 or newer.

1. Send the APK to the phone (WhatsApp, Google Drive, email, or a USB cable).
2. On the phone, tap the file.
3. The first time, Android says the app you opened it from (e.g. WhatsApp or Files) is not allowed to install apps. Tap **Settings**, turn on **Allow from this source**, then go back.
4. Tap **Install**.
5. If Play Protect warns about an unknown developer, tap **More details → Install anyway**. This is expected: the app is not from the Play Store.
6. Open **SwipeSort** and tap **Allow access to photos → Allow all**.

What to tell people:

- Swipe right = keep, swipe left = delete, touch and hold = move to an album.
- Nothing is deleted or moved until they open **Review** and tap **Apply**, and Android asks them to confirm.
- Deleted photos go to the trash for about 30 days and can be restored from **Settings → Trash**.
- The app works offline. Photos never leave the phone.

Installing a newer version later: just install the new APK the same way. It updates the app and keeps its data. Do **not** uninstall first.

---

## Making a new version to share (owner)

1. Ask Claude Code: "Make a new release APK." It will:
   - raise `versionCode` by 1 and change `versionName` in `android\app\build.gradle.kts`,
   - run `.\gradlew.bat assembleRelease` in `android\`,
   - copy `android\app\build\outputs\apk\release\app-release.apk` to `release\SwipeSort-<versionName>.apk`.
2. Install it on your own phone first (plug in the phone, then in `android\`: `adb install -r app\build\outputs\apk\release\app-release.apk`) and try it.
3. Send the file from `release\`.

---

## The signing key — do not lose it

| What | Where |
|---|---|
| Key file | `C:\dev\keys\swipesort.jks` (outside the project, never in git) |
| Password and settings | `android\keystore.properties` (git-ignored) and wherever you wrote the password down |
| Key name (alias) | `swipesort` |

- Every version must be signed with this same key. If the key file or the password is lost, new versions can't be installed over the old one: everyone would have to uninstall (losing the app's list of kept photos) and install again.
- Keep a copy of `swipesort.jks` on a USB stick or cloud drive, with the password.
- Never run `tools\make-keystore.ps1` a second time for this app; it refuses if the key already exists.
- Never send the key file or `keystore.properties` to anyone, and never commit them.

Debug builds (`.\gradlew.bat installDebug`) are signed with the same key, so they can be installed over the shared version and back without uninstalling.
