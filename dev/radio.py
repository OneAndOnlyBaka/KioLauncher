# SPDX-License-Identifier: GPL-3.0-or-later
"""A stand-in for a web radio station, for the test backend: streams a WAV file in an endless loop.
Runs inside the Music Assistant test container, reachable only from there, and has to be started
again whenever that container was restarted:
    cp dev/radio.py dev/.data/ma-media/
    podman exec -d kio-test-ma python3 /media/radio.py "/media/Kio Test/Testalbum/02 Testmusik.wav"
Add it to the library once with the Music Assistant command `music/library/add_item`,
item `builtin://radio/http://127.0.0.1:8765/`.
"""
import struct
import sys
import time
import wave
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

SOURCE = sys.argv[1]


class Radio(BaseHTTPRequestHandler):
    def do_HEAD(self):
        self.send_response(200)
        self.send_header("Content-Type", "audio/wav")
        self.send_header("icy-name", "Kio Testradio")
        self.end_headers()

    def do_GET(self):
        self.do_HEAD()
        with wave.open(SOURCE, "rb") as source:
            channels, width, rate = source.getnchannels(), source.getsampwidth(), source.getframerate()
            data = source.readframes(source.getnframes())
        size = 0xFFFFFFFF  # "endless"
        self.wfile.write(b"RIFF" + struct.pack("<I", size) + b"WAVEfmt " + struct.pack(
            "<IHHIIHH", 16, 1, channels, rate, rate * channels * width, channels * width, width * 8) + b"data" + struct.pack("<I", size - 36))
        second = rate * channels * width
        position, started, sent = 0, time.monotonic(), 0
        try:
            while True:
                chunk = data[position:position + second // 4]
                position = (position + len(chunk)) % len(data)
                self.wfile.write(chunk)
                sent += len(chunk)
                # in real time, with a few seconds of head start for the listener's buffer
                ahead = sent / second - (time.monotonic() - started) - 5
                if ahead > 0:
                    time.sleep(ahead)
        except OSError:
            pass

    def log_message(self, *args):
        pass


ThreadingHTTPServer(("127.0.0.1", 8765), Radio).serve_forever()
