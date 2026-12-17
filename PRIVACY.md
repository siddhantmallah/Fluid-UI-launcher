# Fluid AI Launcher — Privacy Policy

_Last updated: 17 December 2026_

Fluid AI Launcher ("the app") is a home screen (launcher) for Android. It is built to work on your phone:
it has **no accounts, no ads, no analytics and no tracking**, and the developer does not collect,
receive or store any of your personal data.

This policy explains what the app can access on your phone, why, and the few cases where something is
sent over the internet.

## What stays on your phone

| What | Why | Where it goes |
|---|---|---|
| List of installed apps, app usage counts | Show your apps, suggest apps, sort folders | Stays on your phone |
| Home screen layout, folders, settings | Remember how you arranged things | Stays on your phone (Android backup may include it if you turned backup on) |
| Quiet mode's to-do list | Show the tasks you write down | Stays on your phone and isn't backed up |
| Notifications (only if you allow notification access) | Notification dots, "Now playing", live updates in At a Glance (directions, timers, missed calls, deliveries), and Fluid AI's one-line notification summaries | Read on your phone and never stored or sent anywhere |
| App usage statistics (only if you allow Usage access) | Better app suggestions | Stays on your phone |
| Contacts (only if you turn on contact search) | Show matching contacts in search | Stays on your phone |
| Calendar (only if you turn on calendar in At a Glance) | Show your next event | Stays on your phone |
| Fluid AI (Gemini Nano) | Today briefing, folder names, notification summaries, answers in search | Runs **on your phone** through Android's AICore. Your text is not sent to the developer or to a server by the app |

## What is sent over the internet (only when you use the feature)

- **Weather** (At a Glance): your approximate location (latitude/longitude, rounded) is sent to
  [Open-Meteo](https://open-meteo.com/) to get the forecast. No identifier is sent.
- **UV index and air quality** (At a Glance and the Today card, with weather on): the same rounded location (about 1 km) is
  sent to Open-Meteo's forecast and [air-quality](https://open-meteo.com/en/docs/air-quality-api) APIs,
  at most about every 30 minutes while the home screen is showing. No identifier is sent.
- **Place name** (Today card, with weather or drive times on and location allowed): to show the area you
  are in (for example "Koramangala, Bengaluru"), your rounded location (about 1 km) is turned into a place
  name by Android's built-in geocoder. On most phones that geocoder is provided by Google Play services,
  which may look the coordinates up online under Google's privacy policy; on phones without Google services
  it is the phone maker's own location service, if the phone has one. The name is kept on your phone
  for a day; phones without a geocoder simply show no place name.
- **Drive times** (At a Glance, if you add a place): your approximate current location and the coordinates
  of the place (for example your home or work) are sent to the free
  [OSRM](https://project-osrm.org/) routing service, or to TomTom if you add your own TomTom key, each time
  the drive time refreshes (at most about every 10 minutes while it is showing, or about every 4 minutes
  with your own TomTom key). No identifier is sent.
  Turning a typed address into coordinates uses Android's built-in geocoder (see Place name above).
- **Home and work address search** (Settings, if you set a home or work place): the text you type is
  sent to [Photon](https://photon.komoot.io/), an OpenStreetMap address search, and to Android's
  built-in geocoder (Google Play services on most phones, or the phone maker's service on phones without
  Google) to suggest matching places. To list nearby places first, your approximate location
  (rounded to about 100 m) is sent with it. When you check the spot on the map, map tiles for that area
  come from [OpenStreetMap](https://www.openstreetmap.org/), and moving the pin sends its coordinates to
  Photon to look up the address there. The place you pick is saved only on your phone.
- **Wallpaper photos** (Wallpaper & style, when you open the photo collection): the app asks
  [Wikimedia Commons](https://commons.wikimedia.org/) for its picture-of-the-day and category lists and
  downloads the previews and the photo you pick. Nothing about you is sent beyond what any web request
  carries (your IP address and the app's name and version as the user agent).
- **Terminal network tools** (Linux home style, only when you run them): `myip` sends one request to
  [ipify](https://www.ipify.org/) (`api.ipify.org`, or `api64.ipify.org` with `-6`), which answers with
  the public IP address the request came from. `ping`, `dig`, `curl`, `headers` and `tlscheck` contact
  only the host you type, using your phone's own network and DNS.
- **App updates**: the app asks Google Play, through Google Play's in-app updates service on your phone,
  whether a newer version is available, and Play downloads and installs it when you agree. This exchange
  is between your phone and Google Play and is covered by Google's privacy policy; the app sends nothing
  of its own.
- **Web search, Maps, Google Lens, Play Store**: when you choose these, the app opens the app or
  website you picked (for example your browser, Google Maps or the Google app) and hands it your
  search or photo. What happens next is covered by that service's own privacy policy.

Updates come from Google Play; the app itself never downloads or installs app code.

## Permissions

- **Location (approximate)** — weather, UV and air quality, the place name on the Today card, drive times
  and listing nearby places first in address search. Optional.
- **Contacts, Calendar** — search results and your next event. Optional, off until you turn them on.
- **Notification access** — dots, Now playing, live updates and summaries. Optional.
- **Do Not Disturb access** — silences the phone while Quiet mode's focus timer runs or when you ask Fluid AI to.
  Optional.
- **Usage access** — smarter app suggestions. Optional.
- **Accessibility service ("Fluid AI gestures")** — used **only** to lock the screen when you double-tap
  the home screen, to open the notification shade when you swipe down and, if you pick a volume panel
  style, to show that panel when you press the volume keys (it handles only the volume keys and ignores
  every other key). It cannot and does not read
  your screen content, and it does not collect or share any data. Optional, off until you turn it on.
- **Set wallpaper, Alarms, Expand status bar, Delete packages, Hidden profiles (Private Space)** —
  launcher features you start yourself.

## Reporting AI content

Fluid AI's text is generated on your phone and can be wrong. Tap **Report** on an answer (or
Settings → Report an AI response) to tell the developer. Only when you tap **Send report**, the reason
you picked, your note and — when reporting an answer — that question and answer are sent to the
developer so the problem can be looked into. Nothing else is attached, and reports are not linked to you.

## Children

The app is not directed at children under 13.

## Changes and contact

If this policy changes, the new version will be published at this address with a new date.
Questions: open an issue at <https://github.com/siddhantmallah/Fluid-UI-launcher/issues>.
