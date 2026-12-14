# Changelog

All notable changes to this project are documented here.
The format follows [Keep a Changelog](https://keepachangelog.com/) and the project uses [Semantic Versioning](https://semver.org/).

## [1.1.1] - 2026-12-14

### Fixed
- **Crash at startup on Android 14+** (missing `ACCESS_NETWORK_STATE` permission for the daily update job).
  Version 1.1.0 cannot update itself on those phones: install 1.1.1 by hand; settings are kept.
- On narrow or low-resolution screens the clock wrapped onto a second line. The header now scales with the
  screen size and every item stays on one line.
- Long button labels were truncated on narrow screens with very large fonts.

## [1.1.0] - 2026-12-08

First public release.

### Added
- Weather in the header: icon, current temperature, today's low and high (Open-Meteo, current location or a chosen city).
- Settings button is now the last tile of the grid; when the number of tiles is odd, the last one spans the full width.
- Release signing configuration, CI and release workflows, contributor documentation.
- Automatic updates: once a day the app checks GitHub Releases, downloads and verifies the new APK (same signing key)
  and installs it, silently when Android allows it. Settings are preserved.
- App version shown in Settings, with a "Check now" button.
- GPL-3.0-or-later license.

### Changed
- Performance: app icons load lazily with a memory-bounded cache; button resolution runs off the main thread
  and only redraws when something changed; clock and battery receivers are paused while the launcher is hidden;
  search uses precomputed keys and debounced contact queries; baseline profiles are installed for sideloaded APKs.

### Removed
- Settings gear in the header (replaced by the weather).

## [1.0.0] - 2026-12-08

### Added
- Initial version: header with time, full date and battery; big two-column buttons (Phone, WhatsApp, Search,
  Messages, Internet, Photos, Camera, All apps, SOS); custom app and contact buttons; green notification dot;
  search for Google, contacts and apps; Light, Dark and High contrast themes; three text sizes;
  vibration and confirmations; English, Italian, Spanish, French and German.

[1.1.1]: https://github.com/giovannidad/GrandmaLauncher/releases/tag/v1.1.1
[1.1.0]: https://github.com/giovannidad/GrandmaLauncher/releases/tag/v1.1.0
