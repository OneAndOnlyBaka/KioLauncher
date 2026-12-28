# KioLauncher

**A home screen for the tablet on your wall or desk, made to work with
[Home Assistant](https://www.home-assistant.io/).** Free software, no Google services, no cloud.

![Home screen with large tiles](docs/img/home.png)

A tablet used as a smart-home panel usually ends up with a kiosk browser, the Home Assistant
companion app, an alarm clock app and a SIP client, each with its own idea of who owns the screen.
KioLauncher is one app that does those jobs together: it shows your dashboard, starts the few apps
the tablet is there for, wakes you in the morning, answers the door, and lets Home Assistant switch
and dim the display and ask you questions.

> **Honest status:** this is one person's project. It runs on one tablet and one small smart display
> and has not been tried on others. See
> [what it cannot do](#what-it-cannot-do-yet) before you plan around it.

## What you get

| | |
|---|---|
| ![Black Forest clock](docs/img/clock-forest.png) | **A rest screen worth looking at.** [Eight clocks](#eight-clocks), among them a Black Forest shield clock in a thicket where animals pass and the woods take on the weather Home Assistant reports. Or a dashboard that is shown live but cannot be touched. |
| ![Photos on a table with a newspaper and a pocket watch](docs/img/clock-photos.png) | **A photo frame.** Prints of your photos fall onto a table, with place and date on the white border, beside a newspaper with date, weather and news and a pocket watch. The photos come from a folder on the tablet, an album in Home Assistant, or your phone. |
| ![Message with answers](docs/img/message.png) | **Questions from Home Assistant.** Cards with answer buttons, shown over whatever app is running and over the lock. Your answer triggers an automation. |
| ![Alarms and timers](docs/img/alarms.png) | **A real alarm clock.** Alarms by weekday or date that ring without network, with a tone or with a radio station or playlist from Music Assistant. If the music does not come, the tone rings. |
| ![Door call](docs/img/call-active.png) | **The door intercom on the panel.** An optional SIP phone app: a call from the door shows as a card, and buttons send the codes that open the door or switch the light. |

**Home Assistant**

- The tablet appears there as a device by itself, over MQTT with discovery: its display as a dimmable
  light, a lock, alarms, timers and nearly every setting. Nothing to install in Home Assistant.
- Your dashboard is embedded as a page. Home Assistant can bring a view to the front, such as the door
  camera when the bell rings.
- Sensors without the companion app: light, proximity, battery, Wi-Fi, and motion by the front camera,
  whose pictures are compared on the tablet and never stored or sent.

**Waking up and falling asleep**

- **Vacation** pauses the alarms you choose from a first to a last day, at the tablet or from Home Assistant.
- **Oversleep protection** gets loud and comes back if nobody gets up.
- Home Assistant can create alarms and choose what each one wakes with.
- **Sleep timer:** stops music and films and returns to the start page. Ordinary timers, several at once.
- **Dimming that suits a bedroom:** darker than the panel's own minimum, by idle time, at night, by the light in the room.

**Music, films and voice**

- A **quick panel**, one swipe from the top edge, shows what plays, with previous, play or pause, and next.
- **Films stop, music goes on** when you leave an app for the launcher.
- **Voice assistant:** Home Assistant's Assist by button, by automation or by a wake word the tablet recognises
  itself. Announcements are spoken or played on the tablet.

**Setup and everyday use**

- **Setup by browser:** nearly all settings, photos and the backup, on an encrypted page the tablet offers when you ask it to.
- **Backup** of settings, tiles and alarms to a file, for the same or another tablet.
- **A pattern lock** that keeps guests and children out, with messages, alarms and calls still answerable.
- Works without ADB through Android's accessibility service, or with ADB by one script.
- Eight languages, 12 and 24 hour clocks, seven colour schemes, icon packs.

Every function is described in the [user guide](docs/user-guide.md).

### Eight clocks

| | | | |
|---|---|---|---|
| ![Black Forest](docs/img/clock-forest.png) Black Forest | ![Photos](docs/img/clock-photos.png) Photos | ![Seventies](docs/img/clock-seventies.png) 70s alarm clock | ![Radio alarm](docs/img/clock-radio.png) Radio alarm |
| ![Flip](docs/img/clock-flip.png) Flip | ![Digital](docs/img/clock-digital.png) Digital | ![Analogue](docs/img/clock-analog.png) Analog | ![Minimal](docs/img/clock-minimal.png) Minimal |

## Is it for you?

**Yes**, if your tablet is more than a picture frame for a dashboard: if it also starts apps,
should wake you, ring when somebody is at the door, or run without Google services.

**Probably not**, if all you want is a dashboard that fills the screen. A kiosk browser such as
Fully Kiosk Browser or WallPanel does that with less setup and far more hardware behind it.

## What it cannot do yet

- **Tested on one tablet** (Android 17, landscape). It also runs on a small smart display with
  LineageOS 18.1 (Android 11) as a bedside clock, where only parts have been tried. Android 12 to 16 and portrait should work but have not been tried. Tablets differ; expect to find things.
- **No app store.** The APKs are on the [Releases](https://github.com/OneAndOnlyBaka/KioLauncher/releases) page.
  Installing with Obtainium has been tried on two devices, updating not yet.
- **The telephone** has been tested against Asterisk in a container, not with a FRITZ!Box, another
  telephone system or a real door intercom. No video. On the test tablet, echo is handled by
  letting only one side be heard at a time.
- **Pausing a film** when its app is left has been tried with small test apps, not with a streaming
  service, and guesses what is a film where the app does not say.
- **The sleep timer** has been tried in an emulator with one music player. Apps that do not react to being paused
  play on. **Backup** and the insisting alarm have been tried in the emulator only as well.
- **The photo frame** has been checked in an emulator with JPEG pictures made for it, not with HEIC or with originals
  from a phone.
- **The wake word** knows three English phrases and has been tried with a computer voice, not yet
  measured with people, distance and noise.
- **Encrypted MQTT** has been tested only with a broker certificate of its own, accepted at the
  tablet. **Device owner mode** is implemented and untested.
- **Security depends on your broker.** MQTT messages are not signed: whoever may publish to the
  tablet's topics can command it, press its door buttons and, if you allow it, unlock it. Secrets, the Home
  Assistant address, the door intercom's number and codes, and starting or answering calls are
  kept out of its reach. Read the
  [known security problems](docs/security.md) and what to do about them.
- **The translations** other than English and German are machine-made and unreviewed.

## Problems, ideas, reports

Something does not work, or you miss something? Please
[open an issue](https://github.com/OneAndOnlyBaka/KioLauncher/issues/new/choose). Reports from other
tablets are welcome too, both of what works and of what does not; please name the device and its
Android version. Issues are public: leave out passwords, tokens and addresses.

Report **security problems** privately, with
["Report a vulnerability"](https://github.com/OneAndOnlyBaka/KioLauncher/security/advisories/new).

## Documentation

| | |
|---|---|
| [Quickstart](docs/quickstart.md) | From the APK to a panel Home Assistant can switch, in about fifteen minutes |
| [User guide](docs/user-guide.md) | Every function and setting, with pictures, limits and troubleshooting |
| [Home Assistant guide](docs/homeassistant.md) | Entities, MQTT topics, example automations |
| [Software architecture](docs/architecture.md) | How it is built, with diagrams, and why; what protects the tablet |
| [Known security problems](docs/security.md) | What is a problem today, who can use it, what to do about it |
| [Privacy](docs/privacy.md) | What the panel learns about the people around it and where that goes |

## Requirements

- A tablet with Android 11 or newer (LineageOS 18.1 and up).
- Home Assistant with the MQTT integration and a broker.
- Optional: [Squeezelite](https://f-droid.org/packages/org.lyrion.squeezelite/) from F-Droid and
  Music Assistant for music; an Assist pipeline for the voice assistant; a SIP telephone system
  for the door intercom.

## Getting it and keeping it up to date

The [Releases](https://github.com/OneAndOnlyBaka/KioLauncher/releases) page has the APKs of the launcher and of the
optional phone app. [Obtainium](https://github.com/ImranR98/Obtainium) can install them from there and tell you
about updates, without an app store. With Obtainium on the tablet, these links add the apps to it:

- [Add the launcher to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.oneandonlybaka.kiolauncher%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FOneAndOnlyBaka%2FKioLauncher%22%2C%22author%22%3A%22OneAndOnlyBaka%22%2C%22name%22%3A%22KioLauncher%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22KioLauncher-v%5C%22%7D%22%7D)
- [Add the phone app to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.oneandonlybaka.kiolauncher.phone%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FOneAndOnlyBaka%2FKioLauncher%22%2C%22author%22%3A%22OneAndOnlyBaka%22%2C%22name%22%3A%22KioLauncher%20Phone%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22KioLauncher-Phone%5C%22%7D%22%7D)

Both ways are explained in the [quickstart](docs/quickstart.md#1-get-the-app). Or [build it yourself](#building).

## Building

You need JDK 21 and the Android SDK (platform 37.2, build tools 37.0.0).

```sh
./gradlew test assembleDebug
```

The launcher is written to `app/build/outputs/apk/debug/`, the optional phone app to
`phone/build/outputs/apk/debug/`. A release build is signed if the environment variables
`KIO_KEYSTORE_FILE`, `KIO_KEYSTORE_PASSWORD`, `KIO_KEY_ALIAS` and `KIO_KEY_PASSWORD` are set; both
apps must be signed with the same key.

`dev/` holds a test backend in containers (Podman or Docker Compose): an MQTT broker, Home
Assistant, Music Assistant and speech services, all bound to localhost. `dev/setup-asterisk.sh`
adds a telephone system for tests.

## Licence

KioLauncher is free software under the [GNU General Public License](LICENSE), version 3 or (at your
option) any later version. It comes without any warranty.

The libraries it is built with are listed in [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md) and,
with their exact versions, in the app under Settings → About → Open-source licences.

KioLauncher is an independent project. It is not affiliated with or endorsed by Home Assistant,
Music Assistant or the makers of the apps it starts.
