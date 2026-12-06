#!/usr/bin/env python3
"""Generate deterministic PCM references and FLAC inputs for native decoder validation."""
import argparse
import hashlib
import json
import subprocess
from pathlib import Path

SPECS = (
    ("s16_44100_mono", 44100, 1, 16),
    ("s16_48000_stereo", 48000, 2, 16),
    ("s24_48000_mono", 48000, 1, 24),
    ("s24_96000_stereo", 96000, 2, 24),
    ("s24_192000_stereo", 192000, 2, 24),
)
FRAMES = 521

def sample_sequence(bits: int, count: int):
    minimum, maximum = -(1 << (bits - 1)), (1 << (bits - 1)) - 1
    anchors = [0, maximum, minimum, -1, 1, maximum // 3, minimum // 3]
    state = 0x6D2B79F5
    for index in range(count):
        if index < len(anchors):
            yield anchors[index]
        else:
            state = (1664525 * state + 1013904223) & 0xFFFFFFFF
            yield (state & ((1 << bits) - 1)) - (1 << (bits - 1))

def pcm_bytes(channels: int, bits: int) -> bytes:
    size = (bits + 7) // 8
    values = sample_sequence(bits, FRAMES * channels)
    return b"".join((value & ((1 << bits) - 1)).to_bytes(size, "little") for value in values)

def encode(raw: bytes, sample_rate: int, channels: int, bits: int, target: Path):
    command = ["ffmpeg", "-v", "error", "-f", f"s{bits}le", "-ar", str(sample_rate), "-ac", str(channels), "-i", "pipe:0", "-c:a", "flac", "-compression_level", "0", "-y", str(target)]
    subprocess.run(command, input=raw, check=True)

def audio_offset(flac: bytes) -> int:
    if not flac.startswith(b"fLaC"):
        raise ValueError("encoder did not produce native FLAC")
    offset = 4
    while True:
        header = flac[offset]
        size = int.from_bytes(flac[offset + 1:offset + 4], "big")
        offset += 4 + size
        if header & 0x80:
            return offset

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    manifest = []
    for name, rate, channels, bits in SPECS:
        raw = pcm_bytes(channels, bits)
        raw_path = args.output / f"{name}.pcm"
        flac_path = args.output / f"{name}.flac"
        raw_path.write_bytes(raw)
        encode(raw, rate, channels, bits, flac_path)
        encoded = flac_path.read_bytes()
        start = audio_offset(encoded)
        (args.output / f"{name}.truncated.flac").write_bytes(encoded[:-7])
        corrupt = bytearray(encoded)
        corrupt[start + min(10, len(corrupt) - start - 1)] ^= 0xFF
        (args.output / f"{name}.corrupt.flac").write_bytes(corrupt)
        manifest.append({"name": name, "sampleRate": rate, "channels": channels, "bitsPerSample": bits, "frames": FRAMES, "pcmSha256": hashlib.sha256(raw).hexdigest()})
    (args.output / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n")

if __name__ == "__main__":
    main()
