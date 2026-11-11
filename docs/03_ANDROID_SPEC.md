# 03 — Android technical spec (built on Windows)

Project root: `android/` (created by the Android Studio "Empty Activity" wizard — keep its Gradle wrapper, version catalog and plugin setup; update versions only if a build needs it).

## 1. Targets

| Setting | Value |
|---|---|
| minSdk | **30** (Android 11) — needed for `MediaStore.createTrashRequest` / `createWriteRequest` |
| compileSdk / targetSdk | **36** (Android 16) or the newest platform installed in the SDK |
| Language | Kotlin (latest stable that matches the wizard's AGP) |
| UI | Jetpack Compose + Material 3 |
| Build files | Kotlin DSL + `gradle/libs.versions.toml` |
| Package | whatever the owner entered in the wizard (e.g. `com.yourname.swipesort`) |

## 2. Allowed dependencies

Add via the version catalog. Use the latest stable versions compatible with the project's AGP/Kotlin.

- AndroidX core-ktx, activity-compose, lifecycle-runtime-compose, lifecycle-viewmodel-compose
- Compose BOM: ui, material3, material-icons-extended, animation, foundation
- Navigation Compose
- **Coil 3** (`io.coil-kt.coil3:coil-compose`) + `coil-video` for video frames
- **Room** (runtime, ktx, compiler via **KSP**) — reviewed IDs, pending queue, created albums
- DataStore Preferences — settings & stats
- Media3 ExoPlayer + `media3-ui` — video playback in the viewer
- kotlinx-coroutines-android
- Testing: JUnit, kotlinx-coroutines-test, Compose UI test, Room testing

Nothing else without asking. **No INTERNET permission. No Firebase/analytics.**

## 3. Manifest

```xml
<!-- Android 13+ -->
<uses-permission android:name="android.permission.READ_MEDIA_IMAGES" />
<uses-permission android:name="android.permission.READ_MEDIA_VIDEO" />
<!-- Android 14+ partial ("Select photos") access -->
<uses-permission android:name="android.permission.READ_MEDIA_VISUAL_USER_SELECTED" />
<!-- Android 11–12 -->
<uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE"
    android:maxSdkVersion="32" />
<!-- Optional: lets the user skip per-batch confirmation dialogs (Android 12+ special access) -->
<uses-permission android:name="android.permission.MANAGE_MEDIA"
    tools:ignore="ProtectedPermissions" />
```

Do **not** request `MANAGE_EXTERNAL_STORAGE` or `WRITE_EXTERNAL_STORAGE`.

Permission request:
- API 33+: request `READ_MEDIA_IMAGES` + `READ_MEDIA_VIDEO` (+ `READ_MEDIA_VISUAL_USER_SELECTED` on 34+) together.
- API 30–32: `READ_EXTERNAL_STORAGE`.
- Partial access (34+): `READ_MEDIA_VISUAL_USER_SELECTED` granted but not `READ_MEDIA_IMAGES` → show the "limited access" banner; tapping it re-requests the permissions (which re-opens the system picker).
- Re-check permission in `onResume` (user may change it in Settings).

## 4. Architecture

Single `:app` module, MVVM + unidirectional data flow.

```
app/src/main/java/<package>/
├── MainActivity.kt                 // edge-to-edge, theme, NavHost
├── SwipeSortApp.kt                 // Application: builds AppContainer (manual DI)
├── di/AppContainer.kt
├── data/
│   ├── media/MediaItem.kt          // id, uri, isVideo, name, mime, dateTaken, size, width, height, durationMs, bucketId, bucketName, relativePath
│   ├── media/MediaRepository.kt    // MediaStore queries, albums, observer for changes
│   ├── media/MediaActions.kt       // build IntentSenders, perform moves after grant
│   ├── db/AppDatabase.kt           // Room
│   ├── db/ReviewedDao.kt, PendingDao.kt, CreatedAlbumDao.kt
│   └── prefs/SettingsStore.kt      // DataStore
├── domain/
│   ├── Action.kt                   // sealed: Keep, Delete, Move(album)
│   ├── Album.kt                    // name, relativePath, coverUri, count
│   └── Filter.kt                   // type, order, album, dateRange
├── ui/
│   ├── theme/
│   ├── permission/PermissionScreen.kt
│   ├── swipe/SwipeScreen.kt, SwipeViewModel.kt, SwipeCard.kt, CardStack.kt
│   ├── album/AlbumPickerSheet.kt
│   ├── review/ReviewScreen.kt, ReviewViewModel.kt
│   ├── viewer/ViewerScreen.kt
│   ├── filter/FilterSheet.kt
│   └── settings/SettingsScreen.kt
└── debug/SeedTestPhotos.kt         // debug builds only (see §9)
```

ViewModels expose `StateFlow<UiState>`; screens collect with `collectAsStateWithLifecycle()`.

## 5. Reading the gallery

- Query `MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)` with
  `MEDIA_TYPE IN (MEDIA_TYPE_IMAGE, MEDIA_TYPE_VIDEO)` (respect the type filter).
- Columns: `_ID, MEDIA_TYPE, DISPLAY_NAME, MIME_TYPE, DATE_TAKEN, DATE_ADDED, SIZE, WIDTH, HEIGHT, DURATION, BUCKET_ID, BUCKET_DISPLAY_NAME, RELATIVE_PATH`.
- Build item URIs with `ContentUris.withAppendedId(Images/Video.Media.EXTERNAL_CONTENT_URI, id)` based on media type.
- Sort in SQL (`DATE_TAKEN DESC` with `DATE_ADDED` fallback; `SIZE DESC` for largest). Random = shuffle the ID list once per session with a stored seed.
- Load **metadata only** into memory (fine for 50k rows; run on `Dispatchers.IO`). Exclude reviewed IDs and pending IDs.
- Register a `ContentObserver` to refresh when the gallery changes outside the app.
- Albums = distinct `(BUCKET_ID, BUCKET_DISPLAY_NAME, RELATIVE_PATH)` with counts + newest item as cover, merged with locally created albums.

## 6. Images

- Coil `AsyncImage` with `size` = card size; enable `coil-video` decoder for video frames.
- Prefetch the next 3 items with `ImageLoader.enqueue(ImageRequest)`.
- Respect EXIF orientation (Coil does).

## 7. Swipe card implementation

- `CardStack` renders top 3 items; top card has `Modifier.pointerInput` handling:
  - `detectDragGestures` → `Animatable` offsetX/offsetY; rotation = `offsetX / width * 12f`.
  - Release: commit if `|offsetX| > 0.3 * width` or velocity > ~1,000 dp/s (use `VelocityTracker`), else `animateTo(0)` with spring.
  - Long press: `detectTapGestures(onLongPress = …, onTap = …)` in a **separate** `pointerInput` block; cancel long-press logic once drag slop is exceeded. Make sure the two don't fight (test it).
- Haptics: `LocalHapticFeedback` (`TextHandleMove` on threshold, `LongPress` on commit/long-press).
- Fly-off animation, then ViewModel `onAction(action)`.
- Stamps (KEEP/DELETE) as overlays with alpha = `min(1, |offsetX| / threshold)`.

## 8. Applying actions (the important part)

All of this lives in `MediaActions` + `ReviewViewModel`, launched from `ReviewScreen` with
`rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult())`.

**Moves (first):**
1. If `MediaStore.canManageMedia(context)` is false: `MediaStore.createWriteRequest(resolver, uris)` → launch → wait for `RESULT_OK`.
2. For each item: `resolver.update(uri, ContentValues().apply { put(RELATIVE_PATH, target) }, null, null)`.
   - Target for an existing album = that album's `RELATIVE_PATH`.
   - Target for a new album = `Pictures/<AlbumName>/` (images and videos).
   - If MediaStore rejects the path for that media type (`IllegalArgumentException`), retry with `DCIM/<AlbumName>/`, then `Movies/<AlbumName>/` for video. Log which path was used.
3. Collect per-item success/failure.

**Deletes (second):**
- Default: `MediaStore.createTrashRequest(resolver, uris, true)` → launch → `RESULT_OK` means done.
- Permanent mode: `MediaStore.createDeleteRequest(resolver, uris)`.
- Batch in chunks of ≤ 500 URIs per request if needed.
- Calculate freed space from stored `SIZE`.

Then clear successful entries from the Room queue, update stats, refresh.

**Trash / restore screen:**
- Save every trashed item (id, uri, name, size, trashedAt) in a Room table `TrashedItem`.
- Show items trashed in the last 30 days. To list them, query with `Bundle` arg `MediaStore.QUERY_ARG_MATCH_TRASHED = MediaStore.MATCH_ONLY` (trashed items are hidden from normal queries).
- **Restore** = `MediaStore.createTrashRequest(resolver, uris, false)` → launch → on `RESULT_OK` remove from `TrashedItem` and put the photo back in the swipe stack.
- Drop rows whose item no longer exists (Android empties the trash after ~30 days).

**Never** use `File` APIs or raw paths to delete/move.

## 9. Debug-only test data

Emulators have no photos. In the `debug` source set only, add a Settings item **"Seed 40 test photos"** that generates colored bitmaps with big numbers/dates drawn on them and inserts them via `MediaStore.Images.Media.insert` into `Pictures/SwipeSortTest/`. Must not exist in release builds.

## 10. Build, run, test

From `android/`:

This is a **Windows** PC. Use `gradlew.bat` (in PowerShell: `.\gradlew.bat`; in Git Bash: `./gradlew`).

```powershell
.\gradlew.bat assembleDebug                # must pass with no errors
.\gradlew.bat installDebug                 # installs on the connected phone/emulator
adb shell am start -n <package>/.MainActivity
.\gradlew.bat lint testDebugUnitTest
.\gradlew.bat connectedDebugAndroidTest    # instrumented tests (device/emulator needed)
adb logcat -s SwipeSort                     # app logs (use tag "SwipeSort")
.\gradlew.bat --stop                        # if files are "in use" / locked
```

Debug APK lands in `app\build\outputs\apk\debug\app-debug.apk`.

Emulator (if no phone): Android Studio → Device Manager → create a Pixel with the newest system image, or `emulator -list-avds` then `Start-Process emulator -ArgumentList "-avd <name>"`.
On Windows the emulator needs virtualization on (Windows Hypervisor Platform; Android Studio's installer normally handles it). If the emulator won't start, tell the owner how to enable "Windows Hypervisor Platform" in *Turn Windows features on or off* and/or virtualization (VT-x/AMD-V/SVM) in the BIOS.

Windows gotchas to handle yourself:
- Keep the project path short and without spaces (e.g. `C:\dev\SwipeSort`) — long paths break Gradle/KSP on Windows.
- Antivirus (Windows Defender) can slow Gradle a lot: suggest the owner add `C:\dev` and `%USERPROFILE%\.gradle` as Defender exclusions.
- Git line endings: add a `.gitattributes` with `* text=auto` and `*.bat text eol=crlf`, `gradlew text eol=lf`.

Unit tests to write: queue/undo logic in the ViewModel, filter/sort logic, album-name validation, Room DAOs.

## 11. Internal distribution (no Play Store — this app is internal-only)

The app is **never** published to Google Play. Don't add Play-specific things (App Bundles, Play Billing, in-app updates, Play Integrity, store listing assets).

1. **Owner's own phone:** `.\gradlew.bat installDebug` over USB is enough day to day.
2. **A proper APK to keep and share:**
   - Create a keystore once (Claude: give the owner the exact `keytool` command — it ships with Android Studio's JDK at `%JAVA_HOME%\bin\keytool.exe`; store the keystore outside the repo, e.g. `C:\dev\keys\swipesort.jks` — and tell them to back it up; **losing it means updates can't install over the old app**). Never commit it.
   - Signing config reads from `android/keystore.properties` (git-ignored).
   - `.\gradlew.bat assembleRelease` → `app\build\outputs\apk\release\app-release.apk`. Rename to `SwipeSort-<versionName>.apk`.
   - Enable R8 minify + resource shrinking; verify the release build still runs.
   - Bump `versionCode` (+1) and `versionName` each time you share a new APK, so it installs as an update.
3. **Installing on other Android phones:** send the APK (WhatsApp/Drive/USB). On the phone: tap it → allow "Install unknown apps" for that app (one-time) → Install. Play Protect may warn about an unknown developer → "Install anyway".
4. `targetSdk` 36 is kept anyway (newest behaviour, no install warnings), even though Play's rules don't apply.
