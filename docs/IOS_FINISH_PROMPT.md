We're continuing SwipeSort for iPhone. I0 is done and committed.
Now finish the app: milestones I1 → I6, in order, following
docs/06_IOS_BUILD_PLAN.md, docs/05_IOS_SPEC.md, docs/IOS_PARITY.md,
ios/SHARED_CONSTANTS.md and the Android app in android/ as the reference.

FIRST: save this message as docs/IOS_FINISH_PROMPT.md and commit it,
so I can resume in a new chat with:
"Continue from docs/IOS_FINISH_PROMPT.md and docs/IOS_PROGRESS.md".

HOW EACH MILESTONE RUNS
1. Read the matching Android Kotlin code before writing Swift, and match
   its behavior, numbers and texts. Note any difference in IOS_PARITY.md.
2. Build often. Fix every error and every warning you introduced.
   Run the unit tests.
3. Install on my iPhone 13 Pro Max (plugged in). If signing or the
   7-day free-account limit gets in the way, tell me exactly what to click.
4. Give me a short numbered test list for the phone: what to tap or swipe,
   and what I should see.
5. Wait for my reply. "next" = it works: update docs/IOS_PROGRESS.md,
   commit "I<n>: <summary>", then start the next milestone.
   Anything else = a bug report: explain it simply, fix it, reinstall, re-test.
6. If the same error happens 3 times, stop and give me 2 different approaches.

MILESTONES
I1  Skeleton, permission, library loading
    - Theme (dark by default, the spec's colors), navigation, AppContainer,
      SwiftData models, settings store.
    - Welcome screen: gesture legend, "Nothing is deleted until you confirm",
      "Your photos never leave your phone", iCloud delete warning,
      [Allow access to photos]. Handle Full, Limited (banner + Change →
      limited picker) and Denied (Open Settings). Re-check when the app
      returns to the foreground.
    - MediaRepository: metadata only, photo library change observer.
    - DEBUG only: Settings item "Seed 40 test photos" (album "SwipeSortTest"),
      plus a DEBUG-only switch "Test mode: only show SwipeSortTest album".
      Test mode protects my real photos until filters arrive in I5.
      Neither may exist in Release builds.
    - Temporary screen: "N photos found" + the first photo.

I2  Swipe stack, keep/delete queue, undo
    - Top 3 cards, drag with rotation, KEEP/DELETE stamps, 30% threshold,
      fling, spring-back, haptics, bottom buttons (✕ ↶ 📁 ✓).
    - Keep → reviewed; Delete → pending queue (saved, survives app kill).
    - Undo stack (many steps) + 4-second "Deleted · Undo" toast.
    - "N left" counter, Review badge with pending count, All-done screen
      with session stats, prefetch next 3, video first frame + ▶️ + duration.
    - Unit tests for queue and undo.

I3  Touch-and-hold album picker
    - Hold ~0.45 s without moving → haptic, card lifts, sheet opens.
      Must not conflict with dragging. Test this carefully on the phone.
    - Sheet: search, Recent chips (last 3), albums with cover + count,
      current album disabled, "+ New album" with name validation
      (reuse the album if the name exists).
    - Pick → card flies up, MOVE queued, "Moved to <Album> · Undo".
    - Unit tests for album-name validation.

I4  Review & apply
    - Review screen: Delete / Move tabs, tap to un-mark, size (≈ when unknown).
    - Apply: album changes first (any removal from an album needs an in-app
      confirmation first), then ONE iOS delete dialog for the whole batch.
      Result summary; failures listed and dropped. If I cancel the iOS
      dialog, nothing changes and the queue stays.
    - Settings row explaining Photos → Albums → Recently Deleted (~30 days).
    - My test must use ONLY SwipeSortTest / junk photos with Test mode ON.
      Give me a step-by-step check in Apple's Photos app: moved photos are
      in the album, deleted ones are in Recently Deleted and can be recovered.

I5  Filters, viewer, settings, polish
    - Filter sheet (Photos/Videos/Both; Newest/Oldest/Random/Largest;
      From album; date range), counter updates.
    - Full-screen viewer: pinch zoom, video playback (AVKit).
    - Settings: haptics, include videos, reset reviewed (with confirm),
      all-time stats, about/privacy. Hide Android-only settings.
    - App icon: two stacked rounded cards + check mark, violet gradient.
    - VoiceOver labels, Dynamic Type, smooth with a large library.
    - Then go through 02_PRODUCT_SPEC.md §12 (iOS-adapted) with me,
      one item at a time, and record pass/fail in IOS_PROGRESS.md.

I6  Sharing with friends (internal only, never the App Store)
    - Stop and ask first: am I on the free account or the paid
      Apple Developer Program? Then:
      Free: explain the limits (my own devices only, 7 days) and stop there.
      Paid: walk me through TestFlight (recommended) or Ad Hoc,
      click by click, and write docs/IOS_SHARING.md with install steps
      for my friends.
    - Release build check: no Debug seeding or Test mode, no network code.
    - Final: update CLAUDE.md iOS section, tag the commit "ios-v1.0".

RULES (still apply)
- Never touch android/.
- Only Apple frameworks. Ask before adding any package.
- Photos are deleted only through PhotoKit with iOS's own dialog.
  Never FileManager.
- 100% offline: no networking, analytics or SDKs.
- Explain errors in simple words before fixing them.

Start now with I1.
