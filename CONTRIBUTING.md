# Contributing

This is an offline-first Android project. Please discuss substantial changes before investing in them, and keep fixes focused. Use a feature branch, explain user-visible behavior and include appropriate tests. Never commit credentials, personal music, proprietary artwork or keystores.

Build with JDK 17, Android SDK 35, NDK 27.0.12077973 and CMake 3.22.1:

```sh
./gradlew --no-daemon testDebugUnitTest assembleDebug assembleDebugAndroidTest lintDebug
```

See [native validation](docs/NATIVE_DECODER_VALIDATION.md) for the host PCM test. Android instrumentation compilation is not device execution. Verify playback ownership and test on hardware when changing audio or routing. USB preferred mixer acquisition is disabled.

Aurora's original source is licensed under Apache License 2.0; third-party code remains under its respective licenses. Report security issues privately as described in [SECURITY.md](SECURITY.md).
