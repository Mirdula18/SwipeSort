# SwipeSort – Play Console texts (copy and paste)

Everything below is ready to paste into Play Console. Lengths are checked against Play's limits.

## Main store listing

**App name** (max 30): `SwipeSort: Photo Cleaner` (24)

**Short description** (max 80):
```
Clean up your gallery fast: swipe to keep, delete, or move photos to albums.
```

**Full description** (max 4000):
```
Thousands of photos and no time to sort them? SwipeSort turns cleaning your gallery into a quick swipe game.

One photo at a time:
• Swipe right to KEEP – you will never see that photo again.
• Swipe left to DELETE – it goes into a review list first, nothing is deleted straight away.
• Touch and hold (or swipe up) to MOVE it into an album – an existing one or a new one.

MOVE MANY AT ONCE
Tap "Select more" in the album picker to pick several photos – or a whole day with one tap – and move them all into the same album together.

NOTHING HAPPENS BY ACCIDENT
Deletes and moves are collected in a Review list. When you are ready, press Apply and Android asks you to confirm. Undo is always one tap away while you swipe.

SAFE BY DEFAULT
Deleted photos go to the Android trash and can be restored for about 30 days, right from SwipeSort's Trash screen. Permanent delete is off unless you turn it on.

CLEAN BY MONTH
Open the timeline to see how many photos are left in each month and clean one month at a time. Filter by photos or videos, by album, or sort by largest first to free space fast.

SEE BEFORE YOU DECIDE
Tap a card to view it full screen: pinch to zoom photos, play videos.

100% PRIVATE AND OFFLINE
SwipeSort has no internet permission. No accounts, no ads, no tracking. Your photos never leave your phone.

From MECXN UTILITIES.
```

**App category:** Photography
**Tags (pick up to 5 in the console):** Photo gallery, Photo organizer, Storage cleaner, File management, Photography
**Contact email:** `mecxn.support@gmail.com` (shown publicly on the store page; same address as the privacy policy)
**Website:** `https://www.mecxn.in/utilities/swipesort`
**Privacy policy URL:** `https://www.mecxn.in/utilities/swipesort/privacy` (page on the MECXN website; deploy the website first)

## Graphics

| Asset | File | Play requirement |
|---|---|---|
| App icon | `docs/play/icon-512.png` | 512 × 512 PNG |
| Feature graphic | `docs/play/feature-graphic-1024x500.png` | 1024 × 500 PNG/JPG |
| Phone screenshots | to do – see `docs/07_PLAY_STORE.md` step 5 | 2–8 images, long side at most 2× short side |

## Release notes for version 1.1 (max 500)
```
First release on Google Play.
• Swipe right to keep, left to delete, hold or swipe up to move to an album.
• Move many photos at once with "Select more".
• Review list, undo, Android trash with restore, timeline and filters.
```

---

# App content answers (Policy → App content)

## Privacy policy
`https://www.mecxn.in/utilities/swipesort/privacy`

## Ads
**No**, my app does not contain ads.

## App access
**All functionality is available without any special access** (there is no login).

## Content rating (IARC questionnaire)
- Category: **All other app types** (utility).
- Violence, sexuality, language, controlled substances, gambling: **No** to every question.
- Does the app let users interact or exchange content with other users? **No**.
- Does the app share the user's current location with other users? **No**.
- Does the app allow users to purchase digital goods? **No**.
- Expected result: **Everyone / PEGI 3**.

## Target audience and content
- Target age group: **18 and over** (keeps the app out of the Families program; it works for any adult).
- Could the store listing unintentionally appeal to children? **No**.

## Data safety
- Does your app collect or share any of the required user data types? **No**.
  (Photos are only read and changed on the device. "Collect" in Play's sense means sending data off the device; SwipeSort has no internet permission, so nothing is collected or shared.)
- Is all of the user data collected by your app encrypted in transit? Not asked once you answer No above.
- Account creation: **My app does not allow users to create an account**.
- Result shown on the store: "No data collected · No data shared with third parties".

## Government apps / Financial features / Health / News
**No** / **None** / **No** / **No**.

## Photo and video permissions (READ_MEDIA_IMAGES / READ_MEDIA_VIDEO declaration)
Play asks why the app needs broad access instead of the system photo picker. Choose the core-use option for
**photo/gallery management** and paste:
```
SwipeSort is a gallery cleaner and organizer. Its core and only function is to go through the user's entire photo and video library one item at a time so the user can keep it, move it to an album (folder), or send it to the Android trash. To do this it must list every photo and video on the device, show the device's albums with counts, and move or trash the chosen items through MediaStore. The Android photo picker only returns items the user picks one by one and cannot list the whole library, show albums, or move and trash files, so it cannot provide this feature. All processing happens on the device; the app has no internet permission.
```
Optionally attach a short screen recording (upload it to YouTube as "Unlisted" or Google Drive) showing: open app → swipe a few photos → hold → move to album → Review → Apply → Android's confirmation.

## MANAGE_MEDIA (optional "Media management" special access)
No Play declaration is needed. The user turns it on themselves in Android Settings, from SwipeSort's Settings → "Skip confirmation dialogs".
