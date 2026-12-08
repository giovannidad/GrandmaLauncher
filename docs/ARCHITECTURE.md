# Architecture

GrandmaLauncher is a single-activity Jetpack Compose app with no external dependencies beyond AndroidX.
State lives in a few small repositories exposing `StateFlow`s; the UI collects them with
`collectAsStateWithLifecycle()`, so nothing is updated while the launcher is in the background.

```
                ┌───────────────────────────── MainActivity ─────────────────────────────┐
                │  screen state (HOME / ALL_APPS / SEARCH / SETTINGS / PICK_APP)         │
                │  confirmation dialog, haptics, Home-button handling (onNewIntent)      │
                └──────┬──────────────┬──────────────┬───────────────┬───────────────────┘
                       │              │              │               │
              SettingsRepository  AppsRepository  WeatherRepository  NotificationDotService
              (SharedPreferences) (LauncherApps +  (Open-Meteo +      (NotificationListener →
                                   IconCache)       location, cache)   Set<packageName>)
                       │              │
                       └──── Launcher.resolveAll() ────► List<ResolvedTile> ──► HomeScreen
```

## Main pieces

### `data/Settings.kt`
`LauncherSettings` is an immutable data class: the ordered list of `Tile`s (default kinds + user-added
apps and contacts), theme, text size, behavior flags, SOS number and weather location. It is stored as
JSON in `SharedPreferences`. Unknown or missing default tiles are appended on load, so new versions can add
default buttons without breaking saved settings.

### `data/AppsRepository.kt`
Lists launchable activities via `LauncherApps` (the official launcher API) on a background thread and
reloads, debounced, when packages are installed, updated or removed. `AppInfo` holds the label and a
precomputed `searchKey` (lowercase, accents removed) but **not** the icon.

Icons are loaded lazily by `IconCache`: an `LruCache` capped at 1/8 of the app's heap. Only visible icons
are decoded, and the home-screen icons are preloaded during tile resolution so the home screen appears
complete.

### `Launcher.kt`
Turns each `Tile` into a `ResolvedTile` (label, icon source, the packages whose notifications light the dot,
and a `Target` describing what a tap does). Default buttons follow the phone's current defaults:

| Button    | How the app is found |
|-----------|----------------------|
| Phone     | `TelecomManager.defaultDialerPackage`, opens `ACTION_DIAL` |
| WhatsApp  | `com.whatsapp` or `com.whatsapp.w4b` installed |
| Messages  | `Telephony.Sms.getDefaultSmsPackage()` |
| Internet  | default handler for `https://` |
| Photos    | Google Photos if installed, otherwise the default gallery |
| Camera    | `MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA` |

Resolution queries the `PackageManager`, so it runs on `Dispatchers.IO` (see `MainActivity`), on every
return to the home screen (defaults may have changed). Results are compared with the previous ones and the
UI only recomposes if something actually changed (`Target.LaunchIntent` implements equality on the intent URI).

### `NotificationDotService.kt`
A `NotificationListenerService` that publishes the set of packages with clearable, non-ongoing
notifications. It works only after the user grants *Notification access*.

### `data/Weather.kt`
Fetches current temperature, weather code and daily min/max from Open-Meteo (`HttpURLConnection` + `org.json`,
no extra libraries). Coordinates come from a city chosen in Settings (geocoded via Open-Meteo) or from the
coarse device location (`LocationManager`, last known fix or a single current fix). Coordinates are rounded
to two decimals. Results are cached for 30 minutes and persisted so the header shows the weather at startup.
WMO weather codes map to the vector icons in `res/drawable/weather_*.xml`.

### `update/Updater.kt`
Daily self-update from GitHub Releases, no extra libraries:
1. `UpdateJobService` (JobScheduler, periodic 24 h, network required, persisted across reboots) calls `Updater.check()`.
2. It reads `releases/latest` of `Updater.REPO`, compares the tag with the installed `versionName` and downloads the `.apk` asset.
3. The APK is **verified** before installing: same package name, higher `versionCode`, same signing certificate.
4. It is installed with `PackageInstaller`. On Android 12+ `USER_ACTION_NOT_REQUIRED` makes the update silent once
   GrandmaLauncher is the installer of record (i.e. after the first self-update). Otherwise Android asks for confirmation:
   if the launcher is visible the system dialog opens immediately, otherwise the home screen shows a big prompt.

Updating an app keeps its data, so user settings are preserved. Users must allow *Install unknown apps* for
GrandmaLauncher once (Settings → Updates).

### UI (`ui/`)
- `Theme.kt`: `LauncherColors` for Light / Dark / High contrast, `LocalTextScale`, and `ts()` / `tsCapped()`
  helpers that scale text with the user's choice. Line height is proportional (`1.22.em`) so large text never overlaps.
- `HomeScreen.kt`: header (clock, date, battery, weather) and a 2-column `LazyVerticalGrid`. The Settings tile
  is always last; if the total is odd, the last tile spans both columns. Clock and battery broadcast receivers
  are registered only between `onStart` and `onStop`.
- `AppsScreens.kt`: "All apps" and Search (Google, contacts with a 200 ms debounce, apps).
- `SettingsScreen.kt`: tiles editor (toggle, reorder, remove), add app/contact, SOS, weather, appearance, system shortcuts.

## Performance notes

- No work on the main thread that touches `PackageManager`, disk or network.
- Icons: lazy + bounded memory; contact photos cached in a small `LruCache`.
- `profileinstaller` installs Compose's baseline profiles even for sideloaded APKs.
- R8 minification and resource shrinking are enabled for release builds (APK about 1.5 MB).
- State objects are immutable data classes, so Compose can skip unchanged tiles.

## Permissions

| Permission | Why |
|------------|-----|
| `QUERY_ALL_PACKAGES` | A launcher must see every installed app (APK distributed outside the Play Store). |
| `CALL_PHONE` | Direct calls from contact buttons and SOS (otherwise the dialer opens prefilled). |
| `READ_CONTACTS` | Contact search. |
| `ACCESS_COARSE_LOCATION` | Weather for the current location (optional; a city can be typed instead). |
| `INTERNET` | Weather only. |
| `VIBRATE` | Touch feedback. |
| `REQUEST_INSTALL_PACKAGES` | Install updates downloaded from GitHub Releases. |
| `RECEIVE_BOOT_COMPLETED` | Keep the daily update check scheduled after a reboot. |
| Notification listener | Green dot. Granted manually by the user. |
