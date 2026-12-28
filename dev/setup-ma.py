#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Prepares the Music Assistant test container (see compose.yaml) for the tablet:
enables the Squeezelite player provider, adds /media as a local music library and makes
stream addresses point to 127.0.0.1:8098, which the tablet reaches through `adb reverse`.
Safe to run again. Usage: dev/setup-ma.py [command [json-args]] to call the API directly."""
import json
import sys
import time
import urllib.request

API = "http://127.0.0.1:8095/api"


def ma(command, **args):
    body = json.dumps({"message_id": "1", "command": command, "args": args}).encode()
    request = urllib.request.Request(API, data=body, headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(request, timeout=60) as response:
        text = response.read().decode()
    return json.loads(text) if text.strip() else None


def main():
    if len(sys.argv) > 1:
        print(json.dumps(ma(sys.argv[1], **json.loads(sys.argv[2] if len(sys.argv) > 2 else "{}")), indent=1))
        return
    ma("config/core/save", domain="streams", values={"publish_ip": "127.0.0.1", "bind_ip": "0.0.0.0", "bind_port": 8098})
    present = {p["domain"] for p in ma("config/providers")}
    if "squeezelite" not in present:
        ma("config/providers/save", provider_domain="squeezelite", values={})
    if "filesystem_local" not in present:
        ma("config/providers/save", provider_domain="filesystem_local", values={"path": "/media"})
    time.sleep(5)
    for provider in ma("config/providers"):
        if provider["domain"] in ("squeezelite", "filesystem_local"):
            print(provider["domain"], "error:", provider["last_error"])
    print("players:", [(p["name"], p["available"]) for p in ma("players/all")])
    print("If the stream port was changed just now, restart the container once: podman restart kio-test-ma")


if __name__ == "__main__":
    main()
