---
name: test-backend
description: The test backend for KioLauncher in Podman containers on this machine - MQTT broker, Home Assistant, Music Assistant, speech services and an Asterisk telephone system with a stand-in door intercom. Use when starting or checking the containers, placing test calls to the tablet, testing door codes, measuring echo, or when the tablet cannot reach the backend.
---

# Test backend in containers

KioLauncher is tested against its **own** containers, never against the user's real Home
Assistant, broker, router or telephone system, and never against containers of other projects
(anything not named `kio-test-*` is not ours: do not use, stop or change it). Switching the tablet
to the real installation happens only when the user says so. Do not sign in to Home Assistant
Cloud with the user's account.

Podman is installed, Docker is not.

| Container | What | Reachable at |
|---|---|---|
| `kio-test-mqtt` | Mosquitto, user `kio` / `kio-test` | 127.0.0.1:1884 |
| `kio-test-ha` | Home Assistant | 127.0.0.1:8124 |
| `kio-test-ma` | Music Assistant | Slimproto 3483, 8098 |
| `kio-test-whisper`, `-piper`, `-wakeword` | Wyoming speech services | inside the compose network |
| `kio-test-asterisk` | Telephone system, **host network** | SIP 5160 (UDP/TCP), RTP 10200–10249 |

| `kio-test-ha-cams` | A second Home Assistant with five cameras, **host network**, same user and token | 127.0.0.1:8125, WebRTC 18555 |
| `kio-test-bell` | A doorbell that takes sound: `camera.test_bell_direct`, `camera.test_bell`, **host network** | go2rtc 127.0.0.1:1994, WebRTC 8558 |
| `kio-test-rtsp` | The cameras: `cam1`–`cam5`, and `door` with user `door` / `kio-door` | RTSP 127.0.0.1:8654 |

Start and set up: `dev/compose.yaml`, then `dev/setup-ha.sh`, `dev/setup-ma.py`,
`dev/setup-assist.py`; the telephone system with `dev/setup-asterisk.sh`. Tokens and passwords
made for the tests live only in `dev/.data/` (ignored by git). Never print them.

The three for cameras come from `dev/setup-cameras.sh` (with `lan` the RTSP server is open to the network) and are removed afterwards: they keep several
video encoders busy while a stream is shown. The WebView of the emulator (version 83) has no H.264 for WebRTC and go2rtc sends no VP8, so there streams come over HLS.
Before placing a test call look at `pjsip show contacts`: the account `tablet` may belong to a real tablet, which then rings.

For encrypted MQTT, `dev/setup-mqtt-tls.sh` starts `kio-test-mqtt-tls` (TLS only, home-made
certificate, 127.0.0.1:8884, same user) and prints the certificate's fingerprint; forward 8884 as
well, set port and TLS in the launcher's settings, and put both back and remove the container
afterwards.

`mosquitto_pub`/`mosquitto_sub` exist only inside the broker container
(`podman exec kio-test-mqtt …`); the tablet skill wraps them.

## How the tablet reaches it

Everything except the telephone goes through ADB forwards, which a tablet restart drops:

```bash
adb -s $KIO_SERIAL reverse --list
for p in 8124 1884 3483 8098; do adb -s $KIO_SERIAL reverse tcp:$p tcp:$p; done
```

Speech does not pass ADB forwards, so the telephone uses the machine's address in the home
network; that address is in `CLAUDE.local.md`.

## Voice tests without speaking

Debug builds take the file `assist-test.pcm` (16 kHz, mono, 16 bit, no header) in the launcher's
external files folder as the microphone, from its start each time a recording begins, then silence.
Piper makes the sentences: `POST /api/tts_get_url` at the test Home Assistant, then `ffmpeg -ar 16000
-ac 1 -f s16le`. On the emulator the file needs the app's owner and `chcon
u:object_r:media_rw_data_file:s0`, or the launcher silently uses the real microphone. Delete it
afterwards. The computer voice is recognised with "Okay Nabu" and "Hey Mycroft", not with "Hey Jarvis".

## Telephone tests

Accounts `tablet` and `door`. Numbers in context `kio`:

| Number | Does |
|---|---|
| 600 | Echo |
| 601 | Tone |
| 602 | Records ten seconds to `dev/.data/asterisk/recordings/tablet.wav` |
| 603 | Reads key tones back |
| 20 | Stand-in door intercom: logs `answered`, `#X`, `hung up` to `dev/.data/asterisk/recordings/gateway.txt` |
| 21 | A second one, which logs to `gateway2.txt`; it rings with `Local/doorcall2@kio-incoming extension s@kio-gateway2` |
| 604 | Rings and is never answered |
| 605 | Answered after three seconds by a real second party: for handing calls on (600 and 601 never report that they were reached) |

```bash
ast() { podman exec kio-test-asterisk asterisk -rx "$1"; }
ast "channel originate Local/doorcall@kio-incoming extension s@kio-gateway"   # the door rings at the tablet (caller id 20)
ast "channel originate PJSIP/tablet application Echo"                          # another caller
```

Context `kio-incoming` also has `tone`, `keys`, `loop` and `bursts`; `bursts` records
`bursts-tx.wav` and `bursts-rx.wav` for comparing what was sent with what came back (echo).

- **Delete `gateway.txt` before a test; do not create it empty.** A file made from outside is not
  writable for Asterisk and the log stays empty.
- After editing `dev/asterisk/extensions.conf`: copy it to `dev/.data/asterisk/etc/extensions.conf`
  and run `ast "dialplan reload"`.
- Commands to the tablet go over MQTT: `pub call/command answer|hangup|decline|hold|resume|swap|door`
  or JSON such as `{"command":"door","button":"Garage"}`, `{"command":"dial","number":"600"}`.
- A third caller gets "busy" by design.

## Measuring whether the microphone is open

"The microphone is off" is a claim to measure, not to read from the code. Record what the far end
receives and compare it with an ordinary call:

```bash
R=dev/.data/asterisk/recordings
# 1. The call in question, to 602 (records ten seconds to $R/tablet.wav). For the door button:
#    set the door number to 602 on the tablet's screen, `pub call/command door`, wait 15 s.
# 2. A control with the microphone open: a call that records, answered by touch on the tablet.
ast "channel originate PJSIP/tablet application Record /recordings/control.wav,0,6,kq"
python3 .claude/skills/test-backend/wav_level.py $R/tablet.wav $R/control.wav
```

RMS 0 against an RMS around a hundred is the answer; no sound source is needed, the room's noise
is enough. Put the door number back and delete `control.wav`.

## Intercom tests

The blueprints go to `dev/.data/cameras/ha/blueprints/automation/kiolauncher/`, the key files of all panels together to
`custom_templates/kiolauncher.jinja` there. A second panel is the emulator, or a script that speaks the protocol with WebRTC (`aiortc`). What the
door hears is in `dev/.data/cameras/bell/back.al`; silence there while nobody has answered, and while the microphone is off, is the proof. The door takes one speaker.
The telephone account `tablet` may ring a real tablet: sign in as `door` to try a telephone call beside the intercom.

## When something does not connect

1. `podman ps --filter name=kio-test` – are the containers up?
2. `adb reverse --list` – are the forwards there?
3. `topic availability` – does the broker see the launcher as `online`?
4. On Android 17 the launcher and the phone app need the permission
   `android.permission.ACCESS_LOCAL_NETWORK`; without it LAN connections just time out.
5. Some ROMs give newly installed apps no network at all until it is allowed per app.
