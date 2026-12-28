#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Says how loud a 16-bit mono recording is: length, RMS and peak.

A muted microphone gives RMS 0 and a peak of 0 or 1; an open one in a quiet room gives an RMS
around a hundred. Usage: wav_level.py recording.wav [more.wav ...]
"""
import math
import struct
import sys
import wave

for path in sys.argv[1:]:
    with wave.open(path) as w:
        n = w.getnframes()
        data = struct.unpack("<%dh" % n, w.readframes(n))
        rms = math.sqrt(sum(x * x for x in data) / max(n, 1))
        print(f"{path}: {n / w.getframerate():.1f} s, rms {rms:.1f}, peak {max(map(abs, data)) if data else 0}")
