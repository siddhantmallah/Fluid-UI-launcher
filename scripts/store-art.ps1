# Renders Google Play store art for Fluid AI Launcher straight from the adaptive icon's vector files,
# so the store icon always matches the app icon:
#   store/icon-512.png             (512 x 512 hi-res icon)
#   store/feature-graphic.png      (1024 x 500 feature graphic)
# Run:  powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\store-art.ps1 [-OutDir store]
param([string]$OutDir = "store")
Add-Type -AssemblyName PresentationCore, PresentationFramework, WindowsBase
Set-Location (Join-Path $PSScriptRoot "..")
New-Item -ItemType Directory -Force $OutDir | Out-Null
$OutDir = (Resolve-Path $OutDir).Path  # .NET file APIs need a full path

$android = "http://schemas.android.com/apk/res/android"

function To-Color([string]$hex) {
    # Android #AARRGGBB / #RRGGBB.
    $h = $hex.TrimStart('#')
    if ($h.Length -eq 6) { $h = "FF" + $h }
    return [System.Windows.Media.Color]::FromArgb(
        [Convert]::ToByte($h.Substring(0, 2), 16), [Convert]::ToByte($h.Substring(2, 2), 16),
        [Convert]::ToByte($h.Substring(4, 2), 16), [Convert]::ToByte($h.Substring(6, 2), 16))
}

# Draws every <path> of an Android vector drawable (108 x 108 viewport) into a DrawingContext.
function Draw-Vector($dc, [string]$file) {
    [xml]$doc = Get-Content $file -Raw
    foreach ($p in $doc.vector.path) {
        $data = $p.GetAttribute("pathData", $android)
        $geo = [System.Windows.Media.Geometry]::Parse($data)
        if ($p.GetAttribute("fillType", $android) -eq "evenOdd") {
            $pg = [System.Windows.Media.PathGeometry]::CreateFromGeometry($geo); $pg.FillRule = "EvenOdd"; $geo = $pg
        }
        $brush = $null
        $fill = $p.GetAttribute("fillColor", $android)
        if ($fill) { $brush = New-Object System.Windows.Media.SolidColorBrush (To-Color $fill) }
        $grad = $p.SelectSingleNode("*[local-name()='attr']/*[local-name()='gradient']")
        if ($grad) {
            $stops = New-Object System.Windows.Media.GradientStopCollection
            foreach ($it in $grad.item) { $stops.Add((New-Object System.Windows.Media.GradientStop((To-Color $it.GetAttribute("color", $android)), [double]$it.GetAttribute("offset", $android)))) }
            if ($grad.GetAttribute("type", $android) -eq "radial") {
                $r = [double]$grad.GetAttribute("gradientRadius", $android)
                $c = New-Object System.Windows.Point([double]$grad.GetAttribute("centerX", $android), [double]$grad.GetAttribute("centerY", $android))
                $brush = New-Object System.Windows.Media.RadialGradientBrush; $brush.GradientStops = $stops
                $brush.MappingMode = "Absolute"; $brush.Center = $c; $brush.GradientOrigin = $c; $brush.RadiusX = $r; $brush.RadiusY = $r
            } else {
                $brush = New-Object System.Windows.Media.LinearGradientBrush; $brush.GradientStops = $stops
                $brush.MappingMode = "Absolute"
                $brush.StartPoint = New-Object System.Windows.Point([double]$grad.GetAttribute("startX", $android), [double]$grad.GetAttribute("startY", $android))
                $brush.EndPoint = New-Object System.Windows.Point([double]$grad.GetAttribute("endX", $android), [double]$grad.GetAttribute("endY", $android))
            }
        }
        $pen = $null
        $stroke = $p.GetAttribute("strokeColor", $android)
        if ($stroke) {
            $pen = New-Object System.Windows.Media.Pen((New-Object System.Windows.Media.SolidColorBrush (To-Color $stroke)), [double]$p.GetAttribute("strokeWidth", $android))
            $pen.StartLineCap = "Round"; $pen.EndLineCap = "Round"; $pen.LineJoin = "Round"
        }
        $dc.DrawGeometry($brush, $pen, $geo)
    }
}

