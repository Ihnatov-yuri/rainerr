# Rainerr Weather

[![Release](https://img.shields.io/badge/release-1.0.0-2f6fb3)](https://github.com/Ihnatov-yuri/rainerr/releases/latest)
![minSdk](https://img.shields.io/badge/minSdk-26-3ddc84?logo=android&logoColor=white)
![Wear OS](https://img.shields.io/badge/Wear%20OS-3%2B-4285f4?logo=wearos&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7f52ff?logo=kotlin&logoColor=white)

A native Android weather app that tells you when the rain starts and how sure the forecast is. It has home screen widgets, a motorcycle ride planner and a Wear OS watch app. No ads, no tracking, no account.

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/home.png" width="200" alt="Home screen: current conditions and the hourly forecast"><br><sub>Now and the next hours</sub></td>
    <td align="center"><img src="docs/screenshots/forecast-14-day.png" width="200" alt="14-day forecast with range bars and Ride tags"><br><sub>14 days</sub></td>
    <td align="center"><img src="docs/screenshots/day-details.png" width="200" alt="A day opened in the 14-day list, with its temperature curve"><br><sub>Tap a day for its curve</sub></td>
    <td align="center"><img src="docs/screenshots/radar-and-models.png" width="200" alt="Precipitation map card and the model agreement table"><br><sub>Radar and model agreement</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/ride-planner.png" width="200" alt="Ride planner: route map and the best times to leave"><br><sub>Ride planner</sub></td>
    <td align="center"><img src="docs/screenshots/widget-clock.png" width="200" alt="Clock and weather widget on the home screen"><br><sub>Clock and weather widget</sub></td>
    <td align="center"><img src="docs/screenshots/widgets-forecast.png" width="200" alt="Hours and days widget and Forecast widget"><br><sub>Hours and days, Forecast widgets</sub></td>
    <td></td>
  </tr>
</table>

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/watch-tile.png" width="180" alt="Watch tile: temperature, rain outlook and the next four hours"><br><sub>Watch tile</sub></td>
    <td align="center"><img src="docs/screenshots/watch-now.png" width="180" alt="Watch app: the weather now"><br><sub>Watch app: now</sub></td>
    <td align="center"><img src="docs/screenshots/watch-hours.png" width="180" alt="Watch app: the next hours"><br><sub>Watch app: next hours</sub></td>
    <td align="center"><img src="docs/screenshots/watch-days.png" width="180" alt="Watch app: the next days with Ride tags"><br><sub>Watch app: days</sub></td>
  </tr>
  <tr>
    <td colspan="4" align="center"><img src="docs/screenshots/watch-complications.png" width="330" alt="Weather now, Rain and High and low complications on a watch face"><br><sub>Complications: Weather now, Rain, High and low</sub></td>
  </tr>
</table>

## Contents

- [Features](#features)
- [Watch app (Wear OS)](#watch-app-wear-os)
- [Build](#build)
- [Releases and in-app updates](#releases-and-in-app-updates)
- [Tests](#tests)
- [Generated resources](#generated-resources)
- [Stack](#stack)
- [Attribution](#attribution)
- [License and use](#license-and-use)
- [About me](#about-me)

## Features

### Forecast

- **Best model for the place.** Open-Meteo `best_match` uses the highest-resolution regional model for the location (DWD ICON-D2, Météo-France AROME, UK Met Office UKV and others), then ECMWF IFS for later days. You can also pick ECMWF IFS 9 km, ECMWF AIFS, DWD ICON, Météo-France, UK Met Office or NOAA GFS.
- **Model agreement.** Today's and tomorrow's highs, lows and precipitation from 7 independent models (ECMWF IFS, ECMWF AIFS, ICON, Météo-France, UK Met Office, GFS, MET Norway), with how well they agree on tomorrow's temperature and precipitation.
- **Fallback.** MET Norway Locationforecast serves the full forecast when Open-Meteo is unreachable.
- **Nowcast.** Precipitation in 15-minute steps for the next 3 hours ("Rain starting in about 20 min"), with the expected total in mm or inches.
- **Chance and amount together.** Every chance of precipitation (hourly, daily, details) comes with the expected amount.
- **Today in context.** "3° colder than yesterday · 4° above normal", from yesterday's hours and the 2015 to 2024 average (ERA5, fetched once per place and kept).
- **Dry spell.** The next break of 2 hours or more when rain is about.
- **Precipitation map.** Animated radar for the past 2 hours (RainViewer) over a darkened OpenStreetMap base map. Tap it for a full-screen map with drag and pinch zoom.

### Screens

- Current conditions, a 24-hour curve with sunrise and sunset markers and an *Actual / Feels like* switch.
- 14 days as range bars, with dates and a fuzzy edge where the models disagree. Tap a day for its temperature curve, wind, UV, sunrise and sunset.
- Details: feels like (also in the sun), humidity, wind, UV, air quality, precipitation, rain today, dry spell, riding, pressure, visibility, and a sun and moon card with the sun's path, moonrise and moonset and the moon phase.
- Several locations: swipe between them, make any one the first, remove the ones you no longer need.
- Appearance: animated sky (drifting clouds, rain, snow, fog, lightning, sunbeams, stars and shooting stars), raindrops on the cards, glass, frosted or solid cards, large or compact detail tiles. Hold a tile to hide it.

### Riding

- **Ride tag** (optional): on days with 12 to 26 °C, at most 0.2 mm of rain, no fog and no strong wind. Every other day gets a reason, and today shows the best riding hours.
- **Ride planner**: the weather along a motorcycle route from A to B. The route (Valhalla motorcycle profile with an "avoid motorways" option, OSRM as fallback) is checked every 15 to 40 km at the moment you get there, for every half hour of the next two days. It shows the best times to leave, a map with the route coloured by riding conditions, and a point-by-point timeline.

### Alerts and widgets

- **Rain alerts** (optional): a live countdown to rain or snow starting at the first location and, while it rains, to the moment it stops, with the next 3 hours as a bar. The system ticks the countdown. On Android 16 it also shows as a chip in the status bar.
- **Widgets** (plain RemoteViews, system `TextClock`), in transparent (text shadow), dark or light:
  - *Clock and weather*: large clock (tap opens alarms), current weather, and an hourly strip at larger sizes.
  - *Forecast*: current weather and 4 to 7 days, depending on width.
  - *Now*: temperature and sky, 2×2.
  - *Hours and days*: current weather, the next hours and up to 6 days.

### Android

- Units follow the device region on first run (°F, mph and inches in the US; mph and miles in the UK), all editable in Settings.
- Predictive back gesture, Material You wallpaper colours (Android 12+), themed icon, system widget corners and splash screen (Android 12+).
- Launcher shortcuts: search, plan a ride, and the first saved locations.
- Widget picker previews with the real forecast (Android 15+).
- **Background refresh** with WorkManager every 30 min to 3 h (setting), one request per run. The model comparison and air quality are renewed when the app is opened. Cache first: the last forecast shows instantly.

## Watch app (Wear OS)

For Galaxy Watch4 and later, and other Wear OS 3+ watches. It shows the phone's first location:

- **Complications** for any watch face that takes them: *Weather now* (temperature and sky), *Rain* (counts down to rain starting or stopping when the 15-minute forecast knows the minute, otherwise the hour rain is expected, or "Dry") and *High and low* (today's range, with where the temperature now sits in it).
- **Tile**: the temperature now, rain in the next hours and the four hours ahead.
- **App**: now, the next 12 hours and the next days, with the Ride tag.

The phone sends the forecast through the Wearable Data Layer after every refresh and settings change. When the phone's copy is over two hours old, the watch fetches the forecast itself. The two apps only find each other with the same application id and signing key, so install a debug watch build next to a debug or preview phone build, and a release next to a release.

### Installing on the watch

The watch app is not in a store, so it goes on with adb.

1. On the watch: Settings > About watch > Software information, tap *Software version* 5 times. Then in Settings > Developer options, turn on *ADB debugging* and *Wireless debugging*.
2. In *Wireless debugging*, tap *Pair new device*, then pair from the computer with the address and code the watch shows:

   ```bash
   adb pair <ip>:<pairing port>
   ```

3. Connect with the address under *Wireless debugging* (a different port):

   ```bash
   adb connect <ip>:<port>
   ```

4. Install on the watch only. The watch app has the phone app's id, so with the phone also connected, a plain `installDebug` would replace the phone app with the watch app and remove its home screen widgets:

   ```bash
   ANDROID_SERIAL=<ip>:<port> ./gradlew :wear:installDebug
   ```

To install a release instead, unzip `Rainerr-Watch-1.0.0.zip` from the release and install the APK in it, again naming the watch. A released watch app pairs with the released phone app.

```bash
adb -s <ip>:<port> install Rainerr-Watch-1.0.0.apk
```

The watch app does not update itself: after a release, install the new one the same way.

## Build

Open the project in Android Studio, connect the phone (USB debugging on), select the `app` configuration and press Run.

From the command line:

```bash
./gradlew assembleRelease
```

The APK lands in `app/build/outputs/apk/release/app-release.apk`.

### Release signing

Without configuration, local release builds are signed with the local debug key. To sign with the release key locally, create `keystore.properties` in the project root (git-ignored):

```properties
storeFile=rainerr.jks
storePassword=...
keyAlias=rainerr
keyPassword=...
```

## Releases and in-app updates

Every release has the signed phone APK and the watch app (zipped) on the [Releases](https://github.com/Ihnatov-yuri/rainerr/releases) page. Rainerr checks the latest release on start and once a day in the background, shows an **Update** banner when a newer version exists, downloads the APK and opens the Android installer.

### One-time setup

1. Add the 4 signing secrets in **Settings > Secrets and variables > Actions**: `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`. Every release must be signed with the same key, or Android refuses the update.
Anyone can update without a GitHub account or token.

### Publishing a version

Push a tag, for example for 1.0.0:

```bash
git tag v1.0.0
```

```bash
git push origin v1.0.0
```

Or on GitHub: **Actions > Release > Run workflow**, and enter `1.0.0`.

The workflow (`.github/workflows/release.yml`) runs the unit tests, builds with `-PappVersion=1.0.0` (versionCode `30000`) and publishes `Rainerr-1.0.0.apk` and `Rainerr-Watch-1.0.0.zip`. The watch app is zipped because it has the phone app's id: the phone's updater only takes `Rainerr-<version>.apk`.

## Google Play

Steps in [docs/PLAY.md](docs/PLAY.md). Privacy policy: [docs/PRIVACY.md](docs/PRIVACY.md).

## Tests

```bash
./gradlew testDebugUnitTest        # parser and logic tests
./gradlew recordPaparazziDebug     # re-record UI screenshots in app/src/test/snapshots
./gradlew verifyPaparazziDebug     # compare UI against recorded screenshots
```

## Generated resources

- `tools/gen_weather_icons.py`: weather icon vector drawables (write them to `core/src/main/res/drawable`).
- `tools/gen_widget_layouts.py`: widget layouts (shadowed and plain variants).

## Stack

| Layer | Choice |
|---|---|
| Language | Kotlin 2.4 |
| UI | Jetpack Compose, Material 3 |
| Widgets | AppWidgetProvider + RemoteViews |
| Networking | `HttpURLConnection` + kotlinx.serialization (no extra HTTP library) |
| Storage | DataStore (settings), JSON files (forecast cache) |
| Background | WorkManager |
| Location | Fused Location Provider (coarse) + platform Geocoder |
| Build | AGP 9.5, Gradle 9.9, compileSdk 37, minSdk 26 (watch: 30) |
| Modules | `:app` (phone app, widgets), `:wear` (Wear OS app), `:core` (forecast models, API clients, forecast logic, weather icons; shared by both) |

## Attribution

**Data.** Weather data by [Open-Meteo.com](https://open-meteo.com/) and [MET Norway](https://api.met.no/), licensed under CC BY 4.0. Underlying models: ECMWF, DWD, Météo-France, UK Met Office, NOAA. Radar by [RainViewer](https://www.rainviewer.com/) (personal use). Map tiles and route data © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors. Ride planner routes by [Valhalla](https://valhalla1.openstreetmap.de/) (FOSSGIS), with [OSRM](https://project-osrm.org/) as fallback.

**Icons.** Weather condition icons are the app's own. The motorcycle, swap and other UI icons come from Google Material Symbols (Apache License 2.0); the sunrise and sunset icons from Tabler Icons (MIT License, Copyright (c) 2020-2026 Paweł Kuna).

## License and use

Rainerr is free for **non-commercial use** under the [PolyForm Noncommercial License 1.0.0](LICENSE.md). You may use, study, change and share it for personal and other non-commercial purposes. You may not sell it or use it commercially. The source is public, but this is not an OSI open source license.

The services the app calls have their own terms, which apply to every build, including changed ones:

| Service | Terms |
|---|---|
| [Open-Meteo](https://open-meteo.com/en/terms) | Free API for non-commercial use, under 10,000 calls a day; data under CC BY 4.0 |
| [RainViewer](https://www.rainviewer.com/api.html) | Personal and educational use, with attribution |
| [MET Norway](https://api.met.no/doc/TermsOfService) | Identifying User-Agent and CC BY 4.0 attribution |
| [OpenStreetMap tiles](https://operations.osmfoundation.org/policies/tiles/) | Identifying User-Agent and attribution; no bulk downloading |
| [FOSSGIS routing](https://fossgis.de/arbeitsgruppen/osm-server/nutzungsbedingungen) (Valhalla), [OSRM](https://github.com/Project-OSRM/osrm-backend/wiki/API%20Usage%20Policy) | Fair use, rate limited, may be withdrawn |

If you publish your own build, change the User-Agent in `Http.kt` to your own.

Icons from other projects keep their own licenses (see Attribution).

## Contributions

This is a personal project. Pull requests, issues and requests to collaborate are not accepted.

## About me

Rainerr is made by [Yuri Ihnatov](https://github.com/Ihnatov-yuri).
