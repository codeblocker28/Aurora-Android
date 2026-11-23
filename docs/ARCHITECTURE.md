# Aurora architecture and implementation plan

## Data and control flow

```
MediaStore → Room library → UI / playback request → Media3 ExoPlayer → Android audio route → device
                 ↓                                      ↓
            Compose search                         MediaSessionService

AudioDeviceCallback → OutputMonitor → SignalPathRepository → Signal Path UI
USB Manager → UsbAudioInspector → candidate information only
```

The service owns the player and media session, so playback can continue while the activity is absent. The Compose activity has no real-time audio work. Library scans run on `Dispatchers.IO`; Room observation and route events use `Flow`.

## Signal-path truth model

`Standard`, `Hi-Res Requested`, `Hi-Res Active`, `Bit-Perfect Requested`, `Bit-Perfect Verified`, `Bit-Perfect Unverified`, and `Unsupported` are separate states. A source rate or a route's supported-rate list cannot by itself establish active output rate, sample integrity, or a bit-perfect DAC path. Unknown is displayed as Unknown/Unverified.

No default path applies EQ, ReplayGain, normalization, crossfade, dithering, or app volume manipulation. Future DSP must be explicitly opt-in and must force the status away from bit-perfect.

## Bluetooth policy

Aurora uses Android's normal Bluetooth path. It does not encode LHDC/LDAC/aptX itself, force system codec choices, use hidden APIs, or infer codec from a headset name. The Bluetooth screen displays `Unavailable` when the platform cannot provide a reliable public signal. Source FLAC stays lossless until Android's Bluetooth stack; transmission is not labelled lossless.

## Direct USB research gate

The current `UsbAudioInspector` can identify audio-class interfaces and isochronous endpoint descriptors. It does not claim that Android will let an ordinary application schedule the UAC stream or asynchronous feedback safely. A production direct engine may only ship after a target-device transport demonstrates: permission lifecycle, descriptor parsing, alternate-setting selection, UAC 1/2 format/rate controls, isochronous OUT, feedback, packet pacing, error recovery, safe detach, underrun telemetry, and JM7 hardware tests.

## References

- Android: [USB host overview](https://developer.android.com/develop/connectivity/usb/host)
- Android: [UsbRequest API](https://developer.android.com/reference/android/hardware/usb/UsbRequest)
- Android: [Media3 background playback](https://developer.android.com/media/media3/session/background-playback)
- Android: [AudioTrack.Builder](https://developer.android.com/reference/android/media/AudioTrack.Builder)
- Android: [BluetoothCodecStatus](https://developer.android.com/reference/android/bluetooth/BluetoothCodecStatus)
