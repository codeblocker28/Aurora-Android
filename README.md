<p align="center"><img src="branding/aurora-banner.png" alt="aurora — Music. Uncompromised." width="100%"></p>

# aurora

**Music. Uncompromised.** Aurora is an offline-first Android music player for local libraries, with a dark Jetpack Compose interface and a truthful Signal Path view that distinguishes observed information from unverified hardware behavior.

[![Android debug build](https://github.com/codeblocker28/Aurora-Android/actions/workflows/android-build.yml/badge.svg?branch=main)](https://github.com/codeblocker28/Aurora-Android/actions/workflows/android-build.yml) ![Android 10+](https://img.shields.io/badge/Android-10%2B-3DDC84) ![Version](https://img.shields.io/badge/version-0.4.0-64E6C3)

**Status:** `v0.4.0` on `main`. Aurora's original source is licensed under Apache License 2.0; third-party components retain their own licenses.

## Features

- Migrated dark Jetpack Compose UI (`Library`, `Now Playing`, `Queue`, `Playlists`, detail views, search, and modal action sheets) with `48dp` minimum touch targets.
- Browse and search local music, albums, artists, and selected Storage Access Framework folders; open external audio through Android's `content://` URI picker.
- Editable playback queue, local playlists, favorites, and listening history stored on the device.
- Background playback through Android `MediaSessionService` and audio-focus handling, including route-loss pause behavior.
- **Audio Output Switching (`MediaRouter2`):** Filters `AudioManager` endpoints to media-capable playback sinks (Speaker, Bluetooth A2DP/BLE, Wired, USB) and supports `MediaRouter2` route switching (API 30+) plus Android's system output switcher dialog.
- **Audio Signal Path:** Shows source format, active playback engine, and observed endpoint metadata. Bit-perfect output is **not** claimed without bypassing Android's system mixer and verifying hardware output.

| Library | Now Playing | Queue | Signal Path |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/Screenshot_20261206-181220.png" alt="Library" width="200"> | <img src="docs/screenshots/Screenshot_20261206-181230.png" alt="Now Playing" width="200"> | <img src="docs/screenshots/Screenshot_20261206-181237.png" alt="Queue" width="200"> | <img src="docs/screenshots/Screenshot_20261206-181247.png" alt="Signal Path" width="200"> |

## Audio paths

Native FLAC playback (`libFLAC 1.4.3 + AudioTrack`) is **enabled by default** in both debug and release builds for eligible 16-bit and packed 24-bit mono/stereo FLAC files, with a **Settings → Native FLAC Playback** toggle to route all playback through `Media3 ExoPlayer` anytime. Non-FLAC formats (MP3, AAC, OGG, etc.) and ineligible streams fall back automatically to `Media3 ExoPlayer`. Diagnostics screens remain gated behind `BuildConfig.DEBUG`, and USB preferred mixer acquisition is permanently disabled.

```text
Native FLAC (default): local FLAC → libFLAC 1.4.3 → PCM → Android AudioTrack → Android audio system → output
Standard / fallback:   other formats or toggle off → Media3 ExoPlayer → Android audio system → output
```

An `AudioTrack` configuration or advertised device capability does not establish the DAC's physical output rate or bit-perfect playback. Android's mixer and Bluetooth transport may process audio; negotiated Bluetooth codec information is not verified through this path, and there is no custom direct USB driver.

## Installation and build

Prebuilt APKs are available on [GitHub Releases](https://github.com/codeblocker28/Aurora-Android/releases), alongside debug builds on [GitHub Actions](https://github.com/codeblocker28/Aurora-Android/actions/workflows/android-build.yml). APKs signed by different keys cannot update each other; uninstalling can remove local playlists and favorites.

Build cleanly from a fresh clone with JDK 17, Android SDK 35, NDK 27.0.12077973, and CMake 3.22.1 (`keystore.properties` is **optional**):

```sh
./gradlew --no-daemon testDebugUnitTest assembleDebug lintDebug
./gradlew --no-daemon assembleRelease lintVitalRelease
cmake -S tests/native -B build/native-validation
cmake --build build/native-validation --parallel
ctest --test-dir build/native-validation --output-on-failure
```

- **Debug APK:** `./gradlew assembleDebug` works out of the box (`app/build/outputs/apk/debug/app-debug.apk`). Optional CI persistent debug signing uses `AURORA_SIGNING_STORE_FILE`, `AURORA_SIGNING_STORE_PASSWORD`, `AURORA_SIGNING_KEY_ALIAS`, and `AURORA_SIGNING_KEY_PASSWORD`.
- **Release APK:** Without `keystore.properties`, `./gradlew assembleRelease` builds `app/build/outputs/apk/release/app-release-unsigned.apk`. To produce a signed `app-release.apk` locally, create an untracked `keystore.properties` in the repo root with `storeFile`, `storePassword`, `keyAlias`, and `keyPassword`.
- On Windows, set `JAVA_HOME` and `ANDROID_HOME` (or `sdk.dir` in `local.properties`) and run `.\gradlew.bat` from PowerShell. The app ID is `dev.aurora.player`, min SDK 29, target SDK 35.

## Validation and limitations

- Unit test suite (`./gradlew testDebugUnitTest`): `138/138` passing.
- Physical hardware checks executed on **CMF Phone 2 Pro**, **Realme Buds Air 7**, and **JCALLY JM7 USB DAC** (`MediaRouter2` switching, media-only endpoint filtering, and release-signed APK playback). See [docs/DEVICE_TEST_MATRIX.md](docs/DEVICE_TEST_MATRIX.md) for `v0.4.0` hardware validation and [RELEASE_REPORT_figma_ui_migration.md](RELEASE_REPORT_figma_ui_migration.md) for the `0.3.0-rc.1` UI migration report.
- USB preferred mixer is disabled pending a reliable cleanup implementation; ordinary Android routing remains in use.
- Queue editing is disabled while shuffle is on.
- `Pure` audio profile remains disabled/unavailable until it has a distinct verified processing path.
- Build-time plugin advisories and third-party notice reviews are documented in [docs/BUILD_TOOL_ADVISORIES.md](docs/BUILD_TOOL_ADVISORIES.md) and [docs/SECURITY_AUDIT.md](docs/SECURITY_AUDIT.md).

## Technology and structure

Kotlin, Jetpack Compose, Android Media3, Room, Coil, and JNI/C++ with vendored `libFLAC 1.4.3`. Production code is under `app/src/main/`; host decoder tests are under `tests/native/`; documentation is under `docs/`.

## Privacy, security and contributions

Aurora reads local content and stores library and listening information on device. The merged release manifest does not declare `INTERNET` permission; Android backup is enabled and excludes `lifecycle_diagnostics.xml`. Diagnostic reports are copied only on user action and may contain device and playback details. See [SECURITY.md](SECURITY.md), [docs/SECURITY_AUDIT.md](docs/SECURITY_AUDIT.md), and [CONTRIBUTING.md](CONTRIBUTING.md).

## Credits and licenses

A personal project by **codeblocker28**. Built for the love of music, the pursuit of fidelity, and the freedom to listen without distractions.

See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). Aurora's original source is licensed under the [Apache License 2.0](LICENSE); third-party software retains its own terms.
