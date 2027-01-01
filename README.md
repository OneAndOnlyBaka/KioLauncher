# KioLauncher

**A home screen for the tablet on your wall or desk, made to work with
[Home Assistant](https://www.home-assistant.io/).** Free software, no Google services, no cloud.

![Home screen with large tiles](docs/img/home.png)

A tablet used as a smart-home panel usually ends up with a kiosk browser, the Home Assistant
companion app, an alarm clock app and a SIP client, each with its own idea of who owns the screen.
KioLauncher is one app that does those jobs together: it shows your dashboard, starts the few apps
the tablet is there for, wakes you in the morning, answers the door, and lets Home Assistant switch
and dim the display and ask you questions.

**New: the [integration for Home Assistant](#all-tablets-together)** connects a tablet by a code in a few minutes and turns several into one
system.

[![Watch the demo video on YouTube](docs/img/video.jpg)](https://youtu.be/ecyBDRMvpUg)

[Watch the demo on YouTube](https://youtu.be/ecyBDRMvpUg) (2:22)

> **Honest status:** this is one person's project. It runs on two tablets and one small smart display
> and has not been tried on others. See
> [what it cannot do](#what-it-cannot-do-yet) before you plan around it.

## What you get

| Picture | What it is |
|---|---|
| ![Black Forest clock](docs/img/clock-forest.png) | **A rest screen worth looking at.** [Eight clocks](#eight-clocks), among them a Black Forest shield clock in a thicket where animals pass and the woods take on the weather Home Assistant reports. Or a dashboard that is shown live but cannot be touched. |
| ![A washing machine, a countdown and an open window on four of the clocks](docs/img/clock-items.png) | **Home Assistant writes on the clock.** A washing machine with its progress, a countdown for the oven, an open window in the colour of a warning, with any Material Design icon that is not a brand, drawn in the manner of each clock. |
| ![Photos on a table with a newspaper and a pocket watch](docs/img/clock-photos.png) | **A photo frame.** Prints of your photos fall onto a table, with place and date on the white border, beside a newspaper with date, weather and news and a pocket watch. The photos come from a folder on the tablet, an album in Home Assistant, or your phone. |
| ![Messages with answers and progress](docs/img/message.png) | **Questions from Home Assistant.** Cards with answer buttons, progress or a countdown, shown over whatever app is running and over the lock. Your answer triggers an automation. The buttons are large and all of one size, and on a small display a card shrinks until all of it is seen. |
| ![Three cameras in one message, with a countdown and two answers](docs/img/cameras.png) | **Pictures and live cameras in a message.** Several at once, in the order Home Assistant gives, and beside a telephone call if they are meant for it. |
| ![A door rings: its picture, two buttons, answer and decline](docs/img/intercom.png) | **An intercom without a telephone system.** A doorbell in Home Assistant rings with picture, conversation and buttons of your own, and panels call each other, also several at once. Two blueprints set it up. A conversation begins by a touch only. |
| ![Telephone call with door buttons](docs/img/call-active.png) | **Or your SIP door intercom.** An optional phone app: a call from the door shows as a card, and buttons send the codes that open the door or switch the light. With hold and a second call. |
| ![Alarms and timers](docs/img/alarms.png) | **A real alarm clock.** Alarms by weekday or date that ring without network, with a tone or with a radio station or playlist from Music Assistant. If the music does not come, the tone rings. |
| ![Quick panel with brightness and the music that plays](docs/img/quick-panel.png) | **A quick panel, one swipe from the top edge.** Brightness, night mode, and what plays, with previous, play or pause, and next. |
| ![Pattern pad over the clock](docs/img/lock-pattern.png) | **A pattern lock** that keeps guests and children out, with messages, alarms and calls still answerable, and a password for the day the pattern is forgotten. |

## All tablets together

**Connected in a few minutes, controlled as one.** The [KioLauncher integration](https://github.com/OneAndOnlyBaka/ha-KioLauncher) is the companion of the launcher in
Home Assistant.

[![Add the integration from the Marketplace](https://my.home-assistant.io/badges/marketplace_repository.svg)](https://my.home-assistant.io/redirect/marketplace_repository/?owner=OneAndOnlyBaka&repository=ha-KioLauncher&category=integration)

| 1. Touch **Connect with Home Assistant** at the tablet | 2. Enter the code in Home Assistant | 3. Choose name, room and role |
|---|---|---|
| ![The tablet shows an address and a code](docs/img/connect.png) | ![Home Assistant asks for the two](docs/img/wizard-code.png) | ![Name, room and role](docs/img/wizard-room.png) |

It enters broker, addresses and access at the tablet, sets up encryption and signed commands, tries everything and closes the setup page again.
From the second tablet on, most of it is filled in already. And then:

- **Say it everywhere:** "Dinner is ready" on all tablets, and Home Assistant says where it was heard.
- **Ask once:** a message with buttons and live cameras in a room, on a floor or everywhere. Answered once, it is gone from all; if nobody answers, it goes to your phone.
- **Ring where somebody is meant to hear it:** doors, tablets and telephones in one list, with times for each. The alarm clock in the bedroom stays quiet.
- **Show a page by its name**, also for two minutes only, by a touch, an automation or "show the cameras in the kitchen".
- **Keep an eye on the calendar:** the next appointments on the clock, a reminder in time, and "what's on tomorrow?" at the tablet.
- **Share** alarms, timers, music, photos and the look, with exceptions for single tablets.
- **Ready automations** for doorbell, gentle charging, light before the alarm and more.

![All tablets, doors and groups on one page in Home Assistant](docs/img/integration.png)

The launcher works without it as well, over MQTT alone. Nothing you have built that way changes.

## In detail

**Home Assistant**

- The tablet appears there as a device by itself, over MQTT with discovery: its display as a dimmable
  light, a lock, alarms, timers and nearly every setting. The [integration](#all-tablets-together) is not needed for that.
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

- **Films stop, music goes on** when you leave an app for the launcher.
- **Voice assistant:** Home Assistant's Assist by button, by automation or by a wake word the tablet recognises
  itself. Announcements are spoken or played on the tablet.

**Setup and everyday use**

- **Setup by browser:** nearly all settings, photos and the backup, on an encrypted page the tablet offers when you ask it to.
- **Backup** of settings, tiles and alarms to a file with a password, for the same or another tablet.
- Works without ADB through Android's accessibility service, or with ADB by one script.
- Eight languages, 12 and 24 hour clocks, seven colour schemes, icon packs.

Every function is described in the [user guide](docs/user-guide.md).

### Eight clocks

| Black Forest | Photos | 70s alarm clock | Radio alarm |
|:---:|:---:|:---:|:---:|
| ![Black Forest](docs/img/clock-forest.png) | ![Photos](docs/img/clock-photos.png) | ![Seventies](docs/img/clock-seventies.png) | ![Radio alarm](docs/img/clock-radio.png) |
| **Flip** | **Digital** | **Analog** | **Minimal** |
| ![Flip](docs/img/clock-flip.png) | ![Digital](docs/img/clock-digital.png) | ![Analogue](docs/img/clock-analog.png) | ![Minimal](docs/img/clock-minimal.png) |

## Why this project

**Home Assistant decides; the tablet does what only the tablet can.** Your automations, lights, cameras
and calendars already live in Home Assistant, so the launcher does not build them a second time. It
keeps what has to be on the device: the screen, the apps, sound, calls, the lock, and an alarm clock
that must ring when the network is down. The rest it hands to Home Assistant as entities, events and
commands, for you to combine.

- **One device for everything.** Dashboard, alarm clock, door intercom, music and ordinary apps, without
  several apps fighting over the screen.
- **No Google, no cloud.** It runs on a tablet without Google services and reports nothing to its developer.
- **Free software.** Anyone may use it, change it and pass it on.
- **Old hardware stays in use** instead of ending up in a drawer.

## Is it for you?

**Yes**, if your tablet is more than a picture frame for a dashboard: if it also starts apps,
should wake you, ring when somebody is at the door, or run without Google services.

**Probably not**, if all you want is a dashboard that fills the screen. A kiosk browser such as
[Fully Kiosk Browser](https://www.fully-kiosk.com/) does that with less setup and far more hardware behind it.

### Compared with Kiosk Satellite and Fully Kiosk Browser

[Kiosk Satellite](https://github.com/jxlarrea/kiosk-satellite) is made for the same kind of tablet. The two were
started independently and take different ways: Kiosk Satellite brings many functions inside the app, KioLauncher
gives Home Assistant the building blocks. So several things that are built in there are an automation or a
dashboard view here. That is on purpose: you write it once in Home Assistant, change it there, and it works with
everything else in the house. The [integration](#all-tablets-together) brings the most wanted of these ready-made. [Fully Kiosk Browser](https://www.fully-kiosk.com/) shows any website in full screen and locks
the tablet to it, for shops and signs as much as for homes.

**The same job, three ways** (– : not in the app's own feature list)

| Function | KioLauncher with Home Assistant | Kiosk Satellite | Fully Kiosk Browser |
|---|---|---|---|
| **Waking up with light** | A blueprint or an automation [brightens the lamps in the room](docs/homeassistant.md#lights-with-the-alarm), before the alarm or with it | A sunrise on the screen | – |
| **From room to room** | [Announcements](docs/homeassistant.md#announcements) and [cards with answers](docs/homeassistant.md#messages-with-answers) on any tablet or, with the integration, on all at once; calls between panels, sound only, through [Home Assistant](docs/homeassistant.md#intercom) or your [SIP telephone system](docs/homeassistant.md#telephone) | Built-in voice and video calls between kiosks, announcements to all of them | Spoken text from Home Assistant |
| **Cameras, calendar, to-do** | Views of your dashboard, and with the integration [the next appointments on the clock](https://github.com/OneAndOnlyBaka/ha-KioLauncher/blob/main/docs/guide.md#calendar), with reminders and by voice; Home Assistant [brings the right one to the front](docs/homeassistant.md#showing-a-page), by name with the integration, such as the door camera when the bell rings | Views of its own in the app | Any page, which Home Assistant can change; plays many RTSP camera streams |
| **Several tablets** | [Integration](#all-tablets-together): set up by a code, groups, profiles, backups, exchange of a tablet, an overview; each tablet is updated at the tablet | Built-in fleet management | Settings sent by Home Assistant, or Fully Cloud, partly by subscription |
| **Stopping the alarm by voice** | Sentences in English and German with the integration, or [sentences you choose](docs/homeassistant.md#stopping-the-alarm-by-voice) | Built-in stop word | – |
| **Music in several rooms** | Music Assistant, with the tablet as one of its players (Squeezelite); with the integration chosen by name, in several rooms or taken along | Built-in Music Assistant player, AirPlay and DLNA; a music library of its own; can control Sonos | Plays media files sent by Home Assistant |

**What is on the tablet, and how it is made**

| Property | KioLauncher | Kiosk Satellite | Fully Kiosk Browser |
|---|---|---|---|
| **Built around** | A home screen for the whole tablet | A dashboard kiosk with a voice satellite; can be the home screen too, though not on Fire tablets with Fire OS | A locked-down browser; can be the home screen too, with a page of apps |
| **Connection** | MQTT with discovery, encrypted and signed; an integration of its own on top. Nearly every setting can be changed from Home Assistant | ESPHome, without a broker; Bluetooth proxy | Home Assistant's own integration, without a broker; device data and events over MQTT |
| **Cards from Home Assistant** | Up to four answer buttons, pictures and live cameras, progress and countdowns, over other apps and the lock | Pictures, Markdown, icons, size and sound of your choice; reports whether the card was tapped or ran out | Text over the screen |
| **Alarm clock** | Rings without network; music with a fallback tone, vacation, oversleep protection, alarms created by Home Assistant, or set by voice with the integration | Rings without network; music with a fallback tone, sunrise, spoken phrase, set by voice, skipping one ring from the screensaver or Home Assistant | – |
| **Door intercom** | A doorbell in Home Assistant with picture, conversation and up to four buttons; or a SIP phone app of its own, with up to six door buttons, the picture of a camera at the door, hold, a second call and handing on | SIP and some video doorbells through plugins made by others | – |
| **Rest screen** | Eight clocks drawn for it, among them the Black Forest clock with weather and animals, and photos with place and date | Four kinds of clock, animated weather, night sky, photos, Immich, cameras, dashboards, websites | Websites, photos, videos, a simple clock |
| **Licence** | GPL: use, change and pass on, also commercially | CC BY-NC-ND 4.0: free for personal use, not for businesses; source is public, no passing on of changed versions; plugins are allowed | Commercial: 8.90 € plus tax once per device for the PLUS features, among them kiosk mode, screensaver and what Home Assistant needs; free to try |
| **Sent to the developer** | Nothing | Anonymized usage data and crash reports, can be switched off | Crash reports, with the main settings and the system log, and a licence check; no usage data |
| **Android** | 11 or newer | 7 or newer, with guides for many devices | 7 or newer |

**Take KioLauncher** if Home Assistant is the centre of your home and you like to build things there, if the
tablet should also start apps, wake you and answer the door, or if free software without any
analytics matters to you. **Take Kiosk Satellite** if you want as much as possible ready-made in one app, without
a broker, or if your device is older than Android 11. **Take Fully Kiosk Browser** if the tablet should
mainly show a web page and be locked to it. Both have been tried on far more devices; what is untested here is listed in the next section.

<sub>As of December 2026, Kiosk Satellite 2026.12.45 and Fully Kiosk Browser 62, from their own documentation. Something wrong or out of date? Please
[open an issue](https://github.com/OneAndOnlyBaka/KioLauncher/issues).</sub>

## What it cannot do yet

- **Tested on two tablets** (Android 17, landscape, 1280 × 800 and 1920 × 1200), most of it on the first only. It also runs on a small smart display with
  LineageOS 18.1 (Android 11) as a bedside clock, where only parts have been tried. Android 12 to 16 have not been tried. Of portrait, only the cards for messages, calls and timers and the items on the clocks have been looked at, in an emulator. Tablets differ; expect to find things.
- **The integration is new** and has been tried in a test installation only, with one tablet and one in an emulator. Its own list of
  [what it cannot do](https://github.com/OneAndOnlyBaka/ha-KioLauncher#what-it-cannot-do-yet) says more. It needs Home Assistant 2026.11 and launcher 0.4.0.
- **No app store.** The APKs are on the [Releases](https://github.com/OneAndOnlyBaka/KioLauncher/releases) page.
  Installing with Obtainium has been tried on two devices, updating both apps on two tablets.
  The launcher does not look for updates itself; with the integration, Home Assistant says when there is one.
- **The telephone** has been tested against Asterisk in a container, not with a FRITZ!Box, another
  telephone system or a real door intercom. Signing in with TLS has been tried with a certificate Asterisk made itself, not with a publicly trusted one. No video in the call itself. On the test tablet, echo is handled by
  letting only one side be heard at a time.
- **The intercom through Home Assistant** has been tried on one tablet and in an emulator with programs that stand in for a doorbell and for a third and fourth panel,
  and between a Fire HD 10 and two emulators, also all three together; not with a real doorbell and not between two real tablets. A door speaks with one panel at a time, up to four can speak together, and between panels there
  is sound only. It needs Home Assistant 2026.11, signed commands and a tablet with an ARM processor.
- **Pictures and cameras** in messages and calls have been tried on one tablet and in an emulator, through Home Assistant,
  but only with cameras made for the test, not with real ones.
- **Pausing a film** when its app is left has been tried with small test apps, not with a streaming
  service, and guesses what is a film where the app does not say.
- **The sleep timer** has been tried in an emulator with one music player. Apps that do not react to being paused
  play on. **Backup** and the insisting alarm have been tried in the emulator only as well.
- **The photo frame** has been checked in an emulator with JPEG pictures made for it, not with HEIC or with originals
  from a phone.
- **The wake word** knows three English phrases and has been tried with a computer voice, not yet
  measured with people, distance and noise.
- **Encrypted MQTT** has been tested only with a broker certificate of its own, accepted at the
  tablet. **Device owner mode**, which holds the pattern lock more firmly, has been tried briefly on one tablet,
  not in daily use.
- **Security depends on your broker where signed commands are off.** The launcher accepts only commands Home Assistant has signed, which takes
  a file in Home Assistant before anything can be controlled; where that is switched off, it takes what anybody sends who may publish to the
  tablet's topics: commands, door buttons and, if you allow it, unlocking. [Signed commands](docs/homeassistant.md#signed-commands)
  close that for everybody who can only publish to the tablet's topics (who may also write Home Assistant's discovery topics can still have a command signed, see [security](docs/security.md)); they have been tried on one tablet and in an emulator, against Home Assistant set up for the test. Secrets, the Home
  Assistant address, the door intercom's number and codes, starting or answering calls, and the switch of the intercom are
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

| Document | What is in it |
|---|---|
| [Quickstart](docs/quickstart.md) | From the APK to a panel Home Assistant can switch, in about fifteen minutes |
| [Integration](https://github.com/OneAndOnlyBaka/ha-KioLauncher) | Several tablets together: its own page with guide and blueprints |
| [User guide](docs/user-guide.md) | Every function and setting, with pictures, limits and troubleshooting |
| [Home Assistant guide](docs/homeassistant.md) | Entities, MQTT topics, example automations |
| [Network and firewall](docs/network.md) | Which ports are needed when tablets stand in a network of their own, with an example for UniFi |
| [Software architecture](docs/architecture.md) | How it is built, with diagrams, and why; [which data flows where](docs/architecture.md#data-streams); what protects the tablet |
| [Known security problems](docs/security.md) | What is a problem today, who can use it, what to do about it |
| [Privacy](docs/privacy.md) | What the panel learns about the people around it and where that goes |
| [Cyber Resilience Act](docs/cra.md) | Whether the EU's CRA applies to the launcher, and how it measures up to the requirements anyway |

## Requirements

- A tablet with Android 11 or newer (LineageOS 18.1 and up).
- Home Assistant with the MQTT integration and a broker; for the KioLauncher integration 2026.11 or newer.
- Optional: [Squeezelite](https://f-droid.org/packages/org.lyrion.squeezelite/) from F-Droid and
  Music Assistant for music; an Assist pipeline for the voice assistant; a SIP telephone system
  for the door intercom.

## Getting it and keeping it up to date

The [Releases](https://github.com/OneAndOnlyBaka/KioLauncher/releases) page has the APKs of the launcher and of the
optional phone app. [Obtainium](https://github.com/ImranR98/Obtainium) can install them from there and tell you
about updates, without an app store. With Obtainium on the tablet, these links add the apps to it:

- [Add the launcher to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.oneandonlybaka.kiolauncher%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FOneAndOnlyBaka%2FKioLauncher%22%2C%22author%22%3A%22OneAndOnlyBaka%22%2C%22name%22%3A%22KioLauncher%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22KioLauncher-v%5C%22%2C%5C%22allowedSigningCertHashes%5C%22%3A%5C%22A67DF63BB00EB67E43684E0828CE52F4A6A9B42F383500CB62A7C8DA31C041DD%5C%22%7D%22%7D)
- [Add the phone app to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.oneandonlybaka.kiolauncher.phone%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FOneAndOnlyBaka%2FKioLauncher%22%2C%22author%22%3A%22OneAndOnlyBaka%22%2C%22name%22%3A%22KioLauncher%20Phone%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22KioLauncher-Phone%5C%22%2C%5C%22allowedSigningCertHashes%5C%22%3A%5C%22A67DF63BB00EB67E43684E0828CE52F4A6A9B42F383500CB62A7C8DA31C041DD%5C%22%7D%22%7D)

Between releases there can be builds to try out a change, published as pre-releases; Obtainium shows them only if
you [ask for them](docs/quickstart.md#builds-to-try-out). Everything is signed with one key, whose certificate has the
SHA-256 fingerprint `A6:7D:F6:3B:B0:0E:B6:7E:43:68:4E:08:28:CE:52:F4:A6:A9:B4:2F:38:35:00:CB:62:A7:C8:DA:31:C0:41:DD`.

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
Music Assistant, Kiosk Satellite, Fully Kiosk Browser or the makers of the apps it starts.
