# Validation report — standard playback phase

## Environment result

**Build: Passed on 2026-11-23.** The Codex Cloud workspace is Debian GNU/Linux 13 on x86_64 (Linux 6.18.57), with 9.7 GiB RAM (9.0 GiB available at verification) and 1.3 GiB free in `/workspace` after installation. `/workspace` and `/tmp` are writable. `apt-get`, `curl`, and `unzip` are available; the Android toolchain was installed under `/workspace` rather than changing unrelated system configuration.

| Tool | Installed version / location |
| --- | --- |
| JDK | Oracle JDK 17.0.12 LTS, `/workspace/.toolchains/jdk17` |
| Command-line Tools | 12.0, `/workspace/.android-sdk/cmdline-tools/latest` |
| Android SDK | Platform 35 rev. 2, `/workspace/.android-sdk/platforms/android-35` |
| Build Tools | 35.0.0 (plus 34.0.0, required by a dependency), `/workspace/.android-sdk/build-tools` |
| Platform Tools | 37.0.3 (`adb` 1.0.41) |
| Android NDK | 27.0.12077973, `/workspace/.android-sdk/ndk/27.0.12077973` |
| CMake | 3.22.1, `/workspace/.android-sdk/cmake/3.22.1` |

`ANDROID_HOME` and `ANDROID_SDK_ROOT` are `/workspace/.android-sdk`; `JAVA_HOME` is `/workspace/.toolchains/jdk17`. [`scripts/android-env.sh`](../scripts/android-env.sh) establishes these variables and updates `PATH`. Android SDK licenses were accepted. The Cloud HTTPS proxy certificate was added only to the workspace JDK trust store so Gradle could resolve dependencies. `sdkmanager --list_installed` confirms Platform 35, Build Tools 34/35, and Platform Tools; its XML warning is a Command-line Tools/repository metadata compatibility warning. NDK and CMake were separately verified from their official `source.properties` files.

## Inspection findings and fixes

| Area | Finding | Resolution |
| --- | --- | --- |
| Build configuration | The app theme referenced `Theme.Material3.DayNight.NoActionBar`, but that resource is not packaged by the project dependencies. | Switched the manifest theme resource to the available platform `android:style/Theme.Material.NoActionBar`. |
| Room model | `@Ignore` was attached to a Kotlin computed property using an invalid target. | Applied it to the generated getter with `@get:Ignore`. |
| Library scan | A suspend DAO deletion method was passed where a synchronous callback was expected. | Replaced the method reference with an explicit loop in the enclosing suspend scan. |
| Media metadata | Sample-rate, channel-count, and bitrate keys were incorrectly read from `MediaExtractor`. | Read the standard keys from `MediaFormat`. |
| Compose | `Modifier` was used without an import. | Added the missing Compose UI import. |
| Gradle / native | No Java target was explicitly pinned; NDK was not pinned. | Added Java/Kotlin 17 targets and NDK 27.0.12077973. CMake remains limited to the checked-in JNI CRC library. |
| Runtime permissions | A denied music permission still initiated a scan; notification permission was requested on older Android versions. | Scan only follows a granted music permission; notification permission is requested only on API 33+. |
| Library consistency | Replacing Room rows reset favourites. Empty scans left stale tracks; a large `NOT IN` query would exceed SQLite bind limits. | Added non-destructive library-field upsert, empty/stale reconciliation, and individual stale-ID deletion. |
| Artwork | Albums had no stored ID and UI had no artwork implementation. | Store `ALBUM_ID`, migrate existing databases, and render its public MediaStore album URI with Coil. |
| FLAC source metadata | Generic Android metadata does not reliably expose FLAC source bit depth. | Added a read-only parser for the mandatory FLAC `STREAMINFO` block, with 24-bit/96 kHz and invalid-header unit cases. It reports source metadata only. |
| Playback controls | A selected track was a one-item queue; errors were discarded; there was no pause, seek, next, previous, or progress state. | Added queue playback, controller state/error flow, seek, pause/resume, previous/next, progress updates, mini player, and Now Playing controls. |
| Route changes | USB was labelled `WIRED HI-RES` merely when present. | Changed this to `USB AUDIO`; the UI now says `Available output` and explicitly marks the active route unverified. |
| Bluetooth | The public device list identifies a connected Bluetooth output but not a reliably negotiated A2DP/LHDC codec. | Use normal Android routing, display `Unavailable`, and make no bit-perfect wireless claim. No hidden APIs or codec controls are used. |
| USB DAC | Inspection existed but no Android USB permission request. | Added per-device permission request plus public audio-interface / isochronous-endpoint inspection. No audio interface is claimed and no direct transport exists. |
| Route loss | A USB detach could result in unexpected speaker playback. | Playback service pauses on audio-becoming-noisy and USB-detach broadcasts. |

## Test results

| Check | Result |
| --- | --- |
| Gradle wrapper archive integrity | Passed |
| XML / Kotlin / C++ compilation | Passed — four ABI JNI CMake builds completed and `libaurora_audio.so` was packaged. |
| `testDebugUnitTest` | Passed — 4 executed, 4 passed, 0 failed, 0 skipped. (`SignalPathContractTest`: 2; `FlacStreamInfoParserTest`: 2.) |
| `assembleDebug` | Passed — `BUILD SUCCESSFUL in 1m 58s`, 54 actionable tasks. |
| APK verification | Passed — `app/build/outputs/apk/debug/app-debug.apk`, 66,616,307 bytes. `aapt` reports package `dev.aurora.player`, version `0.1.0`, min SDK 29, target/compile SDK 35; `zipalign -c -v 4` and `apksigner verify --verbose` both passed (v2 signature, one signer). |
| All device scenarios | Not Tested — no CMF Phone 2 Pro, Realme Buds Air 7, or JCALLY JM7 were connected |

## Remaining limitations

- FLAC discovery/playback relies on the Android decoder selected by Media3. The app cannot yet verify 16-bit or 24-bit FLAC playback on a real device, decoded PCM depth, or output integrity.
- `libFLAC` is not bundled or wired into Media3; the native code is a CRC utility only.
- There is no verified active-media-route, output sample-rate, DAC clock, Bluetooth codec, or end-to-end bit-perfect observation through public Android APIs used here.
- Direct USB UAC playback is disabled. USB discovery/permission does not mean isochronous audio transport works.
- FLAC artwork/display, background behavior, headset controls, seeking, and route-loss handling require real-device verification; the matrix remains Not Tested.
- The debug APK is packaged and installable as a debug-signed Android artifact, but installation and behavior on the requested physical hardware were not performed in this Cloud environment.
- `./gradlew clean` is blocked here by read-only Cloud-sandbox metadata mounts beneath `app/build`; regular incremental compilation, tests, and packaging are unaffected.
