---
name: doc-screenshots
description: Take or refresh the screenshots in docs/img for the README and the guides - English interface, no logos of other apps, tablet restored afterwards. Use when documentation needs new pictures or the look of a screen changed.
---

# Screenshots for the documentation

Uses the tablet skill (`. .claude/skills/tablet/tablet.sh`) and, for the call pictures, the
test-backend skill.

## Rules

- **No icons or logos of other makers' apps in the repo.** The user's tiles are streaming and
  messenger apps; replace them for the pictures with system apps (music, gallery, camera,
  calendar, clock, calculator, files) and put the user's tiles back afterwards. List candidates
  with `adb shell cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER`.
- **Look at the status bar.** During a call Android shows it with the icons of other apps' notifications: paint these over.
- **No logo of Home Assistant.** Of its interface only the forms and the page of our integration are shown, with made-up
  names, addresses from `192.0.2.0/24` and a code that is over. The test dashboard shows Home Assistant's own page with its
  logo: leave the dashboard out or ask the user for a kiosk view.
- **Nothing private:** no addresses, device ids, serials, user names, tokens. The areas
  Connection, Home screen and Telephone show addresses; use another area. Look at every picture
  before it is added.
- **English**, 24-hour clock: `lang en-GB null`. Texts the user typed (door buttons, numbers to
  call, alarm names) are German: set English ones for the pictures and restore them.
- Pictures go to `$KIO_SHOTS` first and are copied to `docs/img/` only after viewing.

## Procedure

```bash
. .claude/skills/tablet/tablet.sh; export KIO_SHOTS=<scratchpad>/d; mkdir -p "$KIO_SHOTS"
save_config "$KIO_SHOTS/before.json"
wake; lang en-GB null
pub config/set '{"tiles":[…system apps…]}'
# Door buttons ("Front door=#1", "Garage=#2", "Light=#3") and call targets ("Kitchen=600", "Office=601") are
# tablet-only: enter them in Settings → Telephone on the screen, and put the old ones back there afterwards.
pub alarm/set '{"id":"doc1","name":"Work","time":"06:45","days":["mon","tue","wed","thu","fri"],"enabled":true}'
```

| File | How to get there |
|---|---|
| `home.png` | `tiles` |
| `clock-<style>.png` | `clock forest` … for all eight styles; `photos` needs pictures made for this (no private photos, nothing with a logo), uploaded on the setup page or in a folder |
| `clock-items.png` | Four clocks at half size on one picture, each with three items sent to `clock/item` (`docs/homeassistant.md`, Items on the clock); remove them by `id` afterwards |
| `lock-pattern.png` | `clock forest`, tap the clock, wait one second (later the pad fades) |
| `message.png` | On a clock, so that no app icons show: two `pub notify`, one of them with `progress`, each with a title, a text and two actions; remove them with the same ids and an empty message |
| `cameras.png` | A `notify` with three cameras of the test Home Assistant, a countdown and two answers. The cameras show generated pictures (`-loop 1 -i picture.png` in `dev/.data/cameras/mediamtx.yml`; put the file back afterwards), never a real camera |
| `quick-panel.png` | Swipe down from the top edge on the start page. What plays is invented: `POST /api/states/media_player.kitchen` in the test Home Assistant and `player_entity` |
| `home-timers.png` | two `pub timer/set`, then `tiles` |
| `alarms.png` | tap **Alarm** in the head line |
| `call-ringing.png`, `call-active.png` | door call from the test backend, then `pub call/command answer` |
| `settings.png` | the gear in the head line, `lpat $PAD`, then the area **Rest screen and clock** (no addresses in it) |
| `edit.png` | tap the pencil in the head line; leave with **Done** |
| `video.jpg` | Not a screenshot: the thumbnail of the demo video (own clocks, made-up photos) at 960 × 540 with a "Watch demo" button drawn on it |

The head-line buttons move with the language and with what is shown: take their coordinates from
the `home` screenshot, not from an older run.

View the pictures as contact sheets (PIL, three across) rather than one by one.

## Afterwards

```bash
restore_config "$KIO_SHOTS/before.json"; pub alarm/set '{"id":"doc1","delete":true}'
pub timer/command '{"command":"cancel_all"}'; lang "" null; tiles
same_config "$KIO_SHOTS/before.json"        # must say "config identical"
```

Check with one screenshot that the tablet shows the user's tiles in the user's language and is
not left in edit mode. Then copy the chosen pictures to `docs/img/`, check that every image the
Markdown files name exists, and scan the docs for private details before committing:

```bash
grep -rnE "192\.168\.|10\.0\.|/home/|@gmail|$KIO_DEVICE_ID|$KIO_SERIAL" README.md docs/*.md
```
