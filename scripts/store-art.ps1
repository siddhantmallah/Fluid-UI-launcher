# Renders Google Play store art for Fluid AI Launcher from the same shapes as the adaptive icon:
#   store/icon-512.png             (512 x 512 hi-res icon)
#   store/feature-graphic.png      (1024 x 500 feature graphic)
# Run:  powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\store-art.ps1
Add-Type -AssemblyName System.Drawing
Set-Location (Join-Path $PSScriptRoot "..")
New-Item -ItemType Directory -Force "store" | Out-Null

function New-Color([string]$hex, [int]$alpha = 255) {
    $c = [System.Drawing.ColorTranslator]::FromHtml($hex)
    return [System.Drawing.Color]::FromArgb($alpha, $c.R, $c.G, $c.B)
}

# Draws the drop + droplet + sparkle in icon units (a 108 x 108 canvas) at offset/scale.
function Draw-Mark($g, [float]$ox, [float]$oy, [float]$s) {
    $tx = { param($x) $ox + $x * $s }
    $ty = { param($y) $oy + $y * $s }

    function Drop-Path([float]$dy) {
        $p = New-Object System.Drawing.Drawing2D.GraphicsPath
        $p.AddBezier((& $tx 54), (& $ty (29 + $dy)), (& $tx 54), (& $ty (29 + $dy)), (& $tx 74), (& $ty (49 + $dy)), (& $tx 74), (& $ty (61 + $dy)))
        $p.AddArc((& $tx 34), (& $ty (41 + $dy)), 40 * $s, 40 * $s, 0, 180)
        $p.AddBezier((& $tx 34), (& $ty (61 + $dy)), (& $tx 34), (& $ty (49 + $dy)), (& $tx 54), (& $ty (29 + $dy)), (& $tx 54), (& $ty (29 + $dy)))
        $p.CloseFigure()
        return $p
    }

    # Shadow, then the drop with a white-to-lavender gradient.
    $shadow = Drop-Path 3
    $g.FillPath((New-Object System.Drawing.SolidBrush (New-Color "#000000" 38)), $shadow)
    $drop = Drop-Path 0
    $dropBrush = New-Object System.Drawing.Drawing2D.LinearGradientBrush(
        (New-Object System.Drawing.PointF((& $tx 40), (& $ty 30))),
        (New-Object System.Drawing.PointF((& $tx 66), (& $ty 82))),
        (New-Color "#FFFFFF"), (New-Color "#E3E8FF"))
    $g.FillPath($dropBrush, $drop)

    # The droplet breaking away, and its neck.
    $white = New-Object System.Drawing.SolidBrush (New-Color "#FFFFFF")
    $g.FillEllipse($white, (& $tx 65), (& $ty 31), 11 * $s, 11 * $s)
    $neck = New-Object System.Drawing.Drawing2D.GraphicsPath
    $neck.AddBezier((& $tx 61.60), (& $ty 38.20), (& $tx 64.00), (& $ty 39.80), (& $tx 65.27), (& $ty 39.60), (& $tx 65.40), (& $ty 37.60))
    $neck.AddLine((& $tx 65.40), (& $ty 37.60), (& $tx 68.40), (& $ty 41.60))
    $neck.AddBezier((& $tx 68.40), (& $ty 41.60), (& $tx 66.67), (& $ty 41.47), (& $tx 65.93), (& $ty 42.47), (& $tx 66.20), (& $ty 44.60))
    $neck.CloseFigure()
    $g.FillPath($white, $neck)

    # Gloss.
    $gloss = New-Object System.Drawing.Drawing2D.GraphicsPath
    $gloss.AddBezier((& $tx 42.5), (& $ty 58.5), (& $tx 42.5), (& $ty 53.5), (& $tx 46), (& $ty 48.5), (& $tx 49), (& $ty 45.5))
    $gloss.AddBezier((& $tx 49), (& $ty 45.5), (& $tx 47.6), (& $ty 49.5), (& $tx 46.4), (& $ty 53.8), (& $tx 46.6), (& $ty 58.4))
    $gloss.AddBezier((& $tx 46.6), (& $ty 58.4), (& $tx 46.7), (& $ty 60.4), (& $tx 42.5), (& $ty 60.6), (& $tx 42.5), (& $ty 58.5))
    $gloss.CloseFigure()
    $g.FillPath((New-Object System.Drawing.SolidBrush (New-Color "#FFFFFF" 153)), $gloss)

    # Sparkles: 4-point stars made of quadratic curves (as cubic Beziers).
    function Star($cx, $cy, $r, $k) {
        $p = New-Object System.Drawing.Drawing2D.GraphicsPath
        $pts = @(@(0, -1), @(1, 0), @(0, 1), @(-1, 0), @(0, -1))
        for ($i = 0; $i -lt 4; $i++) {
            $a = $pts[$i]; $b = $pts[$i + 1]
            $ax = $cx + $a[0] * $r; $ay = $cy + $a[1] * $r
            $bx = $cx + $b[0] * $r; $by = $cy + $b[1] * $r
            # Control point pulled toward the centre.
            $qx = $cx + ($a[0] + $b[0]) * $r * $k; $qy = $cy + ($a[1] + $b[1]) * $r * $k
            $c1x = $ax + 2 / 3 * ($qx - $ax); $c1y = $ay + 2 / 3 * ($qy - $ay)
            $c2x = $bx + 2 / 3 * ($qx - $bx); $c2y = $by + 2 / 3 * ($qy - $by)
            $p.AddBezier((& $tx $ax), (& $ty $ay), (& $tx $c1x), (& $ty $c1y), (& $tx $c2x), (& $ty $c2y), (& $tx $bx), (& $ty $by))
        }
        $p.CloseFigure()
        return $p
    }
    $sparkBrush = New-Object System.Drawing.Drawing2D.LinearGradientBrush(
        (New-Object System.Drawing.PointF((& $tx 45), (& $ty 50))),
        (New-Object System.Drawing.PointF((& $tx 67), (& $ty 75))),
        (New-Color "#7B4DFF"), (New-Color "#2BA9F2"))
    $g.FillPath($sparkBrush, (Star 56 62.5 11.5 0.07))
    $g.FillPath((New-Object System.Drawing.SolidBrush (New-Color "#7B4DFF")), (Star 65.5 72.5 3.5 0.07))
}

