# SwipeSort on Google Play – readiness guide

Owner decision (2026-12-14): publish the Android app on Google Play. This replaces the earlier
"internal use only" rule. Still no ads, no in-app purchases, no analytics, no internet permission.

Texts to paste and Play Console answers are in `docs/play/listing.md`.
Graphics are in `docs/play/`.

## Status

### Done in the code (Claude)
- [x] Release **App Bundle** builds: `bundleRelease` → `android/app/build/outputs/bundle/release/app-release.aab` (6.5 MB), release lint ("lint vital") passes
- [x] `versionCode 2`, `versionName "1.1"` (1 / 1.0 was the sideloaded APK). **Every upload to Play needs a higher versionCode.**
- [x] targetSdk 36 (Android 16), meets Play's 2026 target-level rule; minSdk 30
- [x] Native libraries are 16 KB page-size aligned (Play requirement for Android 15+)
- [x] R8 shrinking on; debug-only test-photo seeding is not in release builds
- [x] No INTERNET permission, no third-party SDKs that collect data
- [x] Privacy policy written: `docs/play/privacy-policy.html` (needs your contact email and a public address, step 3)
- [x] Store texts, content-rating / data-safety / photo-permission answers: `docs/play/listing.md`
- [x] App icon 512 × 512 and feature graphic 1024 × 500: `docs/play/`

### Still to do
- [ ] Step 1 – Google Play developer account (owner)
- [ ] Step 2 – upload key decided and backed up (owner + Claude)
- [x] Step 3 – privacy policy page written on the MECXN website (**not live**: privacy and support URLs returned 404 on 2026-12-22; deploy the website)
- [ ] Step 4 – signed App Bundle (Claude, once the key is reachable)
- [ ] Step 5 – phone screenshots without personal photos (Claude + owner)
- [ ] Step 6–8 – create the app in Play Console and fill in the forms (owner, using `listing.md`)
- [ ] Step 9 – closed test: 12 testers for 14 days (owner)
- [ ] Step 10 – apply for production and publish (owner)

---

## Checked 2026-12-22 (Linux PC)
- `bundleRelease`, `lint` (0 errors), unit tests and `assembleDebug` pass. The bundle is **unsigned** (no upload key here), so it cannot be uploaded yet.
- Privacy and support pages: 404. Play will reject the listing until the privacy URL loads.
- Open risk: the Settings "Support" button links to Buy Me a Coffee. Google's payments policy can reject external tip/donation links; decide before uploading.

## Step 1 – Developer account (you, about 30 min + waiting for Google)
1. Open https://play.google.com/console/signup on the PC and sign in with the Google account that should own the app.
2. Choose **Yourself** (personal account) unless you have a registered business.
3. Pay the one-time **US$25** fee.
4. Verify your identity: Google asks for an ID document and checks your name and address. This can take a few days.
5. Install the **Play Console** app on your phone when Google asks (it is used to confirm you own a real Android device).

## Step 2 – Upload key
Google re-signs the app for users ("Play App Signing", switched on automatically on the first upload). You only sign
uploads with an **upload key**. We use the key you already have: `C:\dev\keys\swipesort.jks` (alias `swipesort`).
- Make sure it is backed up (see `docs/05_SHARING.md`). If it is lost, Google can reset an upload key, but that takes days.
- To let Claude build signed bundles on the Linux PC, copy `C:\dev\keys\swipesort.jks` and `android\keystore.properties`
  to the Linux PC (USB stick), then tell Claude where they are. Otherwise build on Windows (step 4).

## Step 3 – Privacy policy online
The policy is a page on the MECXN website: `https://www.mecxn.in/utilities/swipesort/privacy` (support page:
`.../utilities/swipesort/support`). Deploy the website, then open both URLs in a private browser window (no login) to
confirm they load. The app's Settings links to both. `docs/play/privacy-policy.html` is only a backup copy: keep the two
texts identical if either changes.

## Step 4 – Build the signed App Bundle
On the Windows PC, in PowerShell:
```powershell
cd C:\dev\SwipeSort\android
git pull
.\gradlew.bat bundleRelease
```
The file to upload is `C:\dev\SwipeSort\android\app\build\outputs\bundle\release\app-release.aab`.

## Step 5 – Screenshots
Play needs 2–8 phone screenshots. The long side may be at most twice the short side, so the A55's 1080 × 2340
screenshots must be cropped (Claude does that). **They must not show your private photos.** Options, to decide with Claude:
- (a) Claude adds test photos (landscapes/patterns generated on the phone) in a separate album, filters the app
  to that album, takes the screenshots, then you delete the test album.
- (b) You pick 10–20 photos you are happy to show publicly and put them in one album; Claude filters to it.

Suggested shots: the card stack mid-swipe (KEEP stamp), "Move to album" sheet, "Select more" grid, Review screen,
Timeline, All caught up.

## Step 6 – Create the app (Play Console → Create app)
1. App name: `SwipeSort: Photo Cleaner` · Default language: English · **App** · **Free**.
2. Tick the two declarations (Developer Program Policies, US export laws) → **Create app**.

## Step 7 – App content (left menu: Policy → App content)
Fill in each card with the answers in `docs/play/listing.md` → "App content answers":
Privacy policy, Ads, App access, Content rating, Target audience, Data safety, Government apps, Financial features,
Health, and the **Photo and video permissions** declaration.

## Step 8 – Store listing (Grow users → Store presence → Main store listing)
Paste the name, short and full description from `listing.md`, upload the icon, feature graphic and screenshots, and set
the category to **Photography** and your contact email.

## Step 9 – Closed test (required for new personal accounts)
Google requires personal developer accounts created after 13 Nov 2023 to run a **closed test with at least 12 testers
who stay opted in for 14 days in a row** before production can be requested.
1. Test and release → Testing → **Closed testing** → Create track (or use "Alpha").
2. Testers: create an email list with at least 12 Gmail addresses (friends, family) – Android phones only.
3. Create a release: upload `app-release.aab`, paste the release notes from `listing.md`, **Review release → Start rollout**.
4. Copy the **opt-in link** and send it to the testers. Each tester opens it, taps "Become a tester", then installs from Play.
5. Keep at least 12 testers opted in for 14 full days. Ask them to actually use the app.

**Your own phone:** the SwipeSort on it is currently signed with the Linux test key. Before installing from Play, uninstall
it (Settings → Apps → SwipeSort → Uninstall). The app's queue and history are lost; your photos are not touched.

## Step 10 – Production
1. After the 14 days, Dashboard → **Apply for production** and answer the questions about the test (what testers said, what you changed).
2. When approved: Test and release → Production → Create release → upload (or promote) the bundle → **Start rollout**.
3. Google's review usually takes a few days. The photo-permission declaration can make it longer; if it is rejected, Claude can
   help answer or adjust.

## Later updates
1. Raise `versionCode` (and `versionName`) in `android/app/build.gradle.kts`.
2. `bundleRelease`, upload to the same track, then promote to Production.
