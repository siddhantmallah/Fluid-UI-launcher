# Publishes a Kite release to GitHub so installed copies can update themselves.
#
#   1. Bump versionCode / versionName in app/build.gradle.kts
#   2. Add a "## <version> - <date>" section to app/src/main/assets/CHANGELOG.md
#   3. Run:  .\scripts\release.ps1            (or -Draft to review on GitHub first)
#
# The APK must be signed with the same key every time, or Android refuses the update.
# Kite's release build uses this machine's debug key (~/.android/debug.keystore) - keep it safe,
# or switch app/build.gradle.kts to your own release keystore before the first public release.
param([switch]$Draft)
# Native tools (Gradle, git, gh) print progress on stderr, so failures are judged by exit codes, not by
# PowerShell's error stream.
Set-Location (Join-Path $PSScriptRoot "..")

$gradle = Get-Content "app\build.gradle.kts" -Raw
$version = [regex]::Match($gradle, 'versionName\s*=\s*"([^"]+)"').Groups[1].Value
if (-not $version) { throw "versionName not found in app/build.gradle.kts" }
$tag = "v$version"

# Release notes = this version's section of the changelog.
# Read as UTF-8 explicitly: Windows PowerShell 5.1 would otherwise decode it as ANSI and mangle dashes.
$changelog = [IO.File]::ReadAllText((Resolve-Path "app\src\main\assets\CHANGELOG.md"), [Text.Encoding]::UTF8)
$section = [regex]::Match($changelog, "(?ms)^## $([regex]::Escape($version))\b[^\n]*\n(.*?)(?=^## |\z)").Groups[1].Value.Trim()
if (-not $section) { throw "Add a '## $version - date' section to app/src/main/assets/CHANGELOG.md first" }
$notes = Join-Path $env:TEMP "kite-notes-$version.md"
[IO.File]::WriteAllText($notes, $section, (New-Object Text.UTF8Encoding $false))

if (git tag --list $tag) { throw "Tag $tag already exists - bump versionName first" }

Write-Host "Building Kite $version..."
.\gradlew.bat assembleRelease
if ($LASTEXITCODE -ne 0) { throw "Build failed" }
$apk = "app\build\outputs\apk\release\Kite-$version.apk"
Copy-Item "app\build\outputs\apk\release\app-release.apk" $apk -Force

git tag $tag
if ($LASTEXITCODE -ne 0) { throw "Couldn't create tag $tag" }
git push origin $tag
if ($LASTEXITCODE -ne 0) { throw "Couldn't push tag $tag" }
$ghArgs = @($tag, $apk, "--title", "Kite $version", "--notes-file", $notes)
if ($Draft) { $ghArgs += "--draft" }
gh release create @ghArgs
if ($LASTEXITCODE -ne 0) { throw "GitHub release failed (the tag $tag was pushed; rerun 'gh release create' by hand)" }
Write-Host "Released Kite $version - installed copies will offer it within 12 hours (or via Settings -> Check for updates)."
