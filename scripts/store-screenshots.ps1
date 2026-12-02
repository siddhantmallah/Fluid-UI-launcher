# Builds the Play Store phone screenshots (1440x2560, 9:16 as Play requires) from raw phone captures.
#
#   .\scripts\store-screenshots.ps1 -Raw <folder with 1440x3120 PNGs named 01-home.png ...>
#
# Each capture loses its status bar (personal notification icons) and navigation handle, then sits on the
# feature graphic's purple-to-cyan gradient under a short caption. Output: store/screenshots/*.jpg
# (JPEG, no alpha channel - Play rejects transparent PNGs).
param([Parameter(Mandatory)][string]$Raw)
Set-Location (Join-Path $PSScriptRoot "..")
Add-Type -AssemblyName System.Drawing

$captions = [ordered]@{
    "01-home"     = "Your home screen,`nmade of liquid glass"
    "02-drawer"   = "Every app, sorted`ninto groups by Fluid AI"
    "03-folder"   = "Folders that pour open`nand name themselves"
    "04-search"   = "Ask anything.`nAnswered on your phone."
    "05-menu"     = "Gooey menus and`nTidy up with AI"
    "06-widgets"  = "Today, At a Glance`nand Clock widgets built in"
    "07-clock"    = "Place widgets exactly`nwhere you want them"
    "08-settings" = "Private by design:`nGemini Nano, on device"
}

$W = 1440; $H = 2560
$out = "store\screenshots"
New-Item -ItemType Directory -Force $out | Out-Null
Get-ChildItem "$out\*" -Include *.png, *.jpg | Remove-Item

$jpeg = [System.Drawing.Imaging.ImageCodecInfo]::GetImageEncoders() | Where-Object MimeType -eq 'image/jpeg'
$quality = New-Object System.Drawing.Imaging.EncoderParameters 1
$quality.Param[0] = New-Object System.Drawing.Imaging.EncoderParameter ([System.Drawing.Imaging.Encoder]::Quality), 95L

function New-RoundRect([float]$x, [float]$y, [float]$w, [float]$h, [float]$r) {
    $p = New-Object System.Drawing.Drawing2D.GraphicsPath
    $p.AddArc($x, $y, 2 * $r, 2 * $r, 180, 90)
    $p.AddArc($x + $w - 2 * $r, $y, 2 * $r, 2 * $r, 270, 90)
    $p.AddArc($x + $w - 2 * $r, $y + $h - 2 * $r, 2 * $r, 2 * $r, 0, 90)
    $p.AddArc($x, $y + $h - 2 * $r, 2 * $r, 2 * $r, 90, 90)
    $p.CloseFigure(); $p
}

foreach ($name in $captions.Keys) {
    $src = Join-Path $Raw "$name.png"
    if (-not (Test-Path $src)) { Write-Warning "missing $src"; continue }
    $shot = [System.Drawing.Image]::FromFile((Resolve-Path $src))

    $bmp = New-Object System.Drawing.Bitmap $W, $H, ([System.Drawing.Imaging.PixelFormat]::Format24bppRgb)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = 'AntiAlias'; $g.InterpolationMode = 'HighQualityBicubic'
    $g.PixelOffsetMode = 'HighQuality'; $g.TextRenderingHint = 'AntiAliasGridFit'

    # Background: the feature graphic's gradient.
    $bg = New-Object System.Drawing.Drawing2D.LinearGradientBrush (New-Object System.Drawing.Point 0, 0),
        (New-Object System.Drawing.Point $W, $H), ([System.Drawing.Color]::FromArgb(122, 92, 250)),
        ([System.Drawing.Color]::FromArgb(30, 192, 238))
    $g.FillRectangle($bg, 0, 0, $W, $H)

    # Caption.
    $font = New-Object System.Drawing.Font "Segoe UI Semibold", 76, ([System.Drawing.FontStyle]::Regular), ([System.Drawing.GraphicsUnit]::Pixel)
    $fmt = New-Object System.Drawing.StringFormat; $fmt.Alignment = 'Center'; $fmt.LineAlignment = 'Center'
    $g.DrawString($captions[$name], $font, [System.Drawing.Brushes]::White, (New-Object System.Drawing.RectangleF 60, 90, ($W - 120), 300), $fmt)

    # Screenshot: drop the status bar (top 160 px) and the navigation handle (bottom 80 px) -> 1440x2880.
    $srcRect = New-Object System.Drawing.Rectangle 0, 160, 1440, 2880
    $top = 450; $shotH = $H - $top - 110; $shotW = [int]($shotH * 1440 / 2880)
    $x = [int](($W - $shotW) / 2); $radius = 64

    $shadow = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(60, 20, 10, 80))
    $sp = New-RoundRect ($x + 6) ($top + 22) $shotW $shotH $radius
    $g.FillPath($shadow, $sp)

    $clip = New-RoundRect $x $top $shotW $shotH $radius
    $g.SetClip($clip)
    $g.DrawImage($shot, (New-Object System.Drawing.Rectangle $x, $top, $shotW, $shotH), $srcRect, [System.Drawing.GraphicsUnit]::Pixel)
    $g.ResetClip()
    $pen = New-Object System.Drawing.Pen ([System.Drawing.Color]::FromArgb(90, 255, 255, 255)), 4
    $g.DrawPath($pen, $clip)

    $bmp.Save((Join-Path (Resolve-Path $out) "$name.jpg"), $jpeg, $quality)
    $g.Dispose(); $bmp.Dispose(); $shot.Dispose()
}
Get-ChildItem $out | Select-Object Name, @{ n = 'KB'; e = { [int]($_.Length / 1KB) } }
