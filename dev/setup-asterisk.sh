#!/usr/bin/env bash
# Starts a test PBX (Asterisk) for KioLauncher's built-in phone in its own container.
#
# Unlike the other test containers this one is reachable in the local network, not only on
# 127.0.0.1: speech travels over UDP, which an ADB forward cannot carry. SIP listens on port 5160
# (UDP and TCP), speech on UDP 10200-10249. The accounts "tablet" and "door" share a password
# generated into .data/sip-password. Stop it with: podman rm -f kio-test-asterisk
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p .data/asterisk/etc .data/asterisk/sounds .data/asterisk/recordings
[ -s .data/sip-password ] || { head -c 18 /dev/urandom | base64 | tr -d '/+=' > .data/sip-password; chmod 600 .data/sip-password; }
sed "s/@PASSWORD@/$(cat .data/sip-password)/" asterisk/pjsip.conf.in > .data/asterisk/etc/pjsip.conf
# Asterisk runs as its own user inside the container and must be able to read and record.
chmod 644 .data/asterisk/etc/pjsip.conf
chmod 777 .data/asterisk/recordings
cp asterisk/extensions.conf asterisk/rtp.conf asterisk/modules.conf .data/asterisk/etc/
# Three seconds of a 440 Hz tone, as something to listen to.
python3 - <<'PY'
import math, struct, wave
with wave.open('.data/asterisk/sounds/tone.wav', 'wb') as w:
    w.setnchannels(1); w.setsampwidth(2); w.setframerate(8000)
    w.writeframes(b''.join(struct.pack('<h', int(9000 * math.sin(2 * math.pi * 440 * i / 8000))) for i in range(24000)))
PY
podman rm -f kio-test-asterisk >/dev/null 2>&1 || true
podman run -d --name kio-test-asterisk --network host \
  -v "$PWD/.data/asterisk/etc/pjsip.conf:/etc/asterisk/pjsip.conf:ro,Z" \
  -v "$PWD/.data/asterisk/etc/extensions.conf:/etc/asterisk/extensions.conf:ro,Z" \
  -v "$PWD/.data/asterisk/etc/rtp.conf:/etc/asterisk/rtp.conf:ro,Z" \
  -v "$PWD/.data/asterisk/etc/modules.conf:/etc/asterisk/modules.conf:ro,Z" \
  -v "$PWD/.data/asterisk/sounds:/sounds:ro,Z" \
  -v "$PWD/.data/asterisk/recordings:/recordings:Z" \
  docker.io/andrius/asterisk:latest >/dev/null
sleep 5
podman exec kio-test-asterisk asterisk -rx "pjsip show endpoints" | grep -E "Endpoint:|Transport:" | head
echo "SIP server: <this machine's address>:5160, user 'tablet', password in dev/.data/sip-password"
