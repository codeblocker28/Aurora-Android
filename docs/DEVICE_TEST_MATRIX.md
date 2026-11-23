# Aurora device test matrix

Device testing has not been performed in this workspace. Every entry is therefore **Not Tested**; change a result only after recording the Aurora build, phone/earbud/DAC firmware, file hash, Android build, date, and evidence.

| Scenario | Target hardware | Result | Evidence / notes |
| --- | --- | --- | --- |
| Phone speaker playback | CMF Phone 2 Pro | Not Tested | — |
| FLAC discovery and metadata | CMF Phone 2 Pro, 16-bit and 24-bit FLAC | Not Tested | Include file hash and displayed fields. |
| FLAC play / pause / resume | CMF Phone 2 Pro | Not Tested | — |
| FLAC seek and next/previous | CMF Phone 2 Pro | Not Tested | Include several seek positions. |
| Background and screen-off playback | CMF Phone 2 Pro | Not Tested | — |
| Audio-focus interruption and recovery | CMF Phone 2 Pro | Not Tested | Include call/alarm/media interruption. |
| Realme route and reconnect | Realme Buds Air 7 | Not Tested | Confirm Android route separately from codec. |
| LHDC 5.0 codec verification | CMF Phone 2 Pro + Realme Buds Air 7 | Not Tested | Record only an OS-exposed reliable codec value; otherwise `Unavailable`. |
| Bluetooth bit-perfect claim | CMF Phone 2 Pro + Realme Buds Air 7 | Not Tested | Must remain Not verified / not guaranteed. |
| JCALLY JM7 attach/permission | CMF Phone 2 Pro + JCALLY JM7 | Not Tested | Record USB permission and descriptors. |
| JCALLY JM7 routed playback | CMF Phone 2 Pro + JCALLY JM7 | Not Tested | This is Android-routed output, not direct USB. |
| JCALLY JM7 disconnect while playing | CMF Phone 2 Pro + JCALLY JM7 | Not Tested | Confirm safe pause/fallback behavior. |
| High-resolution FLAC | CMF Phone 2 Pro + compatible output | Not Tested | Record source facts; do not infer active DAC clock. |
