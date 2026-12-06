# Native decoder validation

Aurora's experimental debug FLAC path uses vendored libFLAC 1.4.3 through JNI and streams source-rate signed PCM to AudioTrack where supported. It is not the release default; USB preferred mixer acquisition is disabled. Output configuration is not proof of hardware bit-perfect playback.

Generate independent PCM references with FFmpeg and run the host harness:

```sh
cmake -S tests/native -B /tmp/aurora-native-validation
cmake --build /tmp/aurora-native-validation --parallel
ctest --test-dir /tmp/aurora-native-validation --output-on-failure
```

The harness checks 16-bit 44.1/48 kHz and 24-bit 48/96/192 kHz mono/stereo vectors, seeking and malformed/truncated inputs. See [security audit](SECURITY_AUDIT.md) for actual execution results and limits. Host decoder equality does not establish Android or hardware playback integrity.
