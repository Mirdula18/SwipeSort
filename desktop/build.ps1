# SwipeSort for PC - builds desktop\bin\SwipeSort.exe
#
#   powershell -ExecutionPolicy Bypass -File .\desktop\build.ps1
#
# Uses only what comes with Windows (the C# compiler of .NET Framework 4.8). Nothing to install.

$ErrorActionPreference = "Stop"
$here = $PSScriptRoot
$src  = Join-Path $here "src"
$obj  = Join-Path $here "obj"
$bin  = Join-Path $here "bin"
New-Item -ItemType Directory -Force $obj, $bin | Out-Null

$fw  = Join-Path $env:WINDIR "Microsoft.NET\Framework64\v4.0.30319"
$wpf = Join-Path $fw "WPF"
$csc = Join-Path $fw "csc.exe"
if (-not (Test-Path $csc)) { throw "The C# compiler of .NET Framework 4 was not found at $csc" }

# ---- App icon from logo\Swipe, Sort, Save Photos.png (256 px, rounded corners, transparent) ----
$logo = Join-Path (Split-Path $here -Parent) "logo\Swipe, Sort, Save Photos.png"
$iconPng = Join-Path $obj "icon.png"
$iconIco = Join-Path $obj "app.ico"
if ((Test-Path $logo) -and (-not (Test-Path $iconIco) -or (Get-Item $logo).LastWriteTime -gt (Get-Item $iconIco).LastWriteTime)) {
    Add-Type -AssemblyName System.Drawing
    $source = New-Object System.Drawing.Bitmap($logo)
    $size = 256
    $out = New-Object System.Drawing.Bitmap($size, $size, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [System.Drawing.Graphics]::FromImage($out)
    $g.SmoothingMode = "AntiAlias"; $g.InterpolationMode = "HighQualityBicubic"; $g.PixelOffsetMode = "HighQuality"
    $g.Clear([System.Drawing.Color]::Transparent)
    # The rounded square of the logo (measured), drawn edge to edge with its black corners cut off.
    $inset = 3; $r = 116
    $path = New-Object System.Drawing.Drawing2D.GraphicsPath
    $w = $size - 2 * $inset
    $path.AddArc($inset, $inset, $r, $r, 180, 90)
    $path.AddArc($inset + $w - $r, $inset, $r, $r, 270, 90)
    $path.AddArc($inset + $w - $r, $inset + $w - $r, $r, $r, 0, 90)
    $path.AddArc($inset, $inset + $w - $r, $r, $r, 90, 90)
    $path.CloseFigure()
    $g.SetClip($path)
    $g.DrawImage($source, (New-Object System.Drawing.RectangleF(0, 0, $size, $size)),
        (New-Object System.Drawing.RectangleF(97, 101, 1051, 1067)), [System.Drawing.GraphicsUnit]::Pixel)
    $g.Dispose(); $source.Dispose()
    $out.Save($iconPng, [System.Drawing.Imaging.ImageFormat]::Png); $out.Dispose()

    # .ico that simply contains the 256 px PNG (supported since Windows Vista).
    $png = [IO.File]::ReadAllBytes($iconPng)
    $ms = New-Object IO.MemoryStream
    $bw = New-Object IO.BinaryWriter($ms)
    $bw.Write([UInt16]0); $bw.Write([UInt16]1); $bw.Write([UInt16]1)
    $bw.Write([Byte]0); $bw.Write([Byte]0); $bw.Write([Byte]0); $bw.Write([Byte]0)
    $bw.Write([UInt16]1); $bw.Write([UInt16]32); $bw.Write([UInt32]$png.Length); $bw.Write([UInt32]22)
    $bw.Write($png); $bw.Flush()
    [IO.File]::WriteAllBytes($iconIco, $ms.ToArray()); $bw.Dispose()
}

# ---- Compile ----
function Ref($name) {
    foreach ($d in @($wpf, $fw)) { $p = Join-Path $d $name; if (Test-Path $p) { return $p } }
    throw "Missing $name"
}
$refs = "PresentationCore.dll", "PresentationFramework.dll", "WindowsBase.dll", "System.Xaml.dll",
        "WindowsFormsIntegration.dll", "System.Windows.Forms.dll", "System.Drawing.dll",
        "Microsoft.VisualBasic.dll", "System.dll", "System.Core.dll", "System.Xml.dll", "System.Xml.Linq.dll", "System.IO.Compression.dll" | ForEach-Object { "/reference:" + (Ref $_) }

$cscArgs = @("/nologo", "/target:winexe", "/platform:anycpu", "/optimize+", "/warn:4", "/utf8output",
             "/codepage:65001", "/out:$(Join-Path $bin 'SwipeSort.exe')")
if (Test-Path $iconIco) { $cscArgs += "/win32icon:$iconIco"; $cscArgs += "/resource:$iconPng,icon.png" }
$cscArgs += $refs
$cscArgs += Get-ChildItem $src -Filter *.xaml | ForEach-Object { "/resource:$($_.FullName),$($_.Name)" }
$cscArgs += Get-ChildItem $src -Filter *.cs | ForEach-Object { $_.FullName }

& $csc @cscArgs
if ($LASTEXITCODE -ne 0) { throw "Build failed (see the messages above)." }
Write-Host "Built $(Join-Path $bin 'SwipeSort.exe')" -ForegroundColor Green
