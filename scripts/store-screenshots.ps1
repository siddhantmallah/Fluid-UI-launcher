# Builds the Play Store phone screenshots (1440x2560, 9:16 as Play requires) from phone captures.
#
#   .\scripts\store-screenshots.ps1 -Raw <folder with 1440x3120 PNGs named 01-cover.png ...>
#
# The captures must already be privacy-cleaned: status-bar icons (notifications) and anything personal
# (addresses, drive times, work or banking apps) blurred. Keep raw captures out of the repo.
# Each capture loses its navigation handle and sits on the navy of the otter feature graphic, under a cream
# caption with a teal accent. Output: store/screenshots/*.jpg (JPEG, no alpha channel - Play rejects
# transparent PNGs).
param([Parameter(Mandatory)][string]$Raw)
Set-Location (Join-Path $PSScriptRoot "..")
Add-Type -AssemblyName System.Drawing

$captions = [ordered]@{
    "01-cover"   = "Meet Mika and Tetsu,`nyour home screen buddies"
    "02-buddy"   = "Pick a buddy.`nSwap any time."
    "03-drawer"  = "Your buddy hangs from`nthe camera in the drawer"
    "04-map"     = "Pin home and work`non a real map"
    "05-look"    = "Set your look`nright from setup"
    "06-clock"   = "Big, bold`nclock styles"
    "07-widgets" = "Today, At a Glance`nand system widgets"
    "08-home"    = "A calm, clever`nhome screen"
}

# Colours of store/feature-graphic.png.
$navyTop = [System.Drawing.Color]::FromArgb(11, 22, 38)
$navyBottom = [System.Drawing.Color]::FromArgb(24, 44, 72)
$cream = [System.Drawing.Color]::FromArgb(245, 231, 207)
$teal = [System.Drawing.Color]::FromArgb(79, 209, 193)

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

    # Background: the feature graphic's navy, a little lighter towards the bottom, with a soft teal glow
    # behind the phone like the otter's halo.
    $bg = New-Object System.Drawing.Drawing2D.LinearGradientBrush (New-Object System.Drawing.Point 0, 0),
        (New-Object System.Drawing.Point 0, $H), $navyTop, $navyBottom
    $g.FillRectangle($bg, 0, 0, $W, $H)
    $halo = New-Object System.Drawing.Drawing2D.GraphicsPath
    $halo.AddEllipse(-200, 900, ($W + 400), 1500)
    $glow = New-Object System.Drawing.Drawing2D.PathGradientBrush $halo
    $glow.CenterColor = [System.Drawing.Color]::FromArgb(70, 60, 110, 140)
    $glow.SurroundColors = @([System.Drawing.Color]::FromArgb(0, 11, 22, 38))
    $g.FillPath($glow, $halo)

    # Caption in cream, with a short teal bar under it.
    $font = New-Object System.Drawing.Font "Segoe UI Semibold", 80, ([System.Drawing.FontStyle]::Regular), ([System.Drawing.GraphicsUnit]::Pixel)
    $fmt = New-Object System.Drawing.StringFormat; $fmt.Alignment = 'Center'; $fmt.LineAlignment = 'Center'
    $creamBrush = New-Object System.Drawing.SolidBrush $cream
    $g.DrawString($captions[$name], $font, $creamBrush, (New-Object System.Drawing.RectangleF 60, 70, ($W - 120), 300), $fmt)
    $bar = New-RoundRect (($W - 140) / 2) 392 140 10 5
    $g.FillPath((New-Object System.Drawing.SolidBrush $teal), $bar)

    # Screenshot: the whole screen except the navigation handle (bottom 80 px) -> 1440x3040.
    $srcRect = New-Object System.Drawing.Rectangle 0, 0, 1440, 3040
    $top = 470; $shotH = $H - $top - 100; $shotW = [int]($shotH * 1440 / 3040)
    $x = [int](($W - $shotW) / 2); $radius = 70

    $shadow = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(90, 0, 0, 0))
    $sp = New-RoundRect ($x + 4) ($top + 24) $shotW $shotH $radius
    $g.FillPath($shadow, $sp)

    $clip = New-RoundRect $x $top $shotW $shotH $radius
    $g.SetClip($clip)
    $g.DrawImage($shot, (New-Object System.Drawing.Rectangle $x, $top, $shotW, $shotH), $srcRect, [System.Drawing.GraphicsUnit]::Pixel)
    $g.ResetClip()
    $pen = New-Object System.Drawing.Pen ([System.Drawing.Color]::FromArgb(110, 79, 209, 193)), 5
    $g.DrawPath($pen, $clip)

    $bmp.Save((Join-Path (Resolve-Path $out) "$name.jpg"), $jpeg, $quality)
    $g.Dispose(); $bmp.Dispose(); $shot.Dispose()
}
Get-ChildItem $out | Select-Object Name, @{ n = 'KB'; e = { [int]($_.Length / 1KB) } }
