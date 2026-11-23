# Aurora

Aurora is an offline, Android 10+ music player foundation designed around one rule: output facts must be verifiable. This repository provides a functioning, supported Android playback path, a MediaStore/Room offline library, a Compose audiophile interface, background media controls, live route inspection, and an explicit validation boundary for higher-risk audio claims.

## Current delivery

| Area | Delivered behavior | Verification boundary |
| --- | --- | --- |
| Playback | Media3/ExoPlayer handles local Android-supported audio including FLAC where the platform decoder supports it. | This is routed Android playback, not a direct USB claim. |
| Background controls | `MediaSessionService`, audio focus, becoming-noisy handling, system notification/media controls. | Requires a device running the app and an active track. |
| Library | Scoped `MediaStore` scan into Room; searchable offline song list. | Does not request broad storage access. |
| Signal path | Public Android route names, advertised rates and encodings, selected engine/request state. | Rates advertised by a device are not proof of the active DAC clock. |
| Bluetooth | Public route detection; codec is **Unavailable** unless a supported reliable OS signal is available. | No reflection, hidden APIs, or codec guessing. |
| USB | USB Audio-class descriptor discovery foundation. | Direct USB playback deliberately remains unavailable. |
| Native | JNI PCM buffer CRC diagnostic. | CRC verifies only the buffer passed to it, never the external DAC output. |

## Important constraints

Aurora never labels ordinary lossless decoding as bit-perfect. `Bit-Perfect Verified` is reserved for a documented end-to-end hardware validation method; no released code path sets it by default.

Android's public USB Host documentation exposes device discovery, interfaces/endpoints, bulk transfer and asynchronous `UsbRequest` handling. It does not provide Aurora a portable, validated UAC isochronous streaming + feedback path across target devices. Therefore the Direct USB selection is intentionally blocked rather than simulated. See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) and [docs/HARDWARE_VALIDATION.md](docs/HARDWARE_VALIDATION.md).

The app uses Android's compatible decoder via Media3 today. A libFLAC CMake integration point is included but **libFLAC has not been bundled**: adding it requires a pinned source archive, license/SBOM review, native incremental decoder implementation, PCM reference vectors, and release-device testing. The UI does not call the current decoder `libFLAC`.

## Build

The Codex Cloud workspace is provisioned locally with JDK 17.0.12, Android SDK Platform 35 (rev. 2), Build Tools 35.0.0 and 34.0.0, Platform Tools 37.0.3, NDK 27.0.12077973, and CMake 3.22.1. Load its workspace-local environment before using Gradle:

```bash
source scripts/android-env.sh
export GRADLE_USER_HOME=/workspace/.gradle-user
./gradlew testDebugUnitTest assembleDebug
```

In the Cloud image, Gradle uses the supplied HTTPS proxy; invoke the project init script as well when starting from a fresh shell:

```bash
./gradlew -I .gradle-proxy.init.gradle testDebugUnitTest assembleDebug
```

The verified debug artifact is [app-debug.apk](app/build/outputs/apk/debug/app-debug.apk) (66,616,307 bytes; package `dev.aurora.player`, version `0.1.0`, min SDK 29, target/compile SDK 35). It was assembled successfully on 2026-11-23.

`clean` may fail in this hosted sandbox because injected read-only metadata mounts appear beneath `app/build`; this does not affect normal compilation or packaging. Do not treat that host filesystem limitation as an Android-project failure.

For a standard local/Android Studio environment, install the corresponding SDK components, sync Gradle, and run the `app` configuration on an Android 10+ physical device. Grant audio and notification permissions. Place offline music in shared media storage and return to the app; the initial scan happens after permission is granted.

### Windows / Android Studio setup

1. Install Android Studio with its bundled JDK 17. In **Tools → SDK Manager**, install Android SDK Platform 35, Android SDK Build-Tools 35.x, Android SDK Command-line Tools, and Android SDK Platform-Tools.
2. In **SDK Tools**, enable **NDK (Side by side) 27.0.12077973** and **CMake 3.22.1**. Keep the SDK path in `local.properties` (for example, `sdk.dir=C\:\\Users\\<you>\\AppData\\Local\\Android\\Sdk`); do not commit that file.
3. Open the folder containing `settings.gradle.kts`, choose the `app` run configuration, connect the CMF Phone 2 Pro with USB debugging enabled, then run `testDebugUnitTest` followed by `assembleDebug`.
4. Install `app\\build\\outputs\\apk\\debug\\app-debug.apk` with Android Studio's Run button or `adb install -r app\\build\\outputs\\apk\\debug\\app-debug.apk`. Grant Music & audio and Notifications when prompted.

See [docs/DEVICE_TEST_MATRIX.md](docs/DEVICE_TEST_MATRIX.md) before recording any hardware result.

## Milestones and acceptance criteria

1. **Foundation (implemented; Cloud build verified):** project, Compose UI, Room, MediaStore scan, foreground Media3 session, route monitoring, and unit-test baseline.
2. **Playback/library (implemented; device verification pending):** a scanned song can be queued through the service; background and headset/media-control behavior still require real-device evidence.
3. **libFLAC (pending):** add a reviewed libFLAC build; decode incrementally; compare output with FLAC reference vectors.
4. **Hi-res (pending hardware validation):** request compatible PCM formats; record requested vs observed Android output attributes; never promote a request to verified output without evidence.
5. **Direct USB (research gate):** select a maintained legally-compatible transport only after it proves UAC 1/2 isochronous OUT, feedback, scheduling, disconnect recovery and JM7 testing. No simulated implementation.
6. **Bit-perfect (research gate):** validate decoder PCM, app buffers, USB transport and external hardware separately; attach the method and device/firmware result before enabling the verified badge.

## Licensing

Third-party artifacts are resolved from Maven and remain subject to their upstream licenses. libFLAC is not bundled. Before adding it, record the exact version, source hash, license notice, build flags and any patches in an SBOM/NOTICE file.
