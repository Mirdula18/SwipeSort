# 02 — Product spec (Android)

**App name:** SwipeSort
**One-liner:** Clean your gallery one swipe at a time — right to keep, left to delete, hold to file into an album.
**Platform:** Android 11+ phones (Android 11–16+). Phone portrait first; tablets just need to not break.
**Distribution:** internal only — shared as an APK. Never published to Google Play.
**Privacy:** fully offline. Nothing leaves the device.

---

## 1. Screens

1. **Welcome / permission** (first launch only)
2. **Swipe** (main screen)
3. **Album picker** (bottom sheet, opened by touch-and-hold)
4. **Review & apply** (pending deletes and moves)
5. **Full-screen viewer** (tap a card)
6. **Filters** (bottom sheet)
7. **Settings**

## 2. Welcome / permission

- Short explanation, 3 lines max, with the gesture legend (→ keep, ← delete, hold → album).
- "Nothing is deleted until you confirm" and "Your photos never leave your phone".
- Button **Allow access to photos** → system permission prompt.
- **Limited access** (Android 14+ "Select photos"): work with what's allowed, and show a small banner "You gave access to some photos only — Change" that reopens the system picker/settings.
- **Denied:** explain why access is needed and show **Open Settings**.

## 3. Swipe screen (main)

### Layout

```
┌──────────────────────────────────┐
│ [Filter]   1,284 left   [Review 7]│  top bar; Review badge = pending count
│                                  │
│   ┌──────────────────────────┐   │
│   │                          │   │
│   │        PHOTO CARD        │   │  top card + 2 cards peeking behind
│   │                          │   │
│   │ 12 Mar 2024 · 3.2 MB     │   │  info strip: date, size, current album
│   │ WhatsApp Images          │   │
│   └──────────────────────────┘   │
│                                  │
│   (✕)      (↶)     (📁)    (✓)   │  buttons: delete, undo, album, keep
└──────────────────────────────────┘
```

- The photo is shown **whole** (aspect-fit) on a rounded card with a dark background.
- Videos: show the first frame, a ▶ badge, and duration. Tap plays it in the viewer.
- Buttons do the same thing as the gestures (accessibility + one-handed use).

### Gestures

| Gesture | Result |
|---|---|
| Drag right past **30% of screen width** *or* fast fling right | **KEEP**: card flies off right. Green "KEEP" stamp fades in while dragging. |
| Drag left past 30% *or* fast fling left | **DELETE** (queued): card flies off left. Red "DELETE" stamp. |
| Release before threshold | Card springs back to centre. |
| **Touch and hold ~0.45 s without moving (>10 dp)** | Haptic tick, card lifts slightly, **Album picker** opens. |
| Drag **up** past 20% of the card height (Android) | Same as touch and hold: the card springs back and the **Album picker** opens. Nothing is queued yet. |
| Tap | Full-screen viewer (pinch to zoom, videos play). |

- Card rotates up to ±12° with the drag. Stamp opacity follows drag distance.
- Light haptic when crossing the threshold, medium haptic on commit.
- Long-press must **not** fire once a drag has started, and a drag must not start while the album picker is open.

### Undo

- **↶** undoes the last action (keep, delete or move), any number of times back within the current session. The card comes back to the top of the stack and its pending entry is removed.
- Also show a 4-second snackbar "Deleted · Undo" / "Moved to Trips · Undo" after each action.

### Counter

"N left" = photos matching the current filter that are not yet reviewed and not pending.

### Empty states

- **All done:** "All caught up 🎉" + stats for this session (kept / to delete / moved / space to free) + **Review & apply** button if anything is pending.
- **No photos at all:** friendly message.

## 4. Album picker (touch and hold)

Bottom sheet:

```
Move to album
[ 🔍 Search albums          ]
[ + New album               ]
Recent:   Trips · Docs · Memes          ← last 3 used, as chips
All albums:
 [thumb] Camera          4,210
 [thumb] Screenshots       812
 [thumb] Trips              56
 ...
```

- Lists the device's existing albums with cover thumbnail and count, alphabetical, plus "Recent" chips (last 3 used).
- **+ New album** → text field + Create. Names: 1–40 characters, no `/ \ : * ? " < > |`, no leading dot, trimmed. If the name already exists, use that album instead of creating a duplicate.
- Choosing an album → sheet closes, card flies **up**, a **MOVE** action is queued, snackbar "Moved to <Album> · Undo".
- Dismissing the sheet → card returns to normal; nothing queued.
- **Select more (Android, group move):** a button in the sheet header opens a grid of the next photos in the stack (up to 300, in stack order, grouped by day; the photo you held is pre-selected and marked "This one"). Tap photos to add or remove them, "Select" on a day header adds the whole day, "Select all" / "Clear" at the top. "Choose album for N photos" goes back to the album list, where the header shows the selected photos fanned out and "N photos". Choosing an album queues a MOVE for every selected photo (photos already in that album are left out; an album that holds all of them is disabled). The selected cards fly up together; snackbar "Moved N photos to <Album> · Undo"; **one Undo brings all of them back**. Nothing moves until Review → Apply, as for a single move.
- The photo's **current** album is shown but disabled.
- **What "album" means on Android:** an album is a folder. Moving changes the file's folder (it leaves the old folder), so it shows up under that album in Google Photos / Samsung Gallery / any gallery app.

