---
name: tablet
description: Drive KioLauncher on the test tablet over ADB and MQTT - install a build, send commands, take screenshots, switch language, check for crashes, restore the tablet afterwards. Use whenever something has to be tried, looked at or measured on the device (UI checks, stress tests, requests to test something or to look at it on the tablet, screenshots).
---

# Working on the test tablet

Load the helpers first. They need `.claude/local.env` with `KIO_SERIAL` and `KIO_DEVICE_ID`
(ignored by git; if it is missing, ask for the values or read them from `adb devices` and the
launcher's settings).

```bash
. .claude/skills/tablet/tablet.sh
export KIO_SHOTS=<session scratchpad>     # screenshots never go into the repo by accident
```

Shell state does not survive between Bash calls: source the file at the start of every call.

| Helper | Does |
|---|---|
| `install`, `install_phone` | Installs the debug APK; `install` waits for the restart and unlocks |
| `pub <topic> <payload>` | Publishes below `kiolauncher/<id>/`, e.g. `pub set/show apps` |
| `state <key>`, `topic <topic>` | Reads one retained state or topic |
| `listen <topic> [s]` | Prints what arrives on a topic that is not retained (`config/error`); start it in the background before publishing |
| `shot <name>` | Screenshot to `$KIO_SHOTS/<name>.png`; read it with the Read tool |
| `tiles`, `clock <style>` | Unlock and go to the tiles; show a clock style |
| `tap x y`, `ftap x y`, `draw …`, `lpat $PAD`, `typ <text>` | Touches, a touch as a finger makes it, gestures, the test pattern, text input |
| `retype <n> <text>`, `keys_away` | Replace the focused field's `n` characters; close the keyboard without leaving the page |
| `lang <tag> <12\|24\|null>` | Per-app language and hour format; `lang "" null` restores |
| `save_config f`, `restore_config f`, `same_config f` | Remember, restore and compare the remote settings |
| `health` | Pid, crashes, ANRs, memory |

Useful commands over MQTT are listed in `docs/homeassistant.md`. The telephone needs the
test-backend skill.

## Rules that cost hours when broken

- **Never `am force-stop` the launcher.** Android then switches its accessibility service off, and
  display-off and the lock stop working. The phone app may be force-stopped.
- **Never start apps with `monkey`.** It resets the rotation to portrait. Use `start pkg/activity`.
  If the rotation is wrong: `settings put system user_rotation 3`, `accelerometer_rotation 0`.
- **Do not trust `dump`.** It often returns the previous screen ("null root node") and never sees
  cards drawn over other apps. It also switches the launcher's accessibility service off for a moment: the settings
  then show a warning that moves what is below it, so its coordinates are wrong there. Decide from a screenshot.
- **Wait before tapping.** Scrolling keeps moving after a swipe: wait two seconds, take
  coordinates from a fresh screenshot. A tap that hits a text field opens the keyboard; close it
  with back. The settings save by themselves: a switch at once, text 1.5 s after the last key or on
  leaving. A layout shifts when an option appears (the forest colour row), so take a new
  screenshot after every change before the next tap.
- **Tap new buttons and fields with `ftap` as well.** `tap` sends a touch without any movement, which no finger
  does. A dialog whose dimmed layer consumed the movement once passed every `tap` and could hardly be used by hand.
  A layer that is to keep touches from what lies beneath takes them without consuming: `.pointerInput(Unit) {}`.
- `pub set/show clock` locks the panel when the pattern lock is on. Send `pub set/lock UNLOCK`.
- After `install` the launcher needs about nine seconds and comes back locked.
- A restart of the tablet drops the `adb reverse` forwards (check with `adb reverse --list`).
- Read states with `state`/`topic` (they end by themselves). Never wrap `mosquitto_sub` in
  `sh -c "timeout …"` inside the container.
- Several screenshots at once: paste them into one contact sheet with PIL and read that, instead
  of reading each picture.

## Settings that only the tablet may change

Some settings cannot be set over MQTT on purpose (the Home Assistant address, the broker and its
TLS and accepted certificate, the door intercom's number and codes, whom the panel offers to call, the switches "Home Assistant
may unlock" and "…may start and answer calls", the pattern). To test them, change them on the
screen and put them back on the screen:

- "Einstellungen" in the head line asks for the pattern first: `tap` it, wait two seconds,
  `lpat $PAD`, then tap the area in the left menu. A locked tablet shows the clock, or the dashboard if that was open: tap it once
  to get the pattern pad.
- The keyboard floats over the page and does not move the layout. Close it with `keys_away`;
  **back leaves the settings**. A call card can end up underneath the keyboard.
- A text or number: `tap` the field, `retype <old length> <new>`, wait three seconds for the save,
  then read `topic config` to see that it arrived.
- `install` and `tiles` unlock with `set/lock UNLOCK`. That does nothing while "Home Assistant
  may unlock" is off: then unlock with the pattern.
- `same_config` compares everything that is in `config`, tablet-only values included, so it is
  still the check that all is back. The two switches and the accepted certificate are not in
  `config`: check them by what they do (`UNLOCK` unlocks, `dial` is refused).

## Checking a refusal

A value the launcher refuses is not stored and is reported once on `config/error`, which is not
retained. Look at both: `listen config/error 6 > f &`, publish, `wait`, read the file; then
`topic config` to see that nothing changed. Test the way around as well (the same value through
`set/<key>`, an empty value first, the value split over two messages).

## Leave the tablet as you found it

Before a test that changes settings: `save_config "$KIO_SHOTS/before.json"`. Afterwards restore
what you changed and say so in the report:

- language and hour format: `lang "" null`
- tiles: `restore_config "$KIO_SHOTS/before.json"`, then `same_config …` (call targets are set at the tablet only: put them back on the screen)
- anything changed on the screen (see above): back on the screen, then `same_config …`
- extra `adb reverse` forwards and extra test containers you started
- clock style, test alarms (`pub alarm/set '{"id":"…","delete":true}'`), timers
  (`pub timer/command '{"command":"cancel_all"}'`), open message cards (same `id`, empty `message`)
- brightness, volumes, display timeout if touched
- leave edit mode and the settings; end on the tiles, unlocked, and check with one screenshot

Do not change Android settings of the tablet beyond what a test needs without asking, and never
set the device owner without the user's explicit approval.

## What to report

Say what was actually looked at and what was not. "Built and installed" is not "checked". Name
screens that were not viewed and anything left changed on the tablet.
