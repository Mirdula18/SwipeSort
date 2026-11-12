# SwipeSort - creates the signing key ("keystore") for the shareable APK. Run it ONCE.
#
#   powershell -ExecutionPolicy Bypass -File .\tools\make-keystore.ps1
#
# What it does:
#   1. Asks you to choose a password (typed twice, not shown on screen).
#   2. Creates the key file  C:\dev\keys\swipesort.jks   (outside the project, never in git).
#   3. Writes  android\keystore.properties  so the build can sign the APK (git-ignored).
#
# KEEP THE KEY FILE AND THE PASSWORD SAFE. If you lose either one, new versions of the app
# can no longer be installed over the old one - everyone would have to uninstall first.

$ErrorActionPreference = "Stop"

$root      = Split-Path -Parent $PSScriptRoot
$keyDir    = "C:\dev\keys"
$keyFile   = Join-Path $keyDir "swipesort.jks"
$propsFile = Join-Path $root "android\keystore.properties"
$alias     = "swipesort"

# keytool comes with Android Studio's Java.
$keytool = $null
if ($env:JAVA_HOME) { $keytool = Join-Path $env:JAVA_HOME "bin\keytool.exe" }
if (-not $keytool -or -not (Test-Path $keytool)) {
    $keytool = "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe"
}
if (-not (Test-Path $keytool)) {
    Write-Host "Could not find keytool.exe. Is Android Studio installed?" -ForegroundColor Red
    exit 1
}

if (Test-Path $keyFile) {
    Write-Host "A key file already exists: $keyFile" -ForegroundColor Yellow
    Write-Host "Nothing was changed. (Never create a second key - updates would stop working.)"
    exit 1
}

function Read-Plain($prompt) {
    $secure = Read-Host -Prompt $prompt -AsSecureString
    $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try { return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
}

Write-Host ""
Write-Host "Choose a password for the SwipeSort signing key."
Write-Host "Rules: at least 8 characters; letters, digits and simple symbols only; no spaces."
Write-Host "Write it down somewhere safe (not in this project folder)."
Write-Host ""

$password = $null
while ($true) {
    $first = Read-Plain "Password"
    if ($first.Length -lt 8)                { Write-Host "Too short (need 8 or more)." -ForegroundColor Yellow; continue }
    if ($first -notmatch '^[\x21-\x7E]+$')  { Write-Host "Use only plain letters, digits and symbols, no spaces." -ForegroundColor Yellow; continue }
    if ($first -match '[\\"''`$%^&|<>]')    { Write-Host "Please avoid these characters:  \ "" ' `` `$ % ^ & | < >" -ForegroundColor Yellow; continue }
    $second = Read-Plain "Type it again"
    if ($first -cne $second)                { Write-Host "The two passwords are different. Try again." -ForegroundColor Yellow; continue }
    $password = $first
    break
}

New-Item -ItemType Directory -Force $keyDir | Out-Null

# The password is handed to keytool through an environment variable of this window only.
$env:SWIPESORT_KS_PASS = $password
$ErrorActionPreference = "Continue"   # keytool prints normal progress messages as "errors"
try {
    & $keytool -genkeypair `
        -keystore $keyFile -storetype PKCS12 `
        -alias $alias -keyalg RSA -keysize 2048 -validity 10000 `
        -dname "CN=SwipeSort, O=Internal" `
        -storepass:env SWIPESORT_KS_PASS -keypass:env SWIPESORT_KS_PASS
    $code = $LASTEXITCODE
} finally {
    Remove-Item Env:\SWIPESORT_KS_PASS -ErrorAction SilentlyContinue
}

if ($code -ne 0 -or -not (Test-Path $keyFile)) {
    Write-Host "keytool failed (exit code $code). Nothing else was changed." -ForegroundColor Red
    exit 1
}

$props = @(
    "# Created by tools\make-keystore.ps1. Git-ignored - never commit or share this file.",
    ("storeFile=" + ($keyFile -replace '\\', '/')),
    "storePassword=$password",
    "keyAlias=$alias",
    "keyPassword=$password"
) -join "`r`n"
[IO.File]::WriteAllText($propsFile, $props + "`r`n", [Text.Encoding]::ASCII)

Write-Host ""
Write-Host "Done." -ForegroundColor Green
Write-Host "  Key file : $keyFile"
Write-Host "  Settings : $propsFile"
Write-Host ""
Write-Host "IMPORTANT - back up now:" -ForegroundColor Yellow
Write-Host "  1. Copy  $keyFile  to a USB stick or your cloud drive."
Write-Host "  2. Keep the password with it (or in a password manager)."
Write-Host ""
Write-Host "Then go back to Claude and type: done"