## 5. Review & apply

Opened from the top-bar **Review** badge or the All-done screen.

- Two tabs: **Delete (N)** and **Move (M)**.
- Delete tab: grid of thumbnails, total size "Frees ≈ 412 MB". Tap a thumbnail to un-mark it (it goes back into the swipe stack).
- Move tab: grouped by destination album.
- Button **Apply**:
  1. Moves first (one system permission dialog for all moved files).
  2. Then deletes: **one** system confirmation for the whole batch. Default = move to the Android system trash (recoverable ~30 days, then Android removes it automatically).
  3. Show progress, then a result: "Deleted 48 · Moved 12 · Freed 412 MB". Items that failed (e.g., removed meanwhile) are listed and dropped from the queue.
- If the user cancels the system dialog: nothing changes, queue stays.

## 6. Filters

Bottom sheet, applied immediately:

- **Show:** Photos · Videos · Both (default Both)
- **Order:** Newest first (default) · Oldest first · Random · Largest first
- **From album:** All (default) or one album (e.g. only "WhatsApp Images" or "Screenshots")
- **Date range:** Any · pick a month/year

## 7. Settings

- Haptics on/off
- Delete mode: **Move to trash (recommended)** / Delete permanently (with warning)
- Include videos (mirrors filter default)
- **"Skip confirmation dialogs"** → opens the system "Media management" special access page (Android 12+). Explain it's optional.
- **Trash (restore):** list of items SwipeSort moved to the system trash in the last 30 days, with **Restore** (one system confirmation). Needed because not every gallery app (e.g. some Samsung/Xiaomi versions) shows the Android system trash.
- **Reset reviewed photos** (all kept photos will appear again) — with confirmation
- Stats (all-time): reviewed, kept, deleted, moved, space freed
- About / privacy statement

## 8. Data and state (stored locally)

| Data | Notes |
|---|---|
| Reviewed IDs | Kept photos — never shown again unless reset. MediaStore `_ID`. |
| Pending queue | Ordered list of `{id, action: DELETE \| MOVE, targetAlbum?, sizeBytes, queuedAt}`. Survives app restart. |
| Undo stack | Session only (in memory). |
| Recent albums | Last 3 album names used. |
| User-created albums not yet used | Android has no empty folders in the gallery, so remember new album names locally until something is moved there. |
| Settings & stats | Key-value storage. |

On every launch, drop queue entries and reviewed IDs whose photo no longer exists.

## 9. Performance

- Must handle **50,000+** items smoothly. Never load all images; load IDs/metadata only, and decode images lazily at screen size.
- Pre-load the next 3 cards' images.
- First card visible within 1 second of opening on a mid-range phone (after permission).
- If an image fails to decode (corrupt file), show a placeholder and still allow swiping.

## 10. Look and feel

- Dark theme by default (photos look best), follow system light/dark.
- Colors: Keep = green `#22C55E`, Delete = red `#EF4444`, Album = blue `#3B82F6`, accent = violet `#7C3AED`.
- Rounded cards (24 dp radius), soft shadow, spring animations (~300 ms).
- App icon: simple — two stacked rounded cards with a check mark, violet gradient. Generate it as a vector/PDF; no copyrighted art.
- Large tap targets (≥ 48 dp). Support system font size. TalkBack labels on all buttons.

## 11. Out of scope (v1)

Cloud sync, accounts, duplicate/similar-photo detection, ads, in-app purchases, editing photos, sharing. (Duplicate detection is a good v2 idea — note it, don't build it.)

## 12. Acceptance checklist

- [ ] First launch shows permission screen; denied and limited states both handled.
- [ ] Right swipe keeps; kept photo never reappears after restarting the app.
- [ ] Left swipe queues delete; nothing is deleted until Review → Apply → system confirm.
- [ ] Touch-and-hold opens album picker; picking an album queues a move; new album creation works.
- [ ] Undo works for keep, delete and move, several steps back.
- [ ] Apply: moved photos appear in the right album in the phone's own gallery app; deleted photos disappear from the gallery and can be restored from SwipeSort's **Trash** screen.
- [ ] Tested on at least one Samsung phone (One UI) and one other brand if available.
- [ ] Cancelling the system dialog changes nothing.
- [ ] Queue survives killing and reopening the app.
- [ ] Filters (type, order, album, date) work and the counter updates.
- [ ] Videos show a frame + duration and play in the viewer.
- [ ] Smooth with a large library (no jank while swiping).
- [ ] No internet permission / no network calls.
