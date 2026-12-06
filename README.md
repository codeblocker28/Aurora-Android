<p align="center"><img src="branding/aurora-banner.png" alt="aurora — Music. Uncompromised." width="100%"></p>

# aurora

**Music. Uncompromised.** Aurora is an offline-first Android music player for local libraries, with a dark Compose interface and a signal-path view that distinguishes observed information from unverified hardware behavior.

[![Android debug build](https://github.com/codeblocker28/Aurora-Android/actions/workflows/android-build.yml/badge.svg?branch=main)](https://github.com/codeblocker28/Aurora-Android/actions/workflows/android-build.yml) ![Android 10+](https://img.shields.io/badge/Android-10%2B-3DDC84) ![Version](https://img.shields.io/badge/version-0.3.0--rc.1-6FA8FF)

**Status:** release-candidate preparation on `main`. This is not a signed production release. The [security audit](docs/SECURITY_AUDIT.md) records outstanding public-release blockers. Aurora's original source is licensed under Apache License 2.0; third-party components retain their own licenses.

## Features

- Browse and search local music, albums, artists and selected Storage Access Framework folders; open external audio through Android's content URI picker.
- Library, Now Playing, mini-player and editable queue; shuffle and repeat are supported through the MediaSession timeline.
- Local playlists, favorites and listening history, stored on the device.
- Background playback through Android MediaSession and audio-focus handling, including route-loss pause behavior.
- Audio Signal Path showing available and, where observable, active routes and configured audio formats. Android system and hardware processing can remain unknown.

Supported formats depend on Android and Media3. The experimental debug native path supports 16-bit and packed 24-bit mono/stereo FLAC when the output configuration supports it. Other formats use Media3 ExoPlayer and Android's available decoders. Native playback and diagnostics are **debug-only**; release builds default to Media3. USB preferred mixer acquisition is disabled in every build.

## Audio paths

```text
Debug native FLAC: local FLAC → libFLAC 1.4.3 → PCM → Android AudioTrack → Android audio system → output
Standard:          supported local audio → Media3 ExoPlayer → Android audio system → output
```

The native path requests source-compatible sample rate and preserves 16-bit or packed 24-bit PCM; unsupported configurations can fall back safely to Media3. Signal Path distinguishes source precision, requested and initialized AudioTrack formats and the observed route where available. An AudioTrack configuration or advertised device capability does not establish the DAC's physical output rate or bit-perfect playback. Android's mixer and Bluetooth transport may process audio; Bluetooth codec information is not always available. There is no custom direct USB driver.

## Installation and build

Successful debug builds are downloadable from [GitHub Actions](https://github.com/codeblocker28/Aurora-Android/actions/workflows/android-build.yml). CI uses an ephemeral debug signing key unless persistent development signing secrets are configured. APKs signed by different keys cannot update each other; uninstalling can remove local playlists and favorites. Back up app data before uninstalling. A production release requires an owner-controlled persistent release key; unsigned release outputs are not installable releases.

Build with JDK 17, Android SDK 35, NDK 27.0.12077973 and CMake 3.22.1:

```sh
./gradlew --no-daemon testDebugUnitTest assembleDebug assembleDebugAndroidTest lintDebug
./gradlew --no-daemon assembleRelease lintRelease
cmake -S tests/native -B build/native-validation
cmake --build build/native-validation --parallel
ctest --test-dir build/native-validation --output-on-failure
```

On Windows, install the same toolchain, set `JAVA_HOME` and `ANDROID_HOME`, then run `./gradlew.bat` commands from PowerShell (use `\`-style paths where needed). Host-native validation additionally requires CMake, a C/C++ compiler, Python 3 and FFmpeg.

The release output is unsigned unless an owner configures release signing. [Development signing details](docs/DEBUG_SIGNING.md) explain the current CI setup. The app ID is `dev.aurora.player`, min SDK 29, target SDK 35.

## Validation and limitations

The owner reported 10/10 physical stabilization checks before this publication snapshot; individual steps were not supplied for independent verification. See [device observations](docs/DEVICE_TEST_MATRIX.md). Instrumentation APK compilation is not instrumentation execution. This environment has no attached Android device. No frame-rate, startup-time or hardware bit-perfect measurement is claimed.

- USB preferred mixer is unavailable pending a reliable cleanup implementation; ordinary Android routing remains in use.
- Source-matched AudioTrack initialization is not proof of DAC clock or mixer bypass; codec and Bluetooth details can be unavailable.
- Queue editing is disabled while shuffle is on.
- Pure profile is unavailable until it has a distinct implemented behavior. Native decoding is FLAC-specific.
- External folder providers, metadata, embedded artwork and restoration depend on provider permissions and capabilities; unverified folders may be retained or reported unavailable. Full physical folder coverage remains pending.
- CI debug signing is temporary. Release signing and in-place upgrade verification remain pending.
- Build-time dependencies have unresolved advisory matches, and complete independently reviewed notices and publication security review are still required. [Security audit](docs/SECURITY_AUDIT.md) records additional limits.

## Technology and structure

Kotlin, Jetpack Compose, Android Media3, Room, Coil and JNI/C++ with vendored libFLAC. Production code is under `app/src/main/`; host decoder tests are under `tests/native/`; documentation is under `docs/`. The publication snapshot excludes the prototype and its unverified artwork.

## Roadmap

Potential work includes persistent release signing; richer library, metadata and artwork handling; queue and playlist refinements; additional lossless decoders such as ALAC; optional EQ/DSP and ReplayGain; gapless playback; improved Bluetooth and USB diagnostics; investigation of a direct USB driver; independent hardware output verification; accessibility, performance and automated/device testing. These items are plans, not claims of existing support.

## Privacy, security and contributions

Aurora reads local content and stores library and listening information on device. The merged release manifest inspected during this audit did not declare Internet permission; Android backup is enabled and may back up library and settings data depending on system settings; stored lifecycle diagnostics are excluded from new cloud backups and device transfers. Diagnostic reports are copied only on user action, and may contain device and playback details. Review reports before sharing. See [SECURITY.md](SECURITY.md), [the audit](docs/SECURITY_AUDIT.md) and [CONTRIBUTING.md](CONTRIBUTING.md).

## Credits and licenses

A personal project by **codeblocker28**. Built for the love of music, the pursuit of fidelity, and the freedom to listen without distractions.

See [third-party notices](THIRD_PARTY_NOTICES.md). Aurora's original source is licensed under the [Apache License 2.0](LICENSE); third-party software retains its own terms.
