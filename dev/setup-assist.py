# SPDX-License-Identifier: GPL-3.0-or-later
"""Runs inside the Home Assistant test container (it has aiohttp):
    podman exec -i -e TOKEN=<access token> kio-test-ha python3 - < dev/setup-assist.py
Adds the three Wyoming services and Music Assistant from compose.yaml, creates a German voice pipeline that uses them
and makes it the preferred one. With NEW_TOKEN=1 it also prints a long-lived access token for the tablet."""
import asyncio
import json
import os

import aiohttp

HA = "http://127.0.0.1:8123"
TOKEN = os.environ["TOKEN"]
SERVICES = {"whisper": 10300, "piper": 10200, "openwakeword": 10400}


async def main():
    headers = {"Authorization": f"Bearer {TOKEN}"}
    async with aiohttp.ClientSession(headers=headers) as http:
        entries = await (await http.get(f"{HA}/api/config/config_entries/entry")).json()
        present = {e["title"].lower() for e in entries if e["domain"] == "wyoming"}
        for host, port in SERVICES.items():
            if any(host in title for title in present):
                continue
            flow = await (await http.post(f"{HA}/api/config/config_entries/flow", json={"handler": "wyoming"})).json()
            done = await (await http.post(f"{HA}/api/config/config_entries/flow/{flow['flow_id']}", json={"host": host, "port": port})).json()
            print("wyoming", host, done.get("type"), done.get("title") or done.get("errors"))
        # Music Assistant from compose.yaml: gives the tablet's Squeezelite player a media_player entity.
        if not any(e["domain"] == "music_assistant" for e in entries):
            flow = await (await http.post(f"{HA}/api/config/config_entries/flow", json={"handler": "music_assistant"})).json()
            done = await (await http.post(f"{HA}/api/config/config_entries/flow/{flow['flow_id']}", json={"url": "http://kio-test-ma:8095"})).json()
            print("music_assistant", done.get("type"), done.get("title") or done.get("errors"))
        await asyncio.sleep(5)

        async with http.ws_connect(f"{HA}/api/websocket") as ws:
            await ws.receive_json()
            await ws.send_json({"type": "auth", "access_token": TOKEN})
            await ws.receive_json()
            counter = 0

            async def call(payload):
                nonlocal counter
                counter += 1
                await ws.send_json({"id": counter, **payload})
                while True:
                    message = await ws.receive_json()
                    if message.get("id") == counter and message["type"] == "result":
                        return message

            states = await (await http.get(f"{HA}/api/states")).json()

            def entity(domain, prefer):
                found = [s["entity_id"] for s in states if s["entity_id"].startswith(domain + ".")]
                return next((e for e in found if prefer in e), found[0] if found else None)

            stt, tts, wake = entity("stt", "whisper"), entity("tts", "piper"), entity("wake_word", "openwakeword")
            print("engines:", stt, tts, wake)
            listed = (await call({"type": "assist_pipeline/pipeline/list"}))["result"]
            pipeline = next((p for p in listed["pipelines"] if p["name"] == "Kio Test"), None)
            fields = {
                "name": "Kio Test", "language": "de",
                "conversation_engine": "conversation.home_assistant", "conversation_language": "de",
                "stt_engine": stt, "stt_language": "de",
                "tts_engine": tts, "tts_language": "de_DE", "tts_voice": None,
                "wake_word_entity": wake, "wake_word_id": "okay_nabu",
            }
            if pipeline is None:
                saved = await call({"type": "assist_pipeline/pipeline/create", **fields})
            else:
                saved = await call({"type": "assist_pipeline/pipeline/update", "pipeline_id": pipeline["id"], **fields})
            print("pipeline:", saved.get("success"), saved.get("error"))
            pipeline = saved["result"]
            preferred = await call({"type": "assist_pipeline/pipeline/set_preferred", "pipeline_id": pipeline["id"]})
            print("preferred:", preferred.get("success"), pipeline["id"])
            if os.environ.get("NEW_TOKEN"):
                token = await call({"type": "auth/long_lived_access_token", "client_name": f"KioLauncher test {os.urandom(2).hex()}", "lifespan": 365})
                print("LLAT=" + token["result"])


asyncio.run(main())
