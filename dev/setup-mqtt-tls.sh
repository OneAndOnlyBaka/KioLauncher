#!/usr/bin/env bash
# Starts a second test broker that speaks TLS only, with a certificate it made itself, as a
# broker at home usually has. For testing the launcher's encrypted connection and its
# "Trust this certificate". Reachable at 127.0.0.1:8884, same user as the plain test broker.
# Prints the certificate's SHA-256 fingerprint to compare with what the tablet shows.
# Stop it with: podman rm -f kio-test-mqtt-tls
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p .data/mqtt-tls
if [ ! -s .data/mqtt-tls/server.crt ]; then
  openssl req -x509 -newkey rsa:2048 -nodes -days 3650 -subj "/CN=kio-test-broker" \
    -keyout .data/mqtt-tls/server.key -out .data/mqtt-tls/server.crt 2>/dev/null
  # Mosquitto runs as its own user inside the container and must be able to read the key.
  chmod 644 .data/mqtt-tls/server.key
fi
cat > .data/mqtt-tls/mosquitto.conf <<'CONF'
listener 8883
certfile /tls/server.crt
keyfile /tls/server.key
allow_anonymous false
password_file /tmp/passwd
persistence false
log_dest stdout
CONF
podman rm -f kio-test-mqtt-tls >/dev/null 2>&1 || true
podman run -d --init --name kio-test-mqtt-tls -p 127.0.0.1:8884:8883 \
  -v "$PWD/.data/mqtt-tls:/tls:ro,Z" docker.io/library/eclipse-mosquitto:2.0.20 \
  sh -c "mosquitto_passwd -b -c /tmp/passwd kio kio-test && chown mosquitto:mosquitto /tmp/passwd && chmod 0600 /tmp/passwd && exec mosquitto -c /tls/mosquitto.conf" >/dev/null
openssl x509 -in .data/mqtt-tls/server.crt -noout -fingerprint -sha256
