# Roam

A clean mock location app for Android: pick a point, walk a route or steer a floating joystick.
Kotlin, Jetpack Compose, Material 3 with dynamic colour. No ads, accounts, analytics, crash
reporting, billing or proprietary libraries. GPL-3.0.

| Map and route | Running a loop | Joystick overlay | Setup |
|---|---|---|---|
| ![](fastlane/metadata/android/en-US/images/phoneScreenshots/1_map_route.png) | ![](fastlane/metadata/android/en-US/images/phoneScreenshots/2_route_running.png) | ![](fastlane/metadata/android/en-US/images/phoneScreenshots/3_joystick.png) | ![](fastlane/metadata/android/en-US/images/phoneScreenshots/4_onboarding.png) |

## Install

Add the PetalNet F-Droid repo (`https://fdroid.petalcat.dev/repo`) to F-Droid, Droid-ify or Neo Store
and install **Roam**. Updates arrive the same way. Signed APKs are also attached to each
[GitHub release](https://github.com/PetalNet/roam/releases); the signing certificate's SHA-256 is
`e9d6c0eefad65f1263035b13140d482de627421ef69f7cce32a13a5da80d42fa`.

On first launch Roam walks you through turning on Developer options and choosing Roam under
**Developer options → Select mock location app**.

## Features

- Map: OpenStreetMap tiles through osmdroid. Tap to pick a point.
- Search with OpenStreetMap Nominatim. Paste coordinates or map links (`41.88, -87.63`, `geo:` URIs,
  `41.88° N, 87.63° W`, Google Maps `@lat,lon` and `q=` links, openstreetmap.org links), or share them to Roam.
- Saved places, saved routes, and the 25 most recent points.
- Floating joystick over other apps, with a dead zone and linear throttle; drag the grip to move it.
- Routes: tap waypoints or import GPX (track, else route, else waypoints). Speed presets (walk 5,
  run 10, bike 18, car 50 km/h) plus finer steps. Run once, in a loop, or back and forth.
- Foreground service with **Stop** and **Joystick** in its notification.
- Automation: a Tasker/Locale plugin and plain broadcast intents (below).

### How it mocks

Roam registers LocationManager test providers for **GPS**, **network** and, on Android 12+, the
platform **fused** provider, removing stale registrations first, and pushes a fix every second
(every 250 ms while the joystick is up). Google Play services' fused provider takes the GPS provider's
fixes, so apps using `FusedLocationProviderClient` see the mock too: on an Android 16 emulator with
Play services, a test app's `requestLocationUpdates` received Roam's position. Roam does not link Play
services. The original app also called `FusedLocationProviderClient.setMockMode`, which needs the
proprietary `play-services-location` library and would keep Roam out of F-Droid.

Fixes are flagged as mock, as Android intends. Roam doesn't hide that flag.

### Network use

Only `tile.openstreetmap.org` (map tiles, cached on the device) and `nominatim.openstreetmap.org` (searches
you submit). Both requests send the User-Agent `Roam/<version> (dev.petalnet.roam; personal fake-GPS app)`,
as the OSM tile and Nominatim policies require.

## Automation

### Broadcast intents

Send these broadcasts to package `dev.petalnet.roam`. The receiver is guarded by the permission
`dev.petalnet.roam.permission.CONTROL` (protection level `dangerous`): the sending app must declare
`<uses-permission android:name="dev.petalnet.roam.permission.CONTROL"/>` and the user must grant it,
for example with `adb shell pm grant <sender package> dev.petalnet.roam.permission.CONTROL`.
Broadcasts from apps without it, including `adb shell am broadcast`, are dropped by Android. Automation
apps that don't declare it, such as Tasker's Send Intent, should use the plugin below instead.
Ordered broadcasts get `RESULT_OK`, or `RESULT_CANCELED` with the error text as result data.

| Action | Extras | Effect |
|---|---|---|
| `dev.petalnet.roam.action.SET_LOCATION` | `lat`, `lon` (double, float, int or string) | Hold that point |
| `dev.petalnet.roam.action.SET_LOCATION` | `place` (string) | Hold a saved place, matched by name ignoring case |
| `dev.petalnet.roam.action.START_ROUTE` | `route` (string) | Start a saved route with its speed and mode |
| `dev.petalnet.roam.action.JOYSTICK_START` | none | Show the joystick, starting from the current or last point |
| `dev.petalnet.roam.action.JOYSTICK_STOP` | none | Hide the joystick and keep holding the point |
| `dev.petalnet.roam.action.STOP` | none | Stop mocking and remove the test providers |

If both coordinates and `place` are given, the coordinates win. Giving only one of `lat`/`lon` is an
error. From a permitted app:

```kotlin
sendBroadcast(Intent("dev.petalnet.roam.action.SET_LOCATION").setPackage("dev.petalnet.roam")
    .putExtra("lat", 48.8584).putExtra("lon", 2.2945))
```

Android 12+ blocks starting a foreground service from the background, so the first command that
starts Roam from automation needs Roam's battery usage set to **Unrestricted** (the optional setup step).

### Tasker and Locale

- **Action plugin "Roam"**: set a location (lat/lon, Tasker variables allowed, e.g. `%LAT`), set a
  saved place, start a saved route, start or stop the joystick, stop mocking. Tasker substitutes
  variables in every field when the action runs. On failure the action fails and sets `%errmsg`.
- **State plugin "Roam is mocking"**: true while Roam is feeding a location. Roam asks Tasker to
  re-check it whenever mocking starts or stops. Tasks entered from it get:

| Variable | Contents |
|---|---|
| `%roam_lat`, `%roam_lon` | Mocked position, decimal degrees |
| `%roam_mode` | `point`, `route` or `joystick` |
| `%roam_speed` | Metres per second |
| `%roam_bearing` | Degrees clockwise from north |
| `%roam_route` | Name of the running saved route, or empty |

The plugin implements the Locale API (`com.twofortyfouram.locale`) and Tasker's variable extensions
directly; it does not bundle a plugin library. `AutomationTest` covers the intent and bundle parsing.

## Audit: open-source alternatives (December 2026)

Each app's source was read at the commit listed; no APKs were run. Also tracked in issue #1.

| App | License | Last update | Set point | Search | Coord paste | Joystick overlay | Routes | Loop / reverse | Saved places / routes | Speed | GPX import | Service + Stop | Map / tiles | Trackers / network |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| **Fake GPS Location Spoofer** (Hope Factory, reference) | Proprietary | 2026-11-24 (131.0) | Yes | Google Places | ? | Yes (Pro) | Yes (Pro) | Loop | Routes (Pro) | ? | ? | Yes | Mapbox | AdMob, Crashlytics, Mapbox, subscription |
| [GeoJoystick](https://github.com/Kamui2040/K2040-GeoJoystick) @01c7cec | GPL-3.0-only | 2026-09-04 (0.1.5) | Yes | System Geocoder | Yes, plus Google/Apple links | Yes | No | No | 5 favourite slots | Walk / run / bike / custom | No | Yes (Stop, Pause) | WebView, OSM tiles | None; no Gradle dependencies |
| [GPS Locator](https://github.com/0xfnzero/gps-locator) @e54c052 | MIT | 2026-11-23 (2.2.0) | Yes | Nominatim, offline regions | Typed | No (in-app pad) | Yes, waypoint stops | Loop | Favourites, groups, history, routes | 1–160 km/h | GPX and KML in/out | Yes | osmdroid, OSM | Nominatim, OSM; optional self-hosted sync; dormant Pro/Enterprise tiers |
| [FakeTraveler](https://github.com/mcastillof/FakeTraveler) @ff7ddfd | GPL-3.0+ | 2026-05-14 (2.3.2) | Long-press | Nominatim | Yes, `geo:` | No | Linear drift only | No | No | Derived | No | **No** (bound service, 10 s default) | Leaflet WebView, chosen provider | Nominatim, tiles |
| [Fake GPS Joystick](https://github.com/shortcuts/locationjoystick) (com.locationjoystick.app) @92d413b | MIT | 2026-12-04 (1.4.1) | Yes | Nominatim, Photon | Yes, floating paste widget | Yes | Draw, record, OSRM | One-way, return, loop, loop-reverse | Favourites, recents, routes, QR backup | Walk / run / bike / drive | GPX in/out | Yes | MapLibre; OSM, Amap, Sentinel-2 | No analytics, but ~9 endpoints (OSRM, open-meteo, GitHub update check…), LAN sync, local HTTP API; Pokémon GO cooldowns, accessibility auto-tap, APK self-cloning |
| [GPS Setter](https://github.com/jqssun/android-gps-setter) @0577d8e | GPL-3.0-only | 2025-03-05 (0.0.6) | Yes | System Geocoder | Via search | Yes | No | No | Favourites | Joystick strength | No | **No** (Xposed) | MapLibre with Mapbox styles (hard-coded token) | Mapbox, GitHub update check; **root/Xposed, hides the mock flag** |

**Verdict.** No existing app fits "clean, no nonsense" as is. Fake GPS Joystick has every feature but
also game tooling, an accessibility service, an APK cloner and many network endpoints; forking it would
mostly be deletion. GeoJoystick is the cleanest but has no routes, saved routes or GPX. FakeTraveler is
too minimal and has no foreground service. GPS Setter needs root and hides the mock flag.

### What Roam takes, and what it leaves out

| Feature | In Roam? | Reason |
|---|---|---|
| Set point, search, coordinate and map-link paste, `geo:` links | Yes | In every app; the core job |
| Joystick overlay | Yes | Reference app (Pro), GeoJoystick, Fake GPS Joystick |
| Routes with speed presets and custom speed | Yes | Reference app, GPS Locator, Fake GPS Joystick |
| Loop and back-and-forth | Yes | Reference app loops; Fake GPS Joystick has loop-reverse |
| Saved places, saved routes, recent points | Yes | Reference app, GPS Locator, Fake GPS Joystick |
| GPX import | Yes | GPS Locator, Fake GPS Joystick; parsed with DTDs refused |
| GPS + network + platform fused test providers | Yes | Fake GPS Joystick, FakeTraveler; a GPS-only mock leaks the real position |
| Foreground service with Stop | Yes | Reference app and most others |
| Tasker / broadcast automation | Yes | Requested; GPS Locator and Fake GPS Joystick have ADB receivers |
| Play services `setMockMode` | No | Proprietary library; the platform fused provider covers Play-services apps (verified) |
| GPX/KML export, KML import | No | Roam's routes are a few tapped points; export can follow if needed |
| Waypoint stop timers, replay multipliers | No | Niche; speed presets cover the common case |
| OSRM road-following | No | Another third-party service; GPX import covers real paths |
| Offline region packs, Photon, other tile sources | No | Extra network services and data licences for little gain |
| LAN group sync, local HTTP control API, cloud sync | No | Network surface; Tasker and broadcasts cover automation |
| Update checker | No | F-Droid handles updates |
| Game cooldown timers, accessibility auto-tap, screen reading | No | Game-specific |
| Mock-flag hiding, root, Xposed, GNSS listener suppression | No | Out of scope by design |
| APK self-renaming "privacy mode" | No | Gimmick |
| Location jitter / "realism" | No | Gimmick |
| Ads, analytics, crash reporting, accounts, subscriptions | No | The point of Roam |

## Build

JDK 17 or 21 and the Android SDK (platform `android-37.2`).

```sh
./gradlew testDebugUnitTest      # route, joystick, parsing and automation tests
./gradlew assembleRelease        # unsigned, reproducible release APK
```

Release and delivery steps are in [tool/fdroid/README.md](tool/fdroid/README.md).

## Credits

Roam contains no code copied from the apps above. Ideas it borrows, with thanks:
registering GPS, network and fused test providers and clearing stale ones first, and loop-reverse
routes (Fake GPS Joystick, MIT); speed presets and an honest stance on the mock flag (GeoJoystick,
GPL-3.0); refusing DTDs when parsing GPX (GPS Locator, MIT). The Tasker extension keys come from
João Dias's public plugin protocol documentation. Maps use [osmdroid](https://github.com/osmdroid/osmdroid)
(Apache-2.0) and data © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright) (ODbL).

## License

GPL-3.0-only. See [LICENSE](LICENSE).
