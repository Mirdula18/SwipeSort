# Shared constants (Android ↔ iOS)

Every value the iPhone app copies from the Android code, so both apps stay in step. If you change one here, change it in both apps.

Source column = where the value lives in Android (`android/app/src/main/java/com/mirdula/swipesort/…`). Android `dp` = iOS `pt`.

## Swipe gesture

| Constant | Value | Android source |
|---|---|---|
| Commit threshold | **30 %** of the card width | `ui/swipe/CardStack.kt` `THRESHOLD_FRACTION = 0.30f` |
| Fling velocity | **1,000 pt/s** (in the drag direction, any distance > 0) | `CardStack.kt` `1000.dp` |
| Max rotation | **±12°**, = `offsetX / width × 12`, clamped | `MAX_ROTATION_DEGREES = 12f` |
| Stamp opacity | `clamp(offsetX / threshold, 0…1)` (KEEP), `clamp(−offsetX / threshold)` (DELETE) | `SwipeCard.kt` |
| Long-press | **0.45 s** | `HOLD_MILLIS = 450L` |
| Long-press movement limit | **10 pt** (Android uses the phone's touch slop, ≈ 8 dp; spec says 10) | spec §3 |
| Fly-off keep / delete | to ±1.6 × width, **0.22 s** linear-ish tween | `flyOff` |
| Fly-off move | to −1.4 × height (up), **0.26 s** | `flyOff` |
| Spring back | Compose `dampingRatio 0.75`, `stiffness 400` ≈ SwiftUI `.spring(response: 0.31, dampingFraction: 0.75)` | `springBack` |
| Card lift while the picker is open | scale **1.04**, spring (stiffness 400, no bounce) | `lift` |
| Cards drawn | **3** (top + 2 behind) | `VISIBLE_CARDS = 3` |
| Cards prefetched | next **3** (the view model exposes 4 cards: 1 top + 3 upcoming) | `CARDS_EXPOSED = 4` |
| Cards behind | scale `1 − 0.05 × depth`, moved down `14 pt × depth`; `depth = index − min(1, distance dragged / threshold)` | `CardStack.kt` |

## Haptics

| When | Android | iOS |
|---|---|---|
| Card crosses the threshold (going past) | `TextHandleMove` (light tick) | `.impact(weight: .light)` |
| Card commits (any action) | `LongPress` | `.impact(weight: .medium)` |
| Touch-and-hold fires | `LongPress` | `.impact(weight: .medium)` |
| Setting | "Vibration (haptics)", default **on** | same |

## Undo, counters, queue

| Constant | Value | Source |
|---|---|---|
| Undo steps | unlimited, session only | `SwipeViewModel.history` |
| Toast / snackbar duration | **4 s** (Material `SnackbarDuration.Short`) | `SwipeScreen.kt` |
| Toast texts | "Kept" · "Marked to delete" · "Moved to <Album>", action "Undo" | `SwipeScreen.kt` |
| "N left" | items matching the filter, not reviewed, not pending | `SwipeViewModel.publish` |
| Review badge | count of all pending deletes + moves | `pendingCount` |
| One pending entry per photo | a newer action replaces the older one | `PendingDao.insert(REPLACE)` |
| Failed names shown in the result | max **8**, then "…and N more" | `ReviewScreen.kt` |
| Android dialog chunk | 500 photos per dialog (Android only; iOS uses one dialog) | `REQUEST_CHUNK = 500` |

## Albums

| Constant | Value | Source |
|---|---|---|
| Name length | **1–40** characters after trimming | `domain/Album.kt` `MAX_LENGTH = 40` |
| Forbidden characters | `/ \ : * ? " < > |` and control characters | `FORBIDDEN` |
| Leading dot | not allowed | `validate` |
| Existing name | reused, compared **ignoring capitals** | `albumForNewName` |
| Error texts | "Type a name" · "Use 40 characters or fewer" · "The name can't start with a dot" · "These characters can't be used: / \ : * ? " < > \|" · "This photo is already in that album" | `Album.kt`, `AlbumPickerSheet.kt` |
| Counter under the field | "n / 40" | `AlbumPickerSheet.kt` |
| Recent albums | last **3**, newest first, no duplicates | `RecentAlbums.MAX = 3` |
| Album list order | alphabetical, ignoring capitals | `openAlbumPicker` |
| Album row | thumbnail 52 pt, radius 10; row min height 64; current album opacity 0.45 + "This photo is here now" | `AlbumRow` |

## Filters and timeline

| Constant | Value | Source |
|---|---|---|
| Show | Both (default) · Photos · Videos | `domain/Filter.kt` |
| Order | Newest first (default) · Oldest first · Random · Largest first | `SortOrder` |
| Date sort key | date taken, else date added | `MediaRepository.queryAll` |
| Random | same order for the whole session (seed made when the app starts, not saved); a deterministic scramble of the id with the seed | `MediaFilter.scramble` |
| Date filter | one month (from the Timeline) | `Filter.month` |
| Filter saved? | **no** — resets on every launch | `SwipeViewModel.filter` |
| "Include videos" off | forces Show = Photos | `setIncludeVideos` |
| Timeline previews | newest **8** per month, **4** per row; card radius 16 | `TimelineScreen.kt` |
| Month label | "March 2024" (`MMMM yyyy`) | `formatMonth` |

## Viewer

| Constant | Value | Source |
|---|---|---|
| Max zoom | **5×** | `ViewerScreen.kt` `MAX_ZOOM` |
| Double-tap zoom | **2.5×** (double-tap again resets) | `DOUBLE_TAP_ZOOM` |
| Background | black, ✕ button top-left on `#99000000` | `ViewerScreen.kt` |

## Look

| Constant | Value | Source |
|---|---|---|
| Keep | `#22C55E` | `ui/theme/Color.kt` |
| Delete | `#EF4444` | |
| Album | `#3B82F6` | |
| Accent (violet) | `#7C3AED`; lighter accent in dark mode `#A78BFA` | |
| Dark background / surface / surface high | `#0F0F14` / `#1A1A22` / `#262631` | |
| Dark text / secondary text | `#ECEAF2` / `#B9B6C6` | `Theme.kt` |
| Light background / surface high | `#F7F6FB` / `#E9E6F5` | |
| Light text / secondary text | `#17151F` / `#55516A` | |
| Card background | `#15151B` | `SwipeCard.kt` |
| Card corner radius | **24 pt**, shadow ≈ 8 pt | `CardStack.kt` |
| Card info strip | padding 16 × 12; line 1 "12 Mar 2024 · 3.2 MB" (white), line 2 album or "No album" (`#B9B6C6`) | `SwipeCard.kt` |
| Date format | "12 Mar 2024" (`d MMM yyyy`) | `ui/common/Format.kt` |
| Duration format | "1:05" or "1:02:05" | `formatDuration` |
| Video badge | bottom-left, 12 pt in, pill `#99000000`, ▶ 18 pt + duration | `SwipeCard.kt` |
| Stamps | "KEEP" top-left rotated −14°, "DELETE" top-right rotated +14°; 34 pt black weight; background `#66000000`, 4 pt border in the action colour, radius 10, inset 24 | `SwipeCard.kt` |
| Buttons (left → right) | Delete 68 pt (icon 34) red · Undo 52 pt · Album 52 pt blue · Keep 68 pt (icon 34) green; evenly spaced | `SwipeScreen.kt` |
| Screen layout | side padding 16; card area padding top 4, bottom 32; 12 pt below the buttons; top bar 56 pt | `SwipeScreen.kt` |
| Review grid | 3 columns, spacing 6, thumbnail radius 10, ✕ badge 22 pt | `ReviewScreen.kt` |
| Min tap target | **44 pt** on iOS (Android used 48 dp) | spec §10 |
| Spring animations | ~300 ms | spec §10 |

## Debug seeding

| Constant | Value | Source |
|---|---|---|
| Count | **40** | `SettingsScreen.kt` |
| Album | "SwipeSortTest" | `debug/SeedTestPhotos.kt` |
| Dates | now − i × **5 days** | |
| Size | 1080 × 1440; every 3rd one 1440 × 1080 | |
| Colour | hue = (i × 47) mod 360, saturation 0.65, brightness 0.80 | |
| Text | number (520 px, bold, white), date (72 px), "SwipeSort test photo" (48 px) | |

## Texts

Android keeps its texts inside the Kotlin screens (`strings.xml` only has the app name). The iOS `Localizable.xcstrings` is filled from those Kotlin strings, screen by screen, in the milestone that builds each screen.
