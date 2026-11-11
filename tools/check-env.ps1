# SwipeSort - Milestone 0 environment check.
# Only READS information and tries to build the empty project. Changes no settings.
# Run from the project folder:
#   powershell -ExecutionPolicy Bypass -File .\tools\check-env.ps1

$root   = Split-Path -Parent $PSScriptRoot
$report = Join-Path $PSScriptRoot "m0-report.txt"
Set-Location $root
"SwipeSort M0 report - $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')" | Out-File $report -Encoding utf8

function Log($text) {
    $text | Out-File $report -Append -Encoding utf8
    Write-Host $text
}
function Run($label, $command) {
    Log ""
    Log "=== $label ==="
    Log "> $command"
    $out = cmd /c "$command 2>&1"
    if ($out) { $out | ForEach-Object { Log "$_" } }
    Log "(exit code: $LASTEXITCODE)"
}

Log "Project folder: $root"
Log ""
Log "=== Windows ==="
Log ([Environment]::OSVersion.VersionString)

Run "Git"                 "git --version"
Run "Git user name"       "git config --global user.name"
Run "Git user email set?" "git config --global user.email >nul && echo yes"
Run "Git autocrlf"        "git config --global core.autocrlf"
Run "Java"                "java -version"

Log ""
Log "=== JAVA_HOME ==="
Log "JAVA_HOME = $env:JAVA_HOME"
if ($env:JAVA_HOME) { Log "java.exe exists there: $(Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))" }
$studioJbr = "C:\Program Files\Android\Android Studio\jbr"
Log "Android Studio Java found at ${studioJbr}: $(Test-Path "$studioJbr\bin\java.exe")"

Log ""
Log "=== ANDROID_HOME ==="
Log "ANDROID_HOME = $env:ANDROID_HOME"
$sdk = $env:ANDROID_HOME
if (-not $sdk) { $sdk = "$env:LOCALAPPDATA\Android\Sdk" }
Log "SDK folder used for the checks below: $sdk (exists: $(Test-Path $sdk))"
if (Test-Path "$sdk\platforms")   { Log "platforms:   $((Get-ChildItem "$sdk\platforms").Name -join ', ')" }
if (Test-Path "$sdk\build-tools") { Log "build-tools: $((Get-ChildItem "$sdk\build-tools").Name -join ', ')" }
Log "adb.exe in SDK: $(Test-Path "$sdk\platform-tools\adb.exe")"

Run "adb version" "adb version"
Run "adb devices (is the phone connected?)" "adb devices -l"

Log ""
Log "=== Android project ==="
$gradlew = Join-Path $root "android\gradlew.bat"
Log "android\gradlew.bat exists: $(Test-Path $gradlew)"
if (Test-Path $gradlew) {
    Run "Gradle version" "cd /d android && gradlew.bat --version"
    Run "Build (assembleDebug) - the first time can take 5-10 minutes" "cd /d android && gradlew.bat assembleDebug"
    Log "Debug APK exists: $(Test-Path (Join-Path $root 'android\app\build\outputs\apk\debug\app-debug.apk'))"
    if (Test-Path (Join-Path $root "android\.gitignore")) {
        Log ""
        Log "=== android\.gitignore ==="
        Get-Content (Join-Path $root "android\.gitignore") | ForEach-Object { Log "$_" }
    }
} else {
    Log "The Android project has not been created yet (docs\01_SETUP_WINDOWS.md, Step 5)."
}

Run "Git status" "git status --short"

Log ""
Log "DONE. Go back to Claude and type: done"
