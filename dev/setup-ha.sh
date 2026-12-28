#!/usr/bin/env bash
# One-time setup of the test Home Assistant from compose.yaml:
# creates the test user, finishes onboarding and connects HA to the test broker.
# Throwaway test credentials; the instance is only reachable on 127.0.0.1.
set -euo pipefail
cd "$(dirname "$0")"
HA=http://127.0.0.1:8124
CLIENT=http://127.0.0.1:8124/
USER=kio
PASS=kio-test
TOKEN_FILE=.data/ha-token

until curl -sf -o /dev/null "$HA/manifest.json"; do echo "waiting for Home Assistant…"; sleep 3; done

if curl -sf "$HA/api/onboarding" | grep -q '"step":"user","done":false'; then
  code=$(curl -sf -X POST "$HA/api/onboarding/users" -H 'Content-Type: application/json' \
    -d "{\"client_id\":\"$CLIENT\",\"name\":\"Kio Test\",\"username\":\"$USER\",\"password\":\"$PASS\",\"language\":\"de\"}" \
    | python3 -c 'import sys,json; print(json.load(sys.stdin)["auth_code"])')
  curl -sf -X POST "$HA/auth/token" --data-urlencode grant_type=authorization_code \
    --data-urlencode "code=$code" --data-urlencode "client_id=$CLIENT" \
    | python3 -c 'import sys,json; print(json.load(sys.stdin)["refresh_token"])' > "$TOKEN_FILE"
  chmod 600 "$TOKEN_FILE"
  echo "created test user '$USER'"
fi

access() {
  curl -sf -X POST "$HA/auth/token" --data-urlencode grant_type=refresh_token \
    --data-urlencode "refresh_token=$(cat "$TOKEN_FILE")" --data-urlencode "client_id=$CLIENT" \
    | python3 -c 'import sys,json; print(json.load(sys.stdin)["access_token"])'
}
AUTH="Authorization: Bearer $(access)"

for step in core_config analytics; do
  curl -s -o /dev/null -X POST "$HA/api/onboarding/$step" -H "$AUTH" -H 'Content-Type: application/json' -d '{}' || true
done
curl -s -o /dev/null -X POST "$HA/api/onboarding/integration" -H "$AUTH" -H 'Content-Type: application/json' \
  -d "{\"client_id\":\"$CLIENT\",\"redirect_uri\":\"$CLIENT\"}" || true

if ! curl -sf "$HA/api/config/config_entries/entry" -H "$AUTH" | grep -q '"domain":"mqtt"'; then
  flow=$(curl -sf -X POST "$HA/api/config/config_entries/flow" -H "$AUTH" -H 'Content-Type: application/json' \
    -d '{"handler":"mqtt","show_advanced_options":false}' | python3 -c 'import sys,json; print(json.load(sys.stdin)["flow_id"])')
  curl -s -X POST "$HA/api/config/config_entries/flow/$flow" -H "$AUTH" -H 'Content-Type: application/json' \
    -d "{\"broker\":\"mqtt\",\"port\":1883,\"username\":\"kio\",\"password\":\"kio-test\",\"other_settings\":{\"set_client_cert\":false,\"set_ca_cert\":\"off\"}}" \
    | python3 -c 'import sys,json; d=json.load(sys.stdin); print("mqtt integration:", d.get("type"), d.get("errors") or "")'
fi
echo "Home Assistant test instance ready at $HA (user '$USER')"
