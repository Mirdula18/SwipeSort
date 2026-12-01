# SwipeSort for iPhone — installing and sharing

SwipeSort is internal only. It is never published on the App Store.

**Current situation (2026-12-01): free Apple account ("Personal Team").**

---

## What the free account allows

| | Free account (now) | Paid Apple Developer Program (99 USD / year) |
|---|---|---|
| Install on your own iPhone | Yes, from Xcode | Yes |
| How long an install keeps working | **7 days**, then Run again from Xcode | 1 year |
| Friends' iPhones | **Not possible** | Yes: TestFlight (recommended) or Ad Hoc |
| Number of your own devices | A few, all yours | Up to 100 iPhones per year (Ad Hoc) |

There is no official free way to make the app last longer than 7 days or to give it to friends.
Third-party "re-signing" tools exist (e.g. AltStore, SideStore), but they still use the same 7-day
free signing, need your Apple ID password, and are outside this project's "Apple tools only" rule,
so they are not recommended.

---

## Weekly refresh (free account) — about one minute

When SwipeSort stops opening (it says the app is no longer available), or once a week:

1. On the Mac, open **Xcode** (use **File → Open…** → `mir projects/SwipeSort/ios/SwipeSort.xcodeproj`;
   double-clicking the project file opens VS Code on this Mac).
2. Make sure the iPhone is unlocked and either plugged in, or on the same Wi‑Fi (see below).
3. At the top of the Xcode window, choose **your iPhone** as the run destination.
4. Press **▶ Run** (or ⌘R). Wait until SwipeSort opens on the phone.

**Nothing is lost:** your kept photos, the queue, stats and settings stay, because the same app is
refreshed. Only deleting SwipeSort from the iPhone erases them.

If Xcode says a signing certificate expired or "Untrusted Developer" appears on the phone:
- Xcode: **Settings… → Accounts** → select your Apple ID → **Download Manual Profiles** (or just Run again; automatic signing renews it).
- iPhone: **Settings → General → VPN & Device Management** → your Apple ID → **Trust**.

### One-time setup: refresh without the cable

1. Plug the iPhone in once and open Xcode.
2. Menu **Window → Devices and Simulators**.
3. Select your iPhone on the left and tick **Connect via network**.
4. From now on, with the Mac and iPhone on the same Wi‑Fi, the iPhone shows up in Xcode's device list without a cable.

---

## If you later join the paid Apple Developer Program

1. Enrol yourself at developer.apple.com/programs (your name and payment details; Claude can't do this for you).
2. In Xcode → Settings → Accounts, the paid team appears next to the Personal Team. In the project
   (SwipeSort target → **Signing & Capabilities**) choose the paid team.
3. Ask Claude: "We're on the paid account now — set up TestFlight." It will walk you through
   archiving (Product → Archive), uploading to App Store Connect, creating an internal/external
   test group, and write the install steps for friends here.

Note for this Mac: it is an Intel Mac and runs Xcode 26.6, the last Xcode for Intel Macs. Apple
eventually requires a newer Xcode for TestFlight uploads; when that happens, the upload step needs
an Apple-silicon Mac (the app itself doesn't change).

---

## What friends would be told (only with a paid account)

- Swipe right = keep, swipe left = delete, touch and hold = add to an album.
- Nothing is deleted or moved until they open **Review** and tap **Apply**, and iPhone asks them to confirm.
- Deleted photos go to **Photos → Albums → Recently Deleted** for about 30 days and can be recovered there.
- If iCloud Photos is on, deleting also removes the photo from their other Apple devices.
- The app works offline. Photos never leave the phone.
