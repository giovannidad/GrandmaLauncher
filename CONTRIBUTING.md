# Contributing to GrandmaLauncher

Thanks for helping! GrandmaLauncher exists to make a phone usable for people who find modern
smartphones confusing. Every change should make the launcher **simpler, clearer or faster** for them.

Contributions in English or Italian are both fine (issues, PRs, comments).

## Ways to help

- **Test on real phones** (Samsung, Xiaomi, Motorola, Pixel…) and report what breaks. Default-app
  detection and the notification dot behave differently on different brands.
- **Feedback from real users**: if an elderly relative uses it, tell us what confused them.
- **Translations**: see [Adding a language](#adding-a-language).
- **Code**: bug fixes, performance and accessibility improvements. For new features, please open an
  issue first so we can discuss whether it fits the "no frills" goal.

## Design principles

Read these before proposing UI changes:

1. **Big and readable.** Touch targets ≥ 56 dp (home tiles are much larger), text ≥ 17 sp,
   all text scales with the *Text size* setting (use `ts()` from `ui/Theme.kt`, not raw `sp`).
2. **High contrast.** Every new color must be defined in all three themes in `ui/Theme.kt`.
   Test in **High contrast** with **Extra large** text before opening a PR.
3. **No surprises.** No gestures that are easy to trigger by mistake (long-press, swipes, double taps).
   Anything that calls someone or costs money asks for confirmation.
4. **Few choices.** Configuration lives in Settings, never on the home screen.
5. **Fast and light.** No Google Play Services, no analytics, no new heavy dependencies.
   Work that touches the `PackageManager`, disk or network runs off the main thread.
6. **Private by default.** No data leaves the phone except what is documented in [PRIVACY.md](PRIVACY.md).

## Development setup

Requirements:

- **JDK 17 or newer** (21 recommended)
- **Android SDK** with platform 37 (`compileSdk`) and build tools. Android Studio installs everything,
  or use the command-line tools.
- Point Gradle at the SDK with `local.properties` (`sdk.dir=/path/to/Android/sdk`) or `ANDROID_HOME`.

```bash
./gradlew assembleDebug          # build a debug APK
./gradlew installDebug           # install on a connected device/emulator
./gradlew lintDebug              # Android lint (also runs in CI)
./gradlew assembleRelease        # minified release APK (signed with the debug key if you have no keystore)
```

To try it as the real launcher: install it, then press Home and choose GrandmaLauncher, or open
Settings → *Default launcher* inside the app.

Useful `adb` commands while testing:

```bash
# Grant notification access without going through Settings
adb shell cmd notification allow_listener it.grandmalauncher/it.grandmalauncher.NotificationDotService
# Switch the app language (Android 13+)
adb shell cmd locale set-app-locales it.grandmalauncher --locales it
# Make the emulator receive an SMS (to test the green dot on Messages)
adb emu sms send 3331234567 "Hello"
```

## Project structure

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for details. In short:

```
app/src/main/java/it/grandmalauncher/
├── MainActivity.kt            navigation, confirmation dialogs, haptics
├── Launcher.kt                resolves each button to an app/intent; launches things
├── NotificationDotService.kt  notification listener feeding the green dot
├── data/
│   ├── Settings.kt            settings model + persistence (SharedPreferences/JSON)
│   ├── AppsRepository.kt      installed apps list + icon cache
│   └── Weather.kt             Open-Meteo client, location, cache
├── update/
│   └── Updater.kt             daily self-update from GitHub Releases
└── ui/
    ├── Theme.kt               colors for the 3 themes, text scaling
    ├── Common.kt              shared components (top bar, big text field, dialogs, icons)
    ├── HomeScreen.kt          header (clock, date, battery, weather) + button grid
    ├── AppsScreens.kt         "All apps" list and Search screen
    └── SettingsScreen.kt      all settings
```

## Coding guidelines

- Kotlin + Jetpack Compose, Material 3. Follow the existing style (4 spaces, trailing commas, max ~120 columns).
  An [.editorconfig](.editorconfig) is provided.
- Keep it **dependency-light**. Ask in an issue before adding a library.
- Every user-visible string goes in `res/values/strings.xml` **and** in every translation
  (`values-it`, `values-es`, `values-fr`, `values-de`). If you can't translate, copy the English text
  and say so in the PR, and a translator will fix it.
- New source files start with the license header:
  ```kotlin
  // SPDX-License-Identifier: GPL-3.0-or-later
  // Copyright (C) 2026 GrandmaLauncher contributors
  ```
- Prefer small, focused PRs. Separate refactors from behavior changes.

## Adding a language

1. Create `app/src/main/res/values-XX/strings.xml` (XX = ISO 639-1 code) by copying `values/strings.xml`
   and translating every string. Keep placeholders like `%1$s` and `%1$d` unchanged.
2. Add `<locale android:name="XX" />` to `app/src/main/res/xml/locales_config.xml`.
3. Check that long words fit in the home tiles with **Extra large** text.
4. Open a PR titled `i18n: add <language>`.

## Commits and pull requests

- Commit messages: short imperative summary (`Fix weather refresh after timezone change`),
  optional body explaining *why*. Conventional prefixes (`fix:`, `feat:`, `i18n:`, `docs:`) are welcome but not required.
- Before opening a PR:
  - [ ] `./gradlew assembleRelease lintRelease` passes
  - [ ] tested on a device or emulator, in at least Light and High contrast themes with Extra large text
  - [ ] strings added in all languages
  - [ ] screenshots attached for UI changes
- CI builds the app and runs lint on every PR.

## Releases (maintainers)

1. Update `versionCode` / `versionName` in `app/build.gradle.kts` and add an entry to [CHANGELOG.md](CHANGELOG.md).
2. Commit, then tag: `git tag v1.2.0 && git push origin v1.2.0`.
3. The **Release** workflow builds the signed APK and attaches it to a GitHub release, if the signing
   secrets are configured (`GRANDMA_KEYSTORE_BASE64`, `GRANDMA_STORE_PASSWORD`, `GRANDMA_KEY_ALIAS`,
   `GRANDMA_KEY_PASSWORD`). Otherwise build locally with `keystore.properties` and upload with
   `gh release create`.

The in-app updater downloads the first `.apk` asset of the latest release, so attach exactly one APK.
Tags must be `vX.Y.Z` and match `versionName`.

All releases must be signed with the **same key**, or users can't update without uninstalling.
Never commit the keystore or its passwords.

## License

By contributing you agree that your contributions are licensed under the
[GNU GPL v3.0 or later](LICENSE), the same license as the project.