function Fill-Background($g, [int]$w, [int]$h) {
    $bg = New-Object System.Drawing.Drawing2D.LinearGradientBrush(
        (New-Object System.Drawing.Point(0, 0)), (New-Object System.Drawing.Point($w, $h)),
        (New-Color "#7B4DFF"), (New-Color "#17C6EE"))
    $blend = New-Object System.Drawing.Drawing2D.ColorBlend(3)
    $blend.Colors = @((New-Color "#7B4DFF"), (New-Color "#4A6CF7"), (New-Color "#17C6EE"))
    $blend.Positions = @(0.0, 0.55, 1.0)
    $bg.InterpolationColors = $blend
    $g.FillRectangle($bg, 0, 0, $w, $h)
    # Soft bloom in the top-left.
    $bloom = New-Object System.Drawing.Drawing2D.GraphicsPath
    $r = [Math]::Min($w, $h) * 0.8
    $bloom.AddEllipse(-$r * 0.45, -$r * 0.5, $r * 1.2, $r * 1.2)
    $pb = New-Object System.Drawing.Drawing2D.PathGradientBrush($bloom)
    $pb.CenterColor = New-Color "#FFFFFF" 60
    $pb.SurroundColors = @((New-Color "#FFFFFF" 0))
    $g.FillPath($pb, $bloom)
}

function New-Canvas([int]$w, [int]$h) {
    $bmp = New-Object System.Drawing.Bitmap($w, $h, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $g.TextRenderingHint = [System.Drawing.Text.TextRenderingHint]::AntiAliasGridFit
    return @($bmp, $g)
}

# 512 x 512 icon: the 108-unit adaptive canvas scaled up, cropped to the visible 72-unit area like Play does.
$icon = New-Canvas 512 512
Fill-Background $icon[1] 512 512
$scale = 512 / 72.0
Draw-Mark $icon[1] (-18 * $scale) (-18 * $scale) $scale
$icon[0].Save((Resolve-Path "store").Path + "\icon-512.png", [System.Drawing.Imaging.ImageFormat]::Png)

# 1024 x 500 feature graphic: mark on the left, name and tagline on the right.
$fg = New-Canvas 1024 500
Fill-Background $fg[1] 1024 500
Draw-Mark $fg[1] -40 -20 5.0
$white = New-Object System.Drawing.SolidBrush (New-Color "#FFFFFF")
$soft = New-Object System.Drawing.SolidBrush (New-Color "#FFFFFF" 215)
$fg[1].DrawString("Fluid AI Launcher", (New-Object System.Drawing.Font("Segoe UI Semibold", 44)), $white, 430, 172)
$fg[1].DrawString("A home screen that flows, with on-device AI", (New-Object System.Drawing.Font("Segoe UI", 18)), $soft, 436, 256)
$fg[0].Save((Resolve-Path "store").Path + "\feature-graphic.png", [System.Drawing.Imaging.ImageFormat]::Png)
Write-Host "Wrote store\icon-512.png and store\feature-graphic.png"
