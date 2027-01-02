# Changelog

What is new for somebody who uses the launcher, newest first. The text of a release is its section here
(`dev/release-notes.sh`); without one nothing is published. A build to try out has a section of its own, such as
`## 0.4.0-feature.1`, which says what is new since the last one and what to try.

## 0.4.0-feature.3

The third build to try out of 0.4.0. The head line stays readable however many buttons it has, and what the launcher does itself can be a tile.

### New since 0.4.0-feature.2

- **Call, Dashboard, Alarm and Clock as tiles.** Add tile offers them before the apps; as a tile each is large and where you want it, and its
  word leaves the head line. With an icon pack they take its icons. See [Changing the tiles](docs/user-guide.md#changing-the-tiles).
- **Settings and Edit are a gear and a pencil** in the head line, which leaves more room for the other buttons.

### Fixed since 0.4.0-feature.2

- With many buttons in the head line, some showed only "…". Those that do not fit are now listed under **More**.
- After **Check signature**, lists and signed states come at once and not only within five minutes. Until then the integration said of a tablet
  just added that its signatures were switched off.

### What to try

- **The head line** in your language, with the telephone or the intercom set up: are all buttons readable, and does **More** hold the rest?
- **Add tile**, and one of the four at the top. Its word should leave the head line and come back when the tile is removed.

Everything new, changed and fixed since 0.3.0 is listed [under 0.4.0](CHANGELOG.md#040).

### Before you update

- Make a [backup](docs/user-guide.md#backup-and-moving-to-another-tablet). Android installs no older version over a newer one: to go back to 0.3.0
  you have to uninstall the launcher and restore one made with 0.3.0.
- Update **KioLauncher and KioLauncher Phone together**.
- A list of tiles with one of the new four in it, sent by Home Assistant, is refused by a tablet on an older build.

### Works with

| KioLauncher | KioLauncher integration | Home Assistant |
|---|---|---|
| 0.4.0-feature.3 | 1.0.0-feature.4 or 1.0.0-feature.5 | 2026.11 or later with the integration |

### Known limits

- The head line was looked at in German, French and Polish and from right to left, not in the other languages. The icon pack was tried with one
  pack; the alarm tile keeps the launcher's own drawing in every pack.
- An app that is open during the update, Obtainium for one, stays in front; press Home for the launcher. If the launcher itself was in front, it
  needs the accessibility service or "Display over other apps" to be sure of coming back there.
- Tried on one tablet (Fire HD 10) and in emulators, against an Asterisk telephone system in a container. No other telephone system and no real door
  intercom has been tried.
- The texts in languages other than English and German are machine translations.

## 0.4.0-feature.2

The second build to try out of 0.4.0. The launcher comes back by itself after an update, and Obtainium is closer at hand.

### New since 0.4.0-feature.1

- **Look for updates** under Settings → Device opens the launcher's page in Obtainium, if that is installed. See the [quickstart](docs/quickstart.md#with-obtainium).
- The links that add the two apps to Obtainium name the key they are signed with. Obtainium then refuses anything signed with another.

### Fixed since 0.4.0-feature.1

- After an update the launcher could stay closed, with the tablet offline in Home Assistant until somebody pressed Home. This happened without the
  accessibility service and without access to notifications.

### What to try

- **This update itself:** the launcher should be back, and online in Home Assistant, without a touch.
  If Obtainium still offers 0.4.0-feature.1, pull its list down first: that build is gone, and **Update** does nothing.
- **Look for updates**, and the new links if the apps are in your Obtainium already: open them once more to add the key. That replaces what you set
  for the apps there, pre-releases included; the [links for builds to try out](docs/quickstart.md#builds-to-try-out) keep those on.

Everything new, changed and fixed since 0.3.0 is listed [under 0.4.0](CHANGELOG.md#040).

### Before you update

- Make a [backup](docs/user-guide.md#backup-and-moving-to-another-tablet). Android installs no older version over a newer one: to go back to 0.3.0
  you have to uninstall the launcher and restore one made with 0.3.0.
- Update **KioLauncher and KioLauncher Phone together**.

### Works with

| KioLauncher | KioLauncher integration | Home Assistant |
|---|---|---|
| 0.4.0-feature.2 | 1.0.0-feature.4 | 2026.11 or later with the integration |

### Known limits

- An app that is open during the update, Obtainium for one, stays in front; press Home for the launcher. If the launcher itself was in front, it
  needs the accessibility service or "Display over other apps" to be sure of coming back there. Without either it is connected, but the home screen
  the tablet came with may lie over it until somebody presses Home.
- Coming back was tried on one tablet (Fire HD 10, Android 17) and in an emulator (Android 11). Through Obtainium it was tried on that tablet
  only: once from 0.3.0 with the accessibility service on, and twice without the service, installing this build over itself.
  The launcher, in front in one of the two, came back to the front there.
- Tried on one tablet (Fire HD 10) and in emulators, against an Asterisk telephone system in a container. No other telephone system and no real door
  intercom has been tried.
- The texts in languages other than English and German are machine translations.

## 0.4.0-feature.1

The first build to try out of 0.4.0. It is what the new
[KioLauncher integration](https://github.com/OneAndOnlyBaka/ha-KioLauncher) for Home Assistant needs, and works without it as before.

### What to try

- **Connect with Home Assistant**, under Settings → Connection, together with the integration 1.0.0-feature.1.
- **Several door intercoms**, each with its own buttons and camera, and **handing a call on** to somebody else.
- **The intercom between two panels.** Conversations that stopped at "Connecting …" should come about now.
- **Alarms and snoozing**, by touch, by voice and from Home Assistant.

Everything new, changed and fixed is listed [under 0.4.0](CHANGELOG.md#040).

### Before you update

- Make a [backup](docs/user-guide.md#backup-and-moving-to-another-tablet). Android installs no older version over a newer one: to go back to 0.3.0
  you have to uninstall the launcher and restore one made with 0.3.0.
- Update **KioLauncher and KioLauncher Phone together**.
- In Obtainium, builds to try out appear only with **Include prereleases** on. See the
  [quickstart](docs/quickstart.md#builds-to-try-out).
- The setup page is always at port 8765. Ports 8766 to 8769 are not needed in a firewall any more.

### Works with

| KioLauncher | KioLauncher integration | Home Assistant |
|---|---|---|
| 0.4.0-feature.1 | 1.0.0-feature.1 | 2026.11 or later with the integration |

### Known limits

- Tried on one tablet (Fire HD 10) and in emulators, against an Asterisk telephone system in a container. No other telephone system and no real door
  intercom has been tried.
- The texts in languages other than English and German are machine translations.

## 0.4.0

Tablets can be set up and managed together from Home Assistant, with the new
[KioLauncher integration](https://github.com/OneAndOnlyBaka/ha-KioLauncher). The telephone knows several doors and hands calls on.
Everything still works without the integration, over MQTT as before.

### New

- **Connect with Home Assistant.** A button on the empty home screen and under Settings → Connection shows an address and a pairing code. The integration
  enters broker, addresses, access and signatures by itself and switches the setup page off again. See the [user guide](docs/user-guide.md#setup-by-browser).
- **Up to six door intercoms**, each with its own name, numbers, buttons and camera. See [Telephone and door intercom](docs/user-guide.md#telephone-and-door-intercom).
- **Hand a call on**, at once or after asking there first, by a touch at the panel.
- **Numbers proposed by Home Assistant.** Whom the panel calls can be kept in one place for the whole house; each tablet asks before it takes new numbers.
- **Whether the door has really opened** can be said on its card, by the integration or an automation of your own.
- **Whether an announcement was heard** is reported back, for announcements with an `id`.
- **The voice assistant knows which room it is in:** Home Assistant is told which device was spoken to.
- **Snooze for as long as you say:** Home Assistant can send the number of minutes along.
- **Why a display stays on** is reported to Home Assistant, when the accessibility service it needs is off.
- **Look for updates** under Settings → Device opens the launcher's page in Obtainium, if that is installed. The links that add the apps to Obtainium
  also name the key they are signed with, so that it refuses anything signed with another.
- **Call, Dashboard, Alarm and Clock as tiles.** Add tile offers them before the apps; as a tile each is large, and its word leaves the head line.
  See [Changing the tiles](docs/user-guide.md#changing-the-tiles).
- **An interface for programs** to set a tablet up, described with [OpenAPI](docs/openapi/setup-v1.yaml).

### Changed

- The setup page is always at port 8765, so that a firewall rule can name it. If another app occupies that port, the tablet says so.
- Alarm and timer events, and the lists of alarms and timers, also come with the tablet's signature. They say when an alarm was last changed and
  whether somebody answered it, and there are events for a timer that is paused, goes on or gets more time.
- The command to snooze can name the alarm it is for. Until now an id was passed over; now nothing happens if another alarm rings.
- Settings and Edit in the head line are a gear and a pencil, which leaves more room for the other buttons.
- A door code is sent only into a call with its own door. With one door whose number is entered, Home Assistant can no longer send
  the code while somebody else is on the line.

### Fixed

- After an update the launcher could stay closed, with the tablet offline in Home Assistant until somebody pressed Home. This happened without the
  accessibility service and without access to notifications.
- An invisible window could stay in front after the display came on and take every touch.
- A conversation between two panels often did not come about: the cards said "Connecting …" until they gave up.
- A photo no longer appears twice in a round when an album is made of a folder and another one inside it.
- A password entered on the setup page could end up beside the address of the server before it, if somebody typed in the tablet's settings at the same moment.
- With many buttons in the head line, some showed only "…". Those that do not fit are now listed under **More**.
- After **Check signature**, lists and signed states come at once and not only within five minutes. Until then the integration said of a tablet
  just added that its signatures were switched off.

### Before you update

- Update **KioLauncher and KioLauncher Phone together**. An older phone app cannot hand calls on, and does not check who is on the line when a code is sent.
- If a firewall lets the setup page through at the ports 8766 to 8769, only 8765 is needed now.

### Works with

| KioLauncher | KioLauncher integration | Home Assistant |
|---|---|---|
| 0.4.0 | 1.0.0 | 2026.11 or later with the integration |

### Known limits

- Tried on one tablet (Fire HD 10) against an Asterisk telephone system in a container. No other telephone system and no real door intercom has been tried.
- When a call is handed on without asking first, the telephone system decides what happens if nobody answers.
- The texts in languages other than English and German are machine translations.

## 0.3.0

Messages with pictures and live cameras, an intercom without a telephone system, and a clock Home Assistant can write on.

### New

- **Pictures and live cameras** in messages and beside calls, several at once.
- **An intercom through Home Assistant:** a doorbell rings with picture, conversation and buttons of your own, and panels call each other. Two blueprints set it up.
- **Items on the clock:** a washing machine with its progress, a countdown or an open window, drawn in the manner of each clock.
- **Progress, a spinner or a countdown** in messages.
- **A camera at the door** beside a telephone call, asked by the tablet itself.
- **Encrypted telephone calls** over TLS, also with a certificate the telephone system made itself.
- **Signed states:** the lock, motion and calls are signed, so that nobody else at the broker can claim them.

### Changed

- All cards have large buttons of one size and larger text, and shrink on a small display until all of them is seen.
- The telephone's settings and "Call" are there only while the phone app is installed.
- A locked panel asks for the pattern before a call opens the door or the microphone.

### Fixed

- The telephone stays signed in after its account is entered, changed, or let go of by another app.
- Cards show over other apps again after Android restarted the accessibility service.
- An answered call is shown as answered every time.
- Alarms ring at the right moment on the nights the clocks change.

### Known limits

- Tried on two tablets and one small smart display, against Asterisk in a container, and not with a real door intercom.
