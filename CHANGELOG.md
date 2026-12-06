# Changelog

## 0.4.0

- Migrate the dark Jetpack Compose UI (`Library`, `Now Playing`, `Queue`, `Playlists`, detail views, search, and modal action sheets) with `48dp` minimum touch targets and navigation transition responsiveness fixes.
- Add `MediaRouter2` output route switching (API 30+), system output switcher integration, and media-only endpoint filtering in `OutputMonitor`.
- Enable Native FLAC playback (`libFLAC 1.4.3 + AudioTrack`) by default in both debug and release builds for eligible 16-bit and packed 24-bit mono/stereo FLAC files, with a Settings toggle to route via `Media3 ExoPlayer` anytime and automatic Media3 fallback for non-FLAC or ineligible streams.
- Keep `UsbMixerPhase.DISABLED` enforced and keep Signal Path reporting truthful without claiming verified bit-perfect output.
- Support optional local release signing via untracked `keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) while keeping clean-clone `assembleRelease` functional without it.

## 0.3.0-rc.1 — release candidate

- Prepare native Android launcher and startup branding from the owner-supplied Aurora waveform, and display version and project information in About.
- Keep the standard Media3 engine as the release default. Debug builds can select experimental libFLAC/AudioTrack for eligible FLAC; preferred USB mixer acquisition is disabled following device cleanup failures.
- Keep playback errors concise with access to diagnostic details. Retain queue, local library, folder scanning, playlists and background playback.
- Restrict MediaSession connections to Aurora and trusted Android media controllers; physical notification and headset-control verification is pending.
- Record owner-reported 10/10 stabilization checks and release security limitations. No hardware bit-perfect claim is made.

This public snapshot starts with the release candidate; the earlier development history is not part of this repository.
