# Hardware validation checklist

Current overall result: **Not Tested**. The installation-ready matrix is [DEVICE_TEST_MATRIX.md](DEVICE_TEST_MATRIX.md).

Record Android build, Aurora build hash, device firmware, DAC/earbud firmware, music-file hash, and method beside each result. “Pass” at a lower layer must not be promoted to end-to-end bit-perfect.

## CMF Phone 2 Pro + JCALLY JM7

- [ ] Attach JM7, accept USB permission, and record USB descriptors/interfaces.
- [ ] Test 16/44.1, 16/48, 24/44.1, 24/48, 24/88.2, 24/96, 24/176.4, and 24/192 FLAC where the source and device support each rate.
- [ ] Log the Android route's advertised formats separately from observed hardware clock/indicator evidence.
- [ ] Test foreground/background playback, screen off, seek, queue transition, audio focus interruption and DAC detach while playing.
- [ ] Compare reference-decoder PCM hashes with application decoder output; label this **decoder-level only**.
- [ ] If a direct transport is introduced, capture transport packets/feedback and separately validate DAC/hardware output before enabling verified status.

## CMF Phone 2 Pro + Realme Buds Air 7

- [ ] Pair/reconnect and confirm Android routes playback to the earbuds.
- [ ] Record the codec only when the OS provides a supported reliable reading; otherwise record `Unavailable`.
- [ ] Test firmware-supported LHDC if present, then AAC and SBC fallbacks; do not assume CMF LHDC transmission support.
- [ ] Test high-resolution FLAC source, interruptions, background playback, codec switching and range degradation.
- [ ] Confirm UI reports Bluetooth as not bit-perfect/not guaranteed for every wireless result.

## Evidence levels

1. Decoder PCM verification
2. Application output-buffer verification
3. USB transport verification
4. External hardware output verification

Only all applicable evidence, including a documented external method, authorizes the `Bit-Perfect Verified` label.
