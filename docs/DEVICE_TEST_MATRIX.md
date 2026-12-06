# Device test observations

## v0.4.0 hardware validation

- **Devices tested:** CMF Phone 2 Pro (`A001 - 16`), Realme Buds Air 7 (Bluetooth A2DP), and JCALLY JM7 USB DAC.
- **Audio & routing:** Verified signed release APK playback with Native FLAC (`libFLAC 1.4.3 + AudioTrack`) enabled by default in release builds (with the Settings toggle to fall back to `Media3 ExoPlayer` and automatic Media3 fallback for non-FLAC/ineligible streams), `OutputMonitor` media-only endpoint filtering, and `MediaRouter2` output route switching + system output switcher integration.
- **UI & navigation:** Verified migrated Jetpack Compose UI and `EnterTransition.None` / `ExitTransition.None` navigation responsiveness.
- **Constraints:** `UsbMixerPhase.DISABLED` remains permanently enforced; hardware bit-perfect output is not verified and is not claimed.

## Prior snapshot observations (0.3.0-rc.1)

The project owner reports that ten stabilization checks passed on Android hardware before the initial publication snapshot. Individual steps and results were not supplied to the auditor, and this report does not invent them. Prior observations included native 16-bit/44.1 kHz and 24-bit/96 kHz FLAC playback through an external USB audio device with no reported underruns. Hardware bit-perfect output was not verified.
