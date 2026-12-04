# Publishing Fluid AI Launcher on Google Play

Google Play is the only place the app ships, and Play installs its updates (the app has no updater of its
own and no install permission).

| What | Command | Output |
|---|---|---|
| Bundle for Play Console | `.\scripts\release.ps1` (or `.\gradlew.bat bundleRelease`) | `app/build/outputs/bundle/release/` |
| APK to try on a phone | `.\gradlew.bat assembleRelease` | `app/build/outputs/apk/release/app-release.apk` |

## 1. One-time setup

1. **Create an upload key** (keep it and its passwords safe; never commit it):
   ```powershell
   keytool -genkeypair -v -keystore E:\keys\fluid-ai-upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000
   ```
2. Create `keystore.properties` in the project root (it's in `.gitignore`):
   ```properties
   storeFile=E:/keys/fluid-ai-upload.jks
   storePassword=...
   keyAlias=upload
   keyPassword=...
   ```
   Without this file the bundle is signed with the debug key and Play Console will refuse it.
3. In Play Console, create the app and turn on **Play App Signing** (the default).
4. The package name is **`app.fluidai.launcher`** (`applicationId` in `app/build.gradle.kts`). It can
   never change after the first upload. The source code keeps its internal `app.kite.launcher`
   namespace, which users and Play never see.

## 2. Store listing

- **App name:** Fluid AI Launcher
- **Short description (80):** A fluid, gooey home screen with on-device AI. No ads, no tracking.
- **Full description:** see below.
- **App icon:** `store/icon-512.png` · **Feature graphic:** `store/feature-graphic.png`
  (regenerate with `.\scripts\store-art.ps1`).
- **Phone screenshots:** at least 2 (home, drawer, folder, search with Fluid AI, widgets, settings).
- **Category:** Personalization · **Contact email:** required (your choice).
- **Privacy policy URL:** `https://github.com/siddhantmallah/Fluid-UI-launcher/blob/main/PRIVACY.md`
  (the file must be pushed to `main` first).

Full description draft:

> Fluid AI Launcher turns your home screen into liquid glass. Icons make room as you drag, folders pour
> open, pages stretch, and the wallpaper glides with you — even on Samsung.
>
> Fluid AI runs on your phone with Gemini Nano: a Today briefing, smart folder names, one-line
> notification summaries, Tidy up, and answers right in search. Nothing you do is sent to a server.
>
> • Folders anywhere, including the dock, resizable into panels
> • Widgets you place exactly where you want, plus built-in At a Glance, Today and Clock widgets
> • Search apps, contacts, settings, maths and quick actions (timers, alarms, directions)
> • Icon packs, themed icons, search bar styles, Private Space and work profile support
> • Motion effects from your phone's sensors, shake to undo
> • No ads, no accounts, no analytics.

## 3. Policy declarations (App content)

- **Accessibility API:** declare it. Purpose: lock screen on double-tap, open the notification
  shade (launcher gestures) and, since 1.2.5, custom volume panels: with a volume panel style picked, the
  service filters key events (`canRequestFilterKeyEvents=true`, the flag is only requested while a style is
  picked), acts on the volume keys only and passes every other key through. Update the declaration and
  video for 1.2.5: Settings → Volume panel → pick a style → press volume keys. The service has `canRetrieveWindowContent=false` and
  `isAccessibilityTool=false`; the app shows a prominent disclosure (`AccessibilityDisclosure`) with an
  "Agree & continue" button before opening Accessibility settings. Play asks for a short video showing
  the disclosure and the feature — record: double-tap home → disclosure → enable → double-tap locks.
- **Default launcher / Home role:** standard launcher category; no special declaration.
- **`PACKAGE_USAGE_STATS`** (Usage access): special access the user grants in system settings.
  Used only for app suggestions; disclose in Data safety (App activity → App interactions, not
  collected/shared, processed on device).
- **Notification listener:** declared in the manifest; the user enables it. Disclose in Data safety.
- **AI-generated content:** Fluid AI answers have a **Report** button, and Settings has
  "Report an AI response". Both open an in-app report dialog (reason + note) — Play requires reporting
  without leaving the app. **Set a report endpoint before uploading:** add
  `aiReportUrl=https://...` to `~/.gradle/gradle.properties` (any HTTPS endpoint accepting a form POST
  with fields `reason`, `note`, `question`, `answer`, `version`). For a Google Form, use its
  `.../formResponse` URL and map each field to the form's own question IDs with
  `aiReportFields=reason=entry.111,note=entry.222,question=entry.333,answer=entry.444,version=entry.555`
  (Google Forms ignores any other field names). Without a URL, the dialog falls back to the GitHub issue page.
- **Ads:** No ads. **Target audience:** 13+ (not for children). **Content rating:** fill the
  questionnaire (no violence, no user-to-user communication).
- **Data safety:** "No data collected" and "No data shared" are accurate for the developer, because
  everything is processed on the device. Network requests to Open-Meteo / OSRM / TomTom contain only
  coordinates, sent on the user's request, and the user can turn them off — Google's guidance counts
  this as "data transferred off the device", so the safe answer is:
  - **Location → Approximate location:** collected? *Yes, not shared*, processed ephemerally, optional,
    purpose *App functionality* (weather, UV / air quality from Open-Meteo, drive times, and the Today card's
    place name, reverse-geocoded by Android's Geocoder, which Play services may resolve online).
  - **App info and performance → Other user-generated content:** *Yes*, only when the user sends an AI
    report (reason, note, the reported question/answer); not shared; purpose *App functionality*
    (content moderation); optional.
  - **Personal info → Address** (since 1.3.0): collected, not shared, processed ephemerally, optional,
    purpose *App functionality*. Home/work search sends the typed text to Photon (OpenStreetMap) and
    the phone's geocoder; the map loads OpenStreetMap tiles; the picked place is stored on the phone only.
  - Not user data, but listed in the privacy policy: Wikimedia Commons wallpaper photo lists / downloads
    (no personal data), the terminal's `myip` request to ipify (user-run; ipify sees the IP like any
    server), and Google Play in-app update checks (Play's own service).
  - **Why "not shared"** (decided 2026-12-04): every service that receives location or address data
    (Android's Geocoder, run by Google Play services or the phone maker; Open-Meteo; OSRM / TomTom; Photon)
    only answers the app's own request and keeps nothing for the developer: Play's *service provider*
    exemption, and for address search also the *user-initiated action* exemption. Only coarse location is
    requested, so it's *Approximate*, not Precise. Drive times send the approximate current location plus the
    saved place's coordinates on each refresh (at most every ~10 min) — covered by Address + Approximate
    location. If a feature ever sends data to a service for its own use (ads, analytics), this changes.
  - Everything else (contacts, calendar, app activity, notifications): *not collected* (on-device only).
  - Data encrypted in transit: Yes (HTTPS). Users can request deletion: not applicable (nothing stored).

## 4. Before each upload

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts` and add a changelog section.
2. `.\scripts\release.ps1` (builds the signed bundle, tags the version, prints the release notes).
3. Upload the `.aab` to an **internal testing** track first, then promote to production.

## Checked for this build

- targetSdk 37 (meets Play's target API requirement); minSdk 26.
- Native libraries are 16 KB page-aligned (required for Android 15+ devices).
- No `QUERY_ALL_PACKAGES`: package visibility uses `<queries>` intents only.
- No self-updater and no `REQUEST_INSTALL_PACKAGES` (Play forbids apps that update themselves).
- Update prompts use Google Play's In-App Updates (`update/PlayUpdates.kt`): At a Glance and Settings show
  "Update available" when Play has a newer version for this user (test tracks included); Play downloads and
  installs it. Debug builds use Play's fake update manager so the prompt can be tried before a release.
- Signing: release builds use your upload key once `keystore.properties` exists. Without it they fall
  back to the debug key (fine on your own phone; Play Console rejects it).
- The old test builds were `app.kite.launcher`, a different app to Android. Installing
  `app.fluidai.launcher` adds a second launcher with a fresh home screen; set it as default, then
  uninstall the old one.
- A debug-signed `app.fluidai.launcher` can't be updated by an upload-key build (or by Play):
  uninstall it once first, or install from Play's internal testing track.
