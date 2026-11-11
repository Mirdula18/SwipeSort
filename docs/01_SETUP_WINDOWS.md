# 01 — Setting up the Windows PC (do this once, before Claude Code builds anything)

You need **no Python, no Node.js, no Java download** — Android Studio brings its own Java.
Requirements: Windows 10 or 11 (64-bit), **16 GB RAM recommended** (8 GB works but is slow), ~20 GB free disk space.

---

## What to download

| # | Tool | Why | Where |
|---|---|---|---|
| 1 | **Android Studio** (free) | Builds the app; includes Java (JDK), Android SDK, emulator, `adb` | https://developer.android.com/studio |
| 2 | **Git for Windows** (free) | Version history (undo button for the whole project) + gives Claude Code its Bash shell | https://git-scm.com/downloads/win |
| 3 | **Claude Code** | The AI that writes the code | PowerShell command in Step 3 |
| 4 | **Claude Pro or Max** subscription (or Anthropic Console account) | Needed to log in to Claude Code (the free plan doesn't include it) | claude.ai |
| 5 | **USB driver for your phone** (only if `adb devices` shows nothing) | Lets Windows talk to the phone | Samsung: "Samsung Android USB Driver" from samsung.com · Pixel: "Google USB Driver" in Android Studio SDK Manager → SDK Tools · Other brands: the brand's support site |

Also: a **USB data cable** for the phone (some cheap cables only charge).

How to open **PowerShell**: press the Windows key, type `PowerShell`, press Enter. (Not "as Administrator" unless a step says so.)

---

## Step 1 — Install Android Studio

1. Download from https://developer.android.com/studio and run the installer. Keep the default ticks (including **Android Virtual Device**).
2. Open Android Studio → setup wizard → **Standard** → let it download everything.
3. **More Actions → SDK Manager**:
   - *SDK Platforms* tab: tick the newest **Android 16 (API 36)** or newer.
   - *SDK Tools* tab: tick **Android SDK Platform-Tools**, **Android SDK Build-Tools**, **Android Emulator**, (Pixel phone: **Google USB Driver**). Apply.
4. Set environment variables so PowerShell can find Java and `adb`. Paste this into PowerShell **once**:

   ```powershell
   [Environment]::SetEnvironmentVariable("JAVA_HOME", "C:\Program Files\Android\Android Studio\jbr", "User")
   [Environment]::SetEnvironmentVariable("ANDROID_HOME", "$env:LOCALAPPDATA\Android\Sdk", "User")
   $p = [Environment]::GetEnvironmentVariable("Path", "User")
   [Environment]::SetEnvironmentVariable("Path", "$p;C:\Program Files\Android\Android Studio\jbr\bin;$env:LOCALAPPDATA\Android\Sdk\platform-tools;$env:LOCALAPPDATA\Android\Sdk\emulator", "User")
   ```

   **Close PowerShell and open a new one**, then check:

   ```powershell
   java -version
   adb version
   ```

   Both should print a version. (If Android Studio was installed somewhere else, change the paths to match.)

## Step 2 — Install Git for Windows

1. Download from https://git-scm.com/downloads/win and run it. **Accept all defaults** (Next, Next, …).
2. New PowerShell window:

   ```powershell
   git --version
   git config --global user.name "Your Name"
   git config --global user.email "you@example.com"
   git config --global core.autocrlf true
   ```

## Step 3 — Install Claude Code

In PowerShell (not as Administrator):

```powershell
irm https://claude.ai/install.ps1 | iex
```

Close PowerShell, open a new one, then:

```powershell
claude --version
claude doctor
```

If `claude` isn't found, sign out of Windows and back in (refreshes PATH).

## Step 4 — Create the project folder and put these docs in it

Use a **short path with no spaces** — long paths cause build errors on Windows.

```powershell
mkdir C:\dev\SwipeSort\docs
```

Copy the files you were given so it looks like:

```
C:\dev\SwipeSort\CLAUDE.md
C:\dev\SwipeSort\docs\01_SETUP_WINDOWS.md … 04_BUILD_PLAN.md
```

Then:

```powershell
cd C:\dev\SwipeSort
git init
git add -A
git commit -m "Docs"
```

**Recommended (faster builds):** Windows Security → Virus & threat protection → Manage settings → Exclusions → Add → Folder → add `C:\dev` and `C:\Users\<you>\.gradle`.

## Step 5 — Create the empty Android project (2 minutes, by hand)

The wizard guarantees the build files and versions match your Android Studio.

1. Android Studio → **New Project** → **Empty Activity** → Next.
2. Fill in:
   - Name: `SwipeSort`
   - Package name: `com.yourname.swipesort` (replace `yourname`, lowercase letters only)
   - Save location: `C:\dev\SwipeSort\android` ← exactly this
   - Minimum SDK: **API 30 ("R"; Android 11.0)**
   - Build configuration language: **Kotlin DSL**
3. Finish. Wait until "Gradle sync" finishes (bottom status bar, can take 5–10 min the first time). Close Android Studio.

## Step 6 — Prepare your Android phone

1. Settings → About phone → (Software information on Samsung) → tap **Build number** 7 times → "You are now a developer".
2. Settings → **Developer options** → turn on **USB debugging**.
   - Xiaomi/Redmi/POCO: also turn on **USB debugging (Security settings)** and **Install via USB** (needs a Mi account).
   - Oppo/Realme/Vivo: also turn on **Disable permission monitoring** if installs fail.
3. Plug into the PC → on the phone tap **Allow USB debugging** (tick "Always allow from this computer").
4. In PowerShell: `adb devices` → you should see a line ending in `device`.
   - Nothing listed → install your phone's USB driver (table above), try another cable/port, set USB mode to **File transfer**.
   - `unauthorized` → unplug, replug, tap **Allow**.

**Use test photos first:** before trying Apply on your real gallery, take ~10 throwaway photos (your desk, a wall).

## Step 7 — Start Claude Code

```powershell
cd C:\dev\SwipeSort
claude
```

First message to paste:

> Read CLAUDE.md and every file in docs/. I'm on Windows. Run Milestone 0 from docs/04_BUILD_PLAN.md and tell me if anything is missing. Don't write app code yet.

---

## Troubleshooting

| Problem | Fix |
|---|---|
| `java` / `adb` not recognized | Redo Step 1.4, then open a **new** PowerShell window (or sign out/in) |
| `JAVA_HOME is set to an invalid directory` | Check the folder `C:\Program Files\Android\Android Studio\jbr` exists; fix the path |
| `running scripts is disabled on this system` | Run once: `Set-ExecutionPolicy -Scope CurrentUser RemoteSigned` |
| `.\gradlew.bat` "Filename too long" | Project must be at a short path like `C:\dev\SwipeSort`; also run `git config --global core.longpaths true` |
| Build "file is being used by another process" | `.\gradlew.bat --stop`, close Android Studio, try again |
| `adb devices` empty | USB driver, data cable, USB mode = File transfer, USB debugging on |
| `INSTALL_FAILED_USER_RESTRICTED` (Xiaomi etc.) | Turn on "Install via USB" in Developer options |
| Emulator won't start | Turn on *Windows Hypervisor Platform* (Start → "Turn Windows features on or off"), and virtualization in BIOS. Or just use your real phone. |
| `claude` not recognized | New PowerShell window, or sign out/in |
