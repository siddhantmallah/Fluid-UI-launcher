# Fluid AI Launcher

A minimal, modern Android home screen inspired by the old Evie launcher (whose `Evie.apk` is kept here for reference only — it is closed-source, targets Android 9 and is no longer maintained). Fluid AI Launcher (formerly Kite) is a clean rebuild in **Kotlin + Jetpack Compose + Material 3 / Material You**, targeting **Android 17 (API 37)** and running on Android 8.0+.

## Features

**Fluid design** (on by default, Settings → Look & feel)
- Long-press menu is a drop of liquid glass that drips out of the icon on a gooey neck, with actions, notifications and shortcuts settling in one by one.
- Search drips out of the camera hole and spreads into a frosted panel.
- The wallpaper blurs behind the drawer, search and menus (Android 12+; falls back to solid panels in battery saver).
- At a Glance and the search bar are floating glass pills; icons squish when pressed.
- **Physical motion, not decoration**: everything moves on springs and follows your finger.
  - Dragged icons have weight — they trail your finger, tilt with your speed and fly into their slot when you let go (or get swallowed by a folder / the Remove pill).
  - **Live reflow**: hold an icon over an occupied spot and the occupant slides out of the way (swapping into the space you left); every layout change glides instead of jumping.
  - **Elastic pages**: the grid stretches slightly as you swipe between pages.
  - **Unfurl**: coming back from an app, the dock rises and icons ripple back in from the middle.
- **Moving wallpaper** (Settings → Look & feel): pick a photo and Kite draws the wallpaper itself, so it pans across your pages and zooms + blurs with the drawer and search — on every phone, including Samsung, whose wallpaper engine ignores launcher scrolling. The photo also becomes your system wallpaper.
- **Liquid folders**: hover the middle of an app or folder and both turn liquid — the two icons morph into a preview of the folder on a gooey glass blob; let go to merge (hover the edge instead to make room). Folders pour out of their icon into a glass panel with an **Add apps** button.
- **Today** card (Widgets → Kite → Today) is a living sky: its background follows the real time of day (dawn, daylight, golden hour, night) and weather (drifting clouds, rain, snow, stars), with the sun glowing on its arc from sunrise to sunset. It shows the temperature, high/low, an AI-written line about your day, an hourly forecast when it's tall enough, and upcoming events, free time, when to leave, music and your alarm on bigger sizes.
- **At a Glance** is bold type straight on the wallpaper with an animated weather icon (rays turn, clouds drift, rain falls); music shows moving equalizer bars and meetings a countdown ring. Animations play for a few seconds whenever home appears, then rest — no battery drain while idle.

**Fluid AI** (Settings → Fluid AI, on-device Gemini Nano via AICore — nothing leaves the phone)
- Writes the Today card's summary line from your day (marked ✦).
- Names new folders from what's inside (falls back to built-in categories without AI).
- Understands plain requests in search — "wake me at 6:30", "navigate to the airport", "timer 10 minutes", "open camera" — and offers a one-tap ✦ action.
- **Ask Kite**: questions typed in search get an on-device answer card.
- Settings shows the model status and lets you download Gemini Nano on supported phones; everything works without it.

