# Release Report — Aurora Android Figma UI Migration (`feature/figma-ui-migration`)

**Base Branch:** `origin/publication-security-candidate` (`b60356a`)  
**Target Branch:** `feature/figma-ui-migration`  
**App Version:** `0.3.0-rc.1` (`versionCode = 6`, `minSdk = 29`, `targetSdk = 35`)  
**Report Date:** December 6, 2026  
**Milestone Scope:** Documents the pre-merge `0.3.0-rc.1` UI migration milestone prior to `v0.4.0` enabling native FLAC playback by default in release builds.

---

## 1. Commit History on `feature/figma-ui-migration`

1. `868c665` — `feat(ui): implement Aurora Figma theme, shell, and navigation`
2. `2b1b11a` — `feat(ui): migrate primary tabs and action sheets to Figma design`
3. `93d2fb1` — `feat(ui): migrate detail, signal path, and settings screens`
4. `1dbbe05` — `test(ui): add regression tests for migrated Figma UI`
5. `eb2c941` — `fix(ui): eliminate navigation exit transition touch bleed-through`
6. `dc118df` — `feat(ui): match Library and Now Playing visual parity with Figma`
7. `8007998` — `fix(audio): guard seek-after-complete and isolate ExternalAudioReaderTest`
8. `72409d4` — `test(ui): align Compose instrumentation tests with migrated Figma UI`
9. `61ccb20` — `test(ui): fix SignalPathMixerTest LazyColumn scroll and matcher`
10. `59f92f4` — `feat(audio): filter non-media endpoints and add MediaRouter2 output switching`
11. `06c5c59` — `fix(lint): guard MediaRoute2 API 30/34 calls for minSdk 29 release build`

---

## 2. Verified Build, Lint & Test Results

- **Unit Tests (`.\gradlew.bat testDebugUnitTest`):**
  - **138 tests executed, 0 failures, 0 errors, 0 skipped** (`138/138` passing).
  - Includes `MigratedUiUnitTest` (Figma theme tokens, routes, output badge labels), `OutputMonitorTest` (media endpoint filtering), and `NativeAudioTrackEngineTest` (`seekAfterCompletedReopensAndSeeksSafely`).
- **Lint (`.\gradlew.bat lintDebug`):**
  - **Passed with 0 errors** (pre-existing & platform `InlinedApi` / `CheckResult` / icon deprecation warnings remain; `NewApi` errors for `MediaRoute2` / `MediaRoute2Info.getType` resolved).
- **Release Build (`.\gradlew.bat assembleRelease`):**
  - **BUILD SUCCESSFUL** (`lintVitalRelease` passed).
  - Output artifact: `app/build/outputs/apk/release/app-release-unsigned.apk` (52,387,768 bytes).
  - Note: `app/build.gradle.kts` currently uses default `isMinifyEnabled = false` for `release` (no R8 shrinking/obfuscation enabled; `app/proguard-rules.pro` contains `# Aurora does not use reflection for audio capability detection.`).
- **Physical Device & Instrumentation Verification (`CMF Phone 2 Pro`, `Realme Buds Air 7`, `JCALLY JM7 USB DAC`):**
  - On-device testing on **CMF Phone 2 Pro (`A001 - 16`)** verified the migrated Figma UI, `EnterTransition.None` / `ExitTransition.None` navigation responsiveness fix, `OutputMonitor` media-only endpoint filtering (`Realme Buds Air 7` A2DP and `A001` Speaker), and `MediaRouter2` output route switching + system output switcher integration, alongside **JCALLY JM7 USB DAC** endpoint detection.
  - Note: Prior `connectedDebugAndroidTest` run on CMF Phone 2 Pro reached `18/19` before `SignalPathMixerTest` was fixed in `61ccb20`; `compileDebugAndroidTestKotlin` was verified after the fix (`BUILD SUCCESSFUL`).

---

## 3. Audio Architecture & Truthfulness Guarantees

- **Default Production Engine:** `Media3 ExoPlayer` (`PlaybackEngine.ANDROID_STANDARD`) remains the default production playback engine.
- **Experimental Native Playback:** `libFLAC 1.4.3 + AudioTrack` (`ExperimentalPlaybackPreference`) remains strictly gated behind `BuildConfig.DEBUG` (`ExperimentalPlaybackPreference.enabled` always evaluates to `false` in release builds).
- **USB Preferred Mixer:** `UsbMixerPhase.DISABLED` remains permanently enforced; no USB mixer lease acquisition is enabled.
- **Signal Path & Bit-Perfect Truthfulness:**
  - `SignalPathRepository` and `AudioSignalPathScreen` report only observed `SourceFormat`, `PlaybackEngineStatus`, and `OutputMonitor` / `MediaRouter2` state.
  - Hardware bit-perfect playback is **not** claimed (`FidelityStatus.STANDARD` / `"Hardware output: Unverified"`), and Bluetooth negotiated codec continues to report `"Unavailable through this path"` where Android public APIs do not verify it.
  - `Pure` audio profile remains disabled (`"Unavailable: no distinct verified processing path"`).

---

## 4. Remaining Items Before Merging to `main` or Public Release

1. **Release Signing Keystore:** `assembleRelease` produces `app-release-unsigned.apk` when `keystore.properties` is absent. Configure an untracked `keystore.properties` in the repository root (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) out-of-band before distributing a signed release APK/AAB (note: `AURORA_SIGNING_STORE_FILE`, `AURORA_SIGNING_STORE_PASSWORD`, `AURORA_SIGNING_KEY_ALIAS`, and `AURORA_SIGNING_KEY_PASSWORD` are for optional CI persistent debug signing).
2. **R8 / ProGuard Enablement (Optional Hardening):** If `isMinifyEnabled = true` is enabled for `release` in `app/build.gradle.kts`, add explicit `-keep` rules in `app/proguard-rules.pro` for JNI native entry points (`dev.aurora.player.nativeaudio.NativeFlacDecoder`, `NativePcmIntegrity`), Room entities/DAOs, and Media3/MediaSession classes, then re-verify `assembleRelease`.
3. **Build-Tool Advisories (`docs/BUILD_TOOL_ADVISORIES.md`):** 49 OSV matches across 13 build-time Gradle plugin dependencies (including AGP 8.10.1 / KGP 1.9.25 transitive components such as Netty `4.1.110.Final`, Bouncy Castle `1.79`, Guava `33.3.1-jre`) remain documented as uncertain build-time advisories; none appear in the app runtime graph.
4. **Third-Party Legal & Notice Review (`NOTICE`, `THIRD_PARTY_NOTICES.md`):**
   - `libFLAC 1.4.3` (Xiph.Org BSD-style license), Apache 2.0 components (AndroidX, Jetpack Compose, Media3, Room, Coil, Kotlin, Guava), and test dependencies are inventoried in `docs/DEPENDENCY_INVENTORY.md` and `docs/dependency-inventory.cdx.json`.
   - As noted in `THIRD_PARTY_NOTICES.md`, complete binary `NOTICE` obligations and SDK/NDK tooling notices remain subject to independent review prior to public release.
5. **Final On-Device Smoke Re-Run:** Re-run `.\gradlew.bat connectedDebugAndroidTest` on `CMF Phone 2 Pro` if a fresh post-`06c5c59` instrumentation pass is desired before merging `feature/figma-ui-migration` into `main`.
