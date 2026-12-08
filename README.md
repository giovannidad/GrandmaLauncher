# GrandmaLauncher

**A simple, large-print Android home screen for elderly people and anyone who wants a launcher with no frills.**

[🇮🇹 Leggi in italiano](README.it.md)

[![CI](https://github.com/giovannidad/GrandmaLauncher/actions/workflows/ci.yml/badge.svg)](https://github.com/giovannidad/GrandmaLauncher/actions/workflows/ci.yml)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)
[![Latest release](https://img.shields.io/github/v/release/giovannidad/GrandmaLauncher)](https://github.com/giovannidad/GrandmaLauncher/releases/latest)

GrandmaLauncher replaces the Android home screen with a few big buttons (two per row), large text and
a header that answers the everyday questions at a glance: *what time is it, what day is it, how much
battery is left, what's the weather like?*

## Features

- **Header**: time (24h), full date ("Tuesday 8 December 2026"), battery level with charging indicator
  (red when low), and the **weather** for the current location: icon, current temperature, today's low and high.
- **Big buttons, two per row**: Phone, WhatsApp, Search, Messages, Internet, Photos, Camera, All apps, SOS.
  Each default button can be turned on or off. They open the phone's *default* apps, and a button whose
  app is not installed is hidden automatically.
- If the number of buttons is odd, **the last one spans the full width**. The **Settings** button is always last.
- **Add your own buttons**: any installed app, or a **contact** (with photo) that is called with one tap.
- **Green dot** on a button when that app has unread notifications.
- **Search**: one field for Google, contacts (call / open) and apps.
- **All apps**: a large vertical list with search (case- and accent-insensitive).
- **SOS button**: calls a preset number, always after confirmation.
- **Themes** designed for low vision: Light, Dark, High contrast (yellow on black).
  **Text size**: Normal, Large, Extra large.
- Vibration on touch, optional confirmation before opening apps (calls always ask).
- **Languages**: English, Italian, Spanish, French, German.
- **Automatic updates** once a day from this repository's releases (settings are preserved). The version is shown in Settings.
- Lightweight: no Google Play Services, no trackers, no ads, about 1.5 MB.

## Download

Get the latest APK from the [**Releases**](https://github.com/giovannidad/GrandmaLauncher/releases/latest) page.

1. Download `GrandmaLauncher-x.y.z.apk` on the phone and open it (allow *install unknown apps* when asked).
2. Open GrandmaLauncher → **Settings** (last button) → **Default launcher**.
3. In Settings also enable:
   - **Notification access**: needed for the green dot;
   - **Call permission**: direct calls to contacts and SOS;
   - **Weather → Use current location**, or type a city;
   - **Updates → Allow installing updates**, so the launcher can update itself.
4. To enlarge text in *other* apps too: Settings → **Text size in all apps**.

Requires Android 8.0 (API 26) or newer.

## Privacy

GrandmaLauncher has no analytics and no accounts. Network traffic is limited to the weather request to
[Open-Meteo](https://open-meteo.com/), which receives coordinates rounded to about 1 km or the city you type, and to
the daily update check on GitHub. See [PRIVACY.md](PRIVACY.md).

## Building

```bash
git clone https://github.com/giovannidad/GrandmaLauncher.git
cd GrandmaLauncher
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
```

You need JDK 17+ and the Android SDK (`local.properties` with `sdk.dir=...`, or `ANDROID_HOME`).
See [CONTRIBUTING.md](CONTRIBUTING.md) for details and [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for how the code is organized.

## Contributing

Contributions are very welcome, especially **translations**, **accessibility feedback** from real elderly
users, and testing on different phones (Samsung, Xiaomi, Motorola…). Start with
[CONTRIBUTING.md](CONTRIBUTING.md) and please follow the [Code of Conduct](CODE_OF_CONDUCT.md).

## License

GrandmaLauncher is free software: you can redistribute it and/or modify it under the terms of the
**GNU General Public License v3.0 or later**. See [LICENSE](LICENSE).

Weather data by [Open-Meteo.com](https://open-meteo.com/) (CC BY 4.0).
