#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Cameras for tests: an RTSP server with made-up pictures (kio-test-rtsp) and a second Home Assistant that knows them
# (kio-test-ha-cams, http://127.0.0.1:8125, with the user and token of the test Home Assistant). It needs the host's
# network, because WebRTC names the address the tablet has to reach: this machine's, TCP port 18555.
# Start with "lan" to have the RTSP server reachable for a tablet in the network, not only for the emulator.
# Beside them a doorbell that takes sound (kio-test-bell, go2rtc on 127.0.0.1:1994, WebRTC port 8558): camera.test_bell_direct
# speaks WebRTC itself, camera.test_bell goes through Home Assistant's RTSP. What was said to it is in
# dev/.data/cameras/bell/back.al (8 kHz, A-law), what it says is src.wav there. It hears one speaker at a time.
# Remove all with: podman rm -f kio-test-ha-cams kio-test-rtsp kio-test-bell
set -euo pipefail
cd "$(dirname "$0")"
HA=http://127.0.0.1:8125
CLIENT=http://127.0.0.1:8124/
LISTEN=127.0.0.1
[ "${1:-}" = lan ] && LISTEN=
DATA=.data/cameras
mkdir -p "$DATA"

# door asks for a user and password (throwaway: door / kio-door), the others do not.
{
  cat <<YAML
logLevel: warn
rtspAddress: $LISTEN:8654
rtspTransports: [tcp]
rtmp: no
hls: no
webrtc: no
srt: no
moq: no
authInternalUsers:
  - user: any
    permissions: [{action: publish}, {action: read, path: ~^cam}]
  - user: door
    pass: kio-door
    permissions: [{action: read, path: door}]
paths:
YAML
  for name in door cam1 cam2 cam3 cam4 cam5; do
    case $name in door) source=testsrc2 ;; cam1) source=smptebars ;; cam2) source=testsrc ;; cam3) source=rgbtestsrc ;; *) source=testsrc2 ;; esac
    cat <<YAML
  $name:
    runOnDemandRestart: yes
    runOnDemand: >-
      ffmpeg -loglevel error -re -f lavfi -i $source=size=1280x720:rate=15
      -vf "drawtext=fontfile=/font:text='$name %{localtime\\\\:%T}':fontsize=90:fontcolor=white:box=1:boxcolor=black:x=60:y=60"
      -c:v libx264 -profile:v baseline -preset ultrafast -tune zerolatency -g 15 -pix_fmt yuv420p -b:v 1500k
      -f rtsp -rtsp_transport tcp rtsp://127.0.0.1:8654/$name
YAML
  done
} > "$DATA/mediamtx.yml"
cp "$(fc-match -f '%{file}' sans)" "$DATA/font"
podman rm -f kio-test-rtsp >/dev/null 2>&1 || true
podman run -d --init --name kio-test-rtsp --network host -v "$PWD/$DATA/mediamtx.yml:/mediamtx.yml:ro,Z" \
  -v "$PWD/$DATA/font:/font:ro,Z" \
  docker.io/bluenviron/mediamtx:latest-ffmpeg >/dev/null

mkdir -p "$DATA/bell"
[ -s "$DATA/bell/src.wav" ] || ffmpeg -loglevel error -f lavfi -i sine=frequency=600:duration=4 -ar 8000 -ac 1 "$DATA/bell/src.wav"
ADDRESS=$(ip -4 route get 1.1.1.1 | grep -oP 'src \K\S+')
cat > "$DATA/go2rtc.yaml" <<YAML
api: {listen: "127.0.0.1:1994"}
rtsp: {listen: "127.0.0.1:8656"}
webrtc: {listen: ":8558", candidates: ["$ADDRESS:8558"]}
streams:
  bell:
    - "exec:ffmpeg -hide_banner -v error -re -f lavfi -i testsrc2=size=640x360:rate=15 -stream_loop -1 -i /rec/src.wav -c:v libx264 -profile:v baseline -preset ultrafast -tune zerolatency -g 15 -pix_fmt yuv420p -c:a pcm_alaw -ar 8000 -ac 1 -rtsp_transport tcp -f rtsp {output}"
    - "exec:tee /rec/back.al#backchannel=1#audio=alaw/8000"
