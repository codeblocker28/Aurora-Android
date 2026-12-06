# Changelog

## 0.3.0-rc.1 — release candidate

- Prepare native Android launcher and startup branding from the owner-supplied Aurora waveform, and display version and project information in About.
- Keep the standard Media3 engine as the release default. Debug builds can select experimental libFLAC/AudioTrack for eligible FLAC; preferred USB mixer acquisition is disabled following device cleanup failures.
- Keep playback errors concise with access to diagnostic details. Retain queue, local library, folder scanning, playlists and background playback.
- Restrict MediaSession connections to Aurora and trusted Android media controllers; physical notification and headset-control verification is pending.
- Record owner-reported 10/10 stabilization checks and release security limitations. No hardware bit-perfect claim is made.

This public snapshot starts with the release candidate; the earlier development history is not part of this repository.