function Save-Png($visual, [int]$w, [int]$h, [string]$path) {
    $bmp = New-Object System.Windows.Media.Imaging.RenderTargetBitmap($w, $h, 96, 96, [System.Windows.Media.PixelFormats]::Pbgra32)
    $bmp.Render($visual)
    $enc = New-Object System.Windows.Media.Imaging.PngBitmapEncoder
    $enc.Frames.Add([System.Windows.Media.Imaging.BitmapFrame]::Create($bmp))
    $fs = [System.IO.File]::Create($path); $enc.Save($fs); $fs.Close()
}

$bg = "app/src/main/res/drawable/ic_launcher_background.xml"
$fg = "app/src/main/res/drawable/ic_launcher_foreground.xml"

# --- 512 icon: the middle 90 units of the 108 canvas, full bleed (Play rounds the corners itself).
$v = New-Object System.Windows.Media.DrawingVisual
$dc = $v.RenderOpen()
$s = 512 / 90.0
$off = -9 * $s
$dc.PushTransform([System.Windows.Media.MatrixTransform]::new($s, 0, 0, $s, $off, $off))
Draw-Vector $dc $bg
Draw-Vector $dc $fg
$dc.Pop(); $dc.Close()
Save-Png $v 512 512 (Join-Path $OutDir "icon-512.png")

# --- Feature graphic: navy field, the otter peeking up on the right, the name on the left.
$W = 1024; $H = 500
$v = New-Object System.Windows.Media.DrawingVisual
$dc = $v.RenderOpen()
$stops = New-Object System.Windows.Media.GradientStopCollection
$stops.Add((New-Object System.Windows.Media.GradientStop((To-Color "#FF1C3556"), 0)))
$stops.Add((New-Object System.Windows.Media.GradientStop((To-Color "#FF0B1626"), 1)))
$field = New-Object System.Windows.Media.RadialGradientBrush; $field.GradientStops = $stops
$field.MappingMode = "Absolute"; $field.Center = New-Object System.Windows.Point(780, 260); $field.GradientOrigin = $field.Center; $field.RadiusX = 620; $field.RadiusY = 620
$dc.DrawRectangle($field, $null, (New-Object System.Windows.Rect(0, 0, $W, $H)))
# A soft ring for the otter to peek into.
$ring = New-Object System.Windows.Media.SolidColorBrush (To-Color "#14FFFFFF")
$dc.DrawEllipse($ring, $null, (New-Object System.Windows.Point(782, 300)), 230, 230)
# Otter: foreground only, scaled so its head fills the ring and its neck runs off the bottom edge.
$s = 6.4
$ox = 782 - 54 * $s; $oy = 300 - 58 * $s; $clipH = ($H - $oy) / $s
$dc.PushTransform([System.Windows.Media.MatrixTransform]::new($s, 0, 0, $s, $ox, $oy))
$dc.PushClip([System.Windows.Media.RectangleGeometry]::new([System.Windows.Rect]::new(0, 0, 108, $clipH)))
Draw-Vector $dc $fg
$dc.Pop(); $dc.Pop()
$type = New-Object System.Windows.Media.Typeface((New-Object System.Windows.Media.FontFamily("Segoe UI")), "Normal", "Bold", "Normal")
$light = New-Object System.Windows.Media.Typeface((New-Object System.Windows.Media.FontFamily("Segoe UI")), "Normal", "Normal", "Normal")
$cream = New-Object System.Windows.Media.SolidColorBrush (To-Color "#FFF5E7CF")
$teal = New-Object System.Windows.Media.SolidColorBrush (To-Color "#FF4FD1C1")
$culture = [System.Globalization.CultureInfo]::GetCultureInfo("en-us")
$title = New-Object System.Windows.Media.FormattedText("Fluid AI`nLauncher", $culture, "LeftToRight", $type, 76, $cream, 1.0)
$title.LineHeight = 84
$dc.DrawText($title, (New-Object System.Windows.Point(72, 118)))
$tag = New-Object System.Windows.Media.FormattedText("A calm, clever home screen.", $culture, "LeftToRight", $light, 30, $teal, 1.0)
$dc.DrawText($tag, (New-Object System.Windows.Point(76, 318)))
$dc.Close()
Save-Png $v $W $H (Join-Path $OutDir "feature-graphic.png")
Write-Host "Wrote $OutDir\icon-512.png and $OutDir\feature-graphic.png"