YAML
podman rm -f kio-test-bell >/dev/null 2>&1 || true
podman run -d --name kio-test-bell --network host -v "$PWD/$DATA/go2rtc.yaml:/config/go2rtc.yaml:ro,Z" -v "$PWD/$DATA/bell:/rec:Z" \
  docker.io/alexxit/go2rtc:latest go2rtc -config /config/go2rtc.yaml >/dev/null

if [ ! -d "$DATA/ha" ]; then
  # The user, the token and nothing that would act on the broker of the other one.
  mkdir -p "$DATA/ha/.storage" "$DATA/ha/www"
  for file in auth auth_provider.homeassistant onboarding core.uuid; do cp ".data/ha/.storage/$file" "$DATA/ha/.storage/"; done
  printf 'default_config:\n' > "$DATA/ha/configuration.yaml"
fi
podman rm -f kio-test-ha-cams >/dev/null 2>&1 || true
mkdir -p "$DATA/ha/custom_components/kio_bell"
cp doorbell/* "$DATA/ha/custom_components/kio_bell/"
grep -q kio_bell "$DATA/ha/configuration.yaml" || printf 'camera:\n  - platform: kio_bell\n' >> "$DATA/ha/configuration.yaml"
# As confirmed: a port from configuration.yaml is only on trial until somebody confirms it in the browser.
cat > "$DATA/ha/.storage/http" <<JSON
{"version": 2, "minor_version": 2, "key": "http", "data": {"pending": null, "yaml_migration_done": true, "stable": {
  "server_port": 8125, "server_host": ["127.0.0.1"], "cors_allowed_origins": [], "login_attempts_threshold": -1, "ip_ban_enabled": true,
  "ssl_profile": "modern", "use_x_frame_options": true, "created_at": "2026-01-01T00:00:00+00:00", "error": null, "error_message": null}}}
JSON
podman run -d --name kio-test-ha-cams --network host -e TZ=Europe/Berlin -v "$PWD/$DATA/ha:/config:Z" \
  ghcr.io/home-assistant/home-assistant:2026.12.4 >/dev/null
until curl -sf -o /dev/null "$HA/manifest.json"; do sleep 2; done

TOKEN=$(curl -sf -X POST "$HA/auth/token" --data-urlencode grant_type=refresh_token \
  --data-urlencode "refresh_token=$(cat .data/ha-token)" --data-urlencode "client_id=$CLIENT" |
  python3 -c 'import sys,json; print(json.load(sys.stdin)["access_token"])')
api() { curl -sSf --retry 8 --retry-all-errors --retry-delay 2 -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$@"; }
FLOWS=$HA/api/config/config_entries/flow
api "$HA/api/config/config_entries/entry" > "$DATA/entries.json"
# Home Assistant names each camera after the address, 127_0_0_1, 127_0_0_1_2 and so on, in this order.
have=$(grep -o '"domain": *"generic"' "$DATA/entries.json" | wc -l || true)
for name in cam1 cam2 cam3 cam4 cam5; do
  if [ "$have" -gt 0 ]; then have=$((have - 1)); continue; fi
  flow=$(api -X POST "$FLOWS" -d '{"handler":"generic"}' | python3 -c 'import sys,json; print(json.load(sys.stdin)["flow_id"])')
  api -X POST "$FLOWS/$flow" -d "{\"stream_source\":\"rtsp://127.0.0.1:8654/$name\",\"advanced\":{\"framerate\":2,\"verify_ssl\":false,\"rtsp_transport\":\"tcp\",\"authentication\":\"basic\"}}" > "$DATA/answer.json"
  api -X POST "$FLOWS/$flow" -d '{"confirmed_ok":true}' >> "$DATA/answer.json" || cat "$DATA/answer.json"
done
cameras() { api "$HA/api/states" | python3 -c 'import sys,json; print("\n".join(s["entity_id"]+" "+s["state"] for s in json.load(sys.stdin) if s["entity_id"].startswith("camera.")))'; }
until [ "$(cameras | wc -l)" -ge 7 ]; do sleep 1; done
cameras
