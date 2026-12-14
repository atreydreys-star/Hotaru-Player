"""Exercise all eight channels through AAC, the encoder and an independent decoder."""
import os
import subprocess
import sys
from pathlib import Path

import numpy as np

WORK = Path(sys.argv[1])
WORK.mkdir(parents=True, exist_ok=True)
FF = os.environ.get("FFMPEG", "ffmpeg")
RATE = 48000
LABELS = ["FL", "FR", "FC", "LFE", "BL", "BR", "SL", "SR"]


def ff(*cmd):
    result = subprocess.run([FF, "-nostdin", "-y", "-hide_banner", "-loglevel", "error",
                             "-xerror", *cmd], cwd=WORK, check=True, capture_output=True)
    if result.stderr:
        raise RuntimeError(result.stderr.decode(errors="replace"))


signal = np.zeros((RATE * 16, 8), np.float32)
tone = np.arange(RATE) / RATE
for second in range(16):
    ch = second % 8
    freq = [400, 460, 520, 55, 630, 700, 760, 820][ch]
    signal[second * RATE:(second + 1) * RATE, ch] = (
        .075 * np.sin(2 * np.pi * freq * tone) * np.minimum(1, np.minimum(tone, 1 - tone) * 32))
signal.tofile(WORK / "channels.f32")
ff("-f", "lavfi", "-i", "color=c=0x183045:s=320x180:r=24:d=16", "-f", "f32le",
   "-ar", "48000", "-ac", "8", "-channel_layout", "7.1", "-i", "channels.f32",
   "-c:v", "mpeg4", "-c:a", "aac", "-b:a", "512k", "-shortest", "channels-aac.mkv")
ff("-i", "channels-aac.mkv", "-vn", "-f", "s16le", "tone8.pcm")
if len(sys.argv) == 2:
    print("Input prepared. Run the native check-surround on the target, then pass its output as argument 2.")
    sys.exit(0)
encoded = str(Path(sys.argv[2]).resolve())
ff("-err_detect", "crccheck+explode", "-i", encoded, "-f", "f32le", "decoded.f32")
decoded = np.fromfile(WORK / "decoded.f32", "<f4")
assert abs(len(decoded) / (RATE * 16) - 8) < .1, "decoder did not produce eight channels"
decoded = decoded.reshape(-1, 8)
for second in range(16):
    ch = second % 8
    block = decoded[int((second + .25) * RATE):int((second + .75) * RATE)]
    rms = np.sqrt((block * block).mean(axis=0))
    leakage = max(np.delete(rms, ch))
    if ch != int(rms.argmax()) or not .045 < rms[ch] < .061 or leakage > rms[ch] / 30:
        raise AssertionError(f"{LABELS[ch]} channel mismatch: {rms}")
    if second < 8:
        print(f"{LABELS[ch]} -> {LABELS[int(rms.argmax())]} RMS {rms[ch]:.5f}, other {leakage:.6f}")
ff("-i", "channels-aac.mkv", "-i", encoded, "-map", "0:v:0", "-map", "1:a:0",
   "-c", "copy", "channels-dolby.mkv")
