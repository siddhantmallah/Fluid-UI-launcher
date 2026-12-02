# Builds a Fluid AI Launcher release for Google Play and tags it in git.
#
#   1. Bump versionCode / versionName in app/build.gradle.kts
#   2. Add a "## <version> - <date>" section to app/src/main/assets/CHANGELOG.md (shown as "What's new")
#   3. Run:  .\scripts\release.ps1
#   4. Upload the .aab it prints in Play Console (internal testing first, then production)
#
# Needs keystore.properties (your upload key) in the project root - see PLAY_STORE.md.
# Native tools (Gradle, git) print progress on stderr, so failures are judged by exit codes, not by
# PowerShell's error stream.
Set-Location (Join-Path $PSScriptRoot "..")

if (-not (Test-Path "keystore.properties")) { throw "keystore.properties is missing - create your upload key first (see PLAY_STORE.md)" }

$gradle = Get-Content "app\build.gradle.kts" -Raw
$version = [regex]::Match($gradle, 'versionName\s*=\s*"([^"]+)"').Groups[1].Value
if (-not $version) { throw "versionName not found in app/build.gradle.kts" }
$tag = "v$version"

# Read as UTF-8 explicitly: Windows PowerShell 5.1 would otherwise decode it as ANSI and mangle dashes.
$changelog = [IO.File]::ReadAllText((Resolve-Path "app\src\main\assets\CHANGELOG.md"), [Text.Encoding]::UTF8)
$section = [regex]::Match($changelog, "(?ms)^## $([regex]::Escape($version))\b[^\n]*\n(.*?)(?=^## |\z)").Groups[1].Value.Trim()
if (-not $section) { throw "Add a '## $version - date' section to app/src/main/assets/CHANGELOG.md first" }

if (git tag --list $tag) { throw "Tag $tag already exists - bump versionName first" }

Write-Host "Building Fluid AI Launcher $version..."
.\gradlew.bat bundleRelease
if ($LASTEXITCODE -ne 0) { throw "Build failed" }
$aab = "app\build\outputs\bundle\release\FluidAI-Launcher-$version.aab"
Copy-Item "app\build\outputs\bundle\release\app-release.aab" $aab -Force

git tag $tag
if ($LASTEXITCODE -ne 0) { throw "Couldn't create tag $tag" }
Write-Host ""
Write-Host "Built $aab (tagged $tag - push the tag when you're ready: git push origin $tag)."
Write-Host "Release notes for Play Console:"
Write-Host $section