**Folders anywhere**
- **Dock folders**: drop an app onto a dock app to make a folder right in the dock (like Pixel's hotseat), drop more apps onto it, or drag a home-screen folder into the dock. Tap to open; rename, Add apps and Remove from folder work as on home.
- **Big folders**: long-press a home folder and resize it (up to 4×4) — it becomes a glass panel whose apps open with one tap; extras collapse into a "+N" tile.

**Goo everywhere** (Fluid design)
- Page dots are liquid: the current-page drop stretches and melts from dot to dot as you swipe.
- Dragging over the dock, a drop follows your finger and melts into the slot you'll land in.
- The app drawer's top edge bulges like a pulled sheet of liquid mid-swipe and settles flat.
- Long-pressing empty home space pours a liquid menu out of your fingertip.

**Fluid AI, everywhere** (on-device)
- Long-press an app with 2+ notifications: a ✦ one-line digest of them, written on the phone.
- ✦ Tidy up with AI (long-press home): gathers loose apps of the same kind into folders, named by Gemini Nano — with Undo.
- The Today briefing knows which apps are waiting for you (names and counts only).

**Smooth**: the wallpaper is a GPU-resident bitmap uploaded once and blurred by cross-fading a pre-softened copy — no per-frame uploads or full-screen blurs (janky frames 7.4% → 0.3% on a Galaxy S-series test phone).

**App drawer search** is a floating glass pill at the bottom, within thumb reach. It slips away while you scroll (up or down) and springs back when the list settles; while you type it rides just above the keyboard.

**Updates**
- Google Play installs updates. Settings → Updates opens the Play Store page.
- After an update, "What's new" lists the changes (from `app/src/main/assets/CHANGELOG.md`); Settings → What's new shows the full history.

**Groups**
- App drawer shows your groups and generated ones (Social & Chat, Games, Money, Photos, Browsers…) above the A–Z list. Long-press an app → Add to group. Tap a generated group → "Keep as my group" to edit it.
- Home screen folders: drop an app on another app, or long-press → Add to folder.

**Home**
- **Multiple pages**: swipe left/right; with Moving wallpaper on, the wallpaper glides with you. Drag an icon to the screen edge and hold to flip pages; dragging always offers a fresh page at the end, and empty pages disappear on their own. Home button returns to the first page.
- Free-form grid (3–6 columns × 4–7 rows): long-press anything and drag it anywhere. Drag apps straight out of the drawer onto the home screen or dock. Drop on **Remove** / **Uninstall** at the top.
- **Notification dots** (or counts) on home, dock, drawer and folders, in your theme colour. Long-press an app to see its notifications — tap to open, ✕ to dismiss. Respects each app's "show dot" setting.
- **Folders**: drop an app onto another app. Tap to open, tap the title to rename, **Add apps** to pick more; long-press an app inside → Remove from folder. Folder icons show 1–4 apps in a glass squircle.
- **Shortcuts on home**: long-press an app → tap the add icon next to a shortcut. Chrome's "Add to Home screen" and apps that offer to pin a widget also work.
- **New apps** are added to the home screen automatically (Settings → Home screen).
- **Widgets**: long-press empty space → Widgets, pick one, then drag its frame where you want it and tap **Add here** (it starts on the first page with room). Long-press a placed widget to get resize handles (respects each widget's min/max size; fixed-size widgets can still drop their empty top/bottom space).
- **At a Glance** (Pixel-style, context-aware): the top line shows what matters now — an upcoming meeting (with "Leave by…"), the music playing, your weekday commute, or the date + weather. Extras underneath: rain in the next few hours, flashlight on, next alarm, Do Not Disturb, charging. All extras are opt-in in Settings → At a Glance.
- **Now Playing**: shows music/podcasts playing on the phone with play/pause and skip (needs notification access; Kite never reads notifications). Kite never uses the mic; "identify song" in search hands off to Google's song search or Shazam.
- **Travel times & traffic**: drive time to your next event and your home/work commute (OpenStreetMap estimate, no live traffic), or real-time traffic delays with an optional free TomTom key. Tap to open Google Maps navigation.
- **Clock** widget: move it and resize it to any shape — it stacks hours over minutes when tall.
- **Dock** with Pixel-style suggestions: empty slots fill with apps you're likely to open (outlined). Long-press a suggestion to pin it or "Don't suggest". Optional Usage access makes suggestions learn from all app use.
- Pixel-style search bar: your search app's icon, voice, and Google Lens (when installed).
- Text adapts to the wallpaper (dark text on light wallpapers, Android 12+).

**Gestures**
- Swipe up → app drawer (follows your finger, springs open/closed).
- Swipe down → search *or* notification shade (setting).
- Double-tap → lock screen (optional, via the "Fluid AI gestures" accessibility helper).
- Long-press empty space → wallpaper & settings.
- Predictive back animation when closing the drawer.

**App drawer**
- Suggested apps row on top, then an A–Z grid with a fast-scroll letter strip and inline filter.
- Work profile, Private Space (Android 15+) and Clone profile tabs, with pause/resume and lock/unlock.

**Universal search**
- Apps (forgiving matching: "wa" → WhatsApp, "gm" → Google Maps, accents ignored, ranked by your usage).
- App shortcuts ("New message", "Navigate home"…), contacts (opt-in), and jump-to system settings ("wifi", "battery", "developer"…).
- Calculator: `12*7`, `(4+6)/3`, `2^10`, `80*15%` — tap to copy.
- Quick actions: `timer 5m`, `alarm 7:30 am`, `torch`, web addresses, phone numbers.
- Web search (pick Google, DuckDuckGo, Brave, Bing, Ecosia, Startpage or system default) and Play Store search.
- Frequently-used apps when search opens.

**Long-press any app**
- Its app shortcuts, plus Pin/Unpin, Move left/right (on home), Rename, Hide, App info, Uninstall.

**Look & feel**
- Material You dynamic colour, light/dark/auto theme, themed (monochrome) icons on Android 13+.
- Icon size, home and drawer column counts, toggles for labels, clock and search bar.

## Build

Requirements: JDK 17 and the Android SDK (platform 37). No Android Studio needed.

| What | Command | Output |
|---|---|---|
| Google Play bundle | `.\gradlew.bat bundleRelease` | `app\build\outputs\bundle\release\app-release.aab` |
| APK to try on your phone | `.\gradlew.bat assembleRelease` | `app\build\outputs\apk\release\app-release.apk` |

```powershell
adb install -r app\build\outputs\apk\release\app-release.apk
```

Debug build: `.\gradlew.bat installDebug`. Publishing on Google Play: [PLAY_STORE.md](PLAY_STORE.md).

Release builds are signed with your upload key once `keystore.properties` exists (see PLAY_STORE.md); until then they use the debug key, which is fine for testing but Google Play will refuse it.

Then open **Fluid AI Settings** → **Set as default**, or press Home and pick Fluid AI Launcher.

> If Gradle fails with `Unable to establish loopback connection`, point Java's socket temp dir at a short path without spaces:
> `$env:JAVA_TOOL_OPTIONS = "-Djdk.net.unixdomain.tmpdir=C:\tmp"`

## Project layout

```
app/src/main/java/app/kite/launcher/
  MainActivity.kt          home activity (HOME intent, edge-to-edge, back handling)
  LauncherViewModel.kt     app list, favourites, usage-based suggestions
  data/                    LauncherApps repository (profiles, shortcuts, icons) and DataStore prefs
  search/                  matcher, calculator, quick actions, settings shortcuts, contacts
  system/                  system intents, torch, optional accessibility helper
  ui/                      home, drawer, search, menus, settings, theme
```

## Releasing an update

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Add a `## <version> — <date>` section to [`app/src/main/assets/CHANGELOG.md`](app/src/main/assets/CHANGELOG.md) (shown as "What's new" after the update).
3. Run `.\scripts\release.ps1`. It builds the signed bundle and tags the version.
4. Upload the `.aab` in Play Console (internal testing first, then production).
