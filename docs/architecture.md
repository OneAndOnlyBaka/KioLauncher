# Software architecture

This document describes how KioLauncher is built: what runs where, which parts talk to each other,
and why the main decisions were taken. It is written for people who want to change the code or
judge it. For using the launcher see the [user guide](user-guide.md); for the MQTT interface see
[homeassistant.md](homeassistant.md).

- [System context](#system-context)
- [Build structure](#build-structure)
- [Inside the launcher](#inside-the-launcher)
- [Home Assistant link](#home-assistant-link)
- [Device control: two levels of rights](#device-control-two-levels-of-rights)
- [Lock and rest screen](#lock-and-rest-screen)
- [Alarms and timers](#alarms-and-timers)
- [Telephone](#telephone)
- [Intercom](#intercom)
- [Data streams](#data-streams)
- [Data on the tablet](#data-on-the-tablet)
- [Protections](#protections)
- [Design decisions](#design-decisions)
- [Tests](#tests)

## System context

The launcher is the home app of the tablet. Everything it needs from outside lives in the home
network; nothing goes to a cloud service of the project, and no Google services are used.

```mermaid
flowchart LR
    subgraph tablet["Tablet (Android 11+)"]
        L["KioLauncher<br/>home app"]
        P["KioLauncher Phone<br/>optional app"]
        S["Squeezelite<br/>optional, from F-Droid"]
        A["Other apps<br/>on tiles"]
    end
    B[("MQTT broker")]
    HA["Home Assistant"]
    MA["Music Assistant"]
    PBX["Telephone system<br/>Asterisk, FRITZ!Box"]

    L <-->|"sound of a door, WebRTC"| HA
    L <-->|"intercom, WebRTC"| O["Other panels"]
    L <-->|"MQTT 5 over TLS (3.1.1 for a broker that knows no other), plain only if allowed"| B
    B <--> HA
    HA -->|"HTTPS, only while a tablet is set up with the integration"| L
    L -->|"dashboard in a WebView"| HA
    L -->|"WebSocket and REST with access token"| HA
    L -.->|"Messenger IPC"| P
    P <-->|"SIP and RTP"| PBX
    L -.->|"start and stop intents"| S
    S <-->|"Slimproto"| MA
    HA --- MA
    L -->|"starts"| A
```

| Link | Used for | Needed |
|---|---|---|
| MQTT | Commands, states, discovery, messages, timers, alarms, settings | For anything Home Assistant does with the tablet |
| Setup page (HTTPS, port 8765) | The [integration](https://github.com/OneAndOnlyBaka/ha-KioLauncher) or a browser sets the tablet up | Only while it is switched on at the tablet |
| WebView | The dashboard page and the read-only dashboard on the rest screen | If a dashboard address is set |
| WebSocket and REST to Home Assistant | Voice assistant, announcements, music for alarms, weather, playing title | Only for those features; needs a long-lived access token |
| WebRTC to Home Assistant or a door's camera, and to other panels | Sound of the intercom, picture of a door | Only with the intercom switched on |
| IPC to the phone app | Calls | Only with the phone app installed |
| Intents to Squeezelite | Starting and stopping the player service | Only with Squeezelite installed |

Which ports a firewall has to let through is in [Network and firewall](network.md). Alarms, timers, the clock and the tiles work without any of these links. What exactly flows over each of them is in
[Data streams](#data-streams).

## Build structure

One Gradle build with two application modules and one shared source folder.

```mermaid
flowchart TB
    subgraph build["Gradle build"]
        app[":app<br/>io.github.oneandonlybaka.kiolauncher"]
        phone[":phone<br/>…kiolauncher.phone"]
        api["phone-api/src<br/>PhoneModel, PhoneWire"]
    end
    api -->|"compiled into"| app
    api -->|"compiled into"| phone
    phone --> linphone["Linphone SDK"]
    app --> libs["Compose, DataStore, HiveMQ MQTT client, OkHttp,<br/>kotlinx.serialization, Media3 (video),<br/>LiteRT (wake word), WebRTC (intercom)"]
```

- `:app` is the launcher. Kotlin, Jetpack Compose with Material 3, `minSdk` 30. Native code comes only with two libraries: LiteRT, which recognises the wake
  word, and WebRTC, which carries the sound of the intercom.
- `:phone` is the telephone. It exists as an app of its own because the SIP library is several
  times the size of the launcher and most tablets do not need it.
- `phone-api/src` holds the data model and the wire format both apps share. It is not a module:
  both apps add the folder to their source set, so there is no library to publish or version.

Both APKs must be signed with the same key; that is how they recognise each other
(see [Telephone](#telephone)).

### Branches, versions and releases

The branches follow gitflow: `main` holds what is released, `develop` collects what comes next, `feature/*` and
`bugfix/*` branch from `develop`, `hotfix/*` from `main`, and `release/*` from `develop` where a release needs
settling first. `main` takes pull requests from `develop`, `release/*` and `hotfix/*` only.

No file holds the version. `.github/workflows/build.yml` works it out with `dev/release-version.sh` and hands it to
Gradle as `kioVersionName` and `kioVersionCode`; a build on a developer's machine carries the version of the last
release tag.

```mermaid
flowchart LR
    merge["merge into main"] --> version
    tag["tag v…-feature.N / v…-bug.N<br/>from the owner"] --> version
    version["version<br/>from the last release and the branch"] --> package["package<br/>Gradle, unsigned APKs, no secrets"]
    package --> sign["sign<br/>environment release: the key<br/>apksigner only, fingerprint checked"]
    sign --> release["GitHub release<br/>or pre-release"]
```

- A merge into `main` is a release: from `develop` or `release/*` the second number goes up, from `hotfix/*` the
  third; a branch named `release/1.0.0` names its version itself. A release branch whose name begins with a number
  (or `v` and a number) without being a whole version, as `release/1.0`, is refused and no release is made from
  its merge. The build tags the merge commit.
- A tag `v0.3.0-feature.1` (on `develop`, `feature/*`, `release/*`) or `v0.2.4-bug.1` (on `hotfix/*`, `bugfix/*`)
  from the owner makes a build to try out, published as a pre-release. It is always one of the version that comes
  next: after 0.2.3 a bug build is `0.2.4-bug.N` and a feature build `0.3.0-feature.N`, or of the version a release
  branch with its commit names. Anything else is refused, so no two builds share a `versionCode`.
- `versionCode` is first number × 1 000 000 + second × 10 000 + third × 100 + stage, where a release has stage 99
  and a build to try out its number: a release installs over every build of its version, and nothing has to be counted.
  The second and third number go up to 99, numbers have no leading zeros, and a version without a usable code stops
  the build. `dev/test-scripts.sh` tries `dev/release-version.sh`, `dev/check-push.sh` and `dev/tidy.sh` with good and
  bad input; the build runs it.
- The job that signs has the key and runs nothing a commit could change: no checkout, no Gradle, no action of
  others. It checks that the result carries the certificate whose fingerprint is in `dev/release-cert.sha256`.
- Before a push, `dev/check-push.sh` looks through every new commit for private addresses, secrets and personal
  paths (`dev/hooks/pre-push`).
- What is no longer needed goes by itself (`dev/tidy.sh` names it). After a push to `develop` with a green build, the
  branches `feature/*` and `bugfix/*` that were merged into it are deleted on GitHub, and `dev/hooks/post-merge` deletes
  the local ones right after the merge; a branch without a commit of its own, or one pushed to in the meantime, stays.
  The branch of a pull request is deleted by GitHub. A new build to try out takes the place of the earlier ones of its
  series, a release that of all builds before it: those pre-releases are deleted, their tags and all releases stay.
- The text of a release is the section of `CHANGELOG.md` for its version, with the checksums of the files (`dev/release-notes.sh`). Without such a
  section the build stops before anything is signed.

## Inside the launcher

`KioApp` (the `Application` class) creates every long-lived object once and wires them together.
There is no dependency-injection framework; objects get what they need through their constructors,
and they talk through Kotlin `StateFlow`s and callbacks. The user interface observes those flows.

```mermaid
flowchart TB
    subgraph ui["User interface (Compose)"]
        main["MainActivity, ui<br/>pager: tiles, dashboard"]
        rest["Rest screen<br/>clocks, pattern pad"]
        cards["Cards: messages, alarms,<br/>timers, calls, assistant"]
        overlay["OverlayHost<br/>cards above other apps"]
        settingsUi["Settings"]
    end

    subgraph core["Application core (KioApp)"]
        lock["LockController"]
        dimmer["Dimmer"]
        notif["NotificationCenter"]
        items["ClockItemCenter<br/>items on the clock"]
        alarms["AlarmCenter"]
        timers["TimerCenter"]
        sleep["SleepTimer, Silence"]
        assist["AssistController"]
        announcer["Announcer"]
        phoneLink["PhoneLink"]
        intercom["IntercomCenter,<br/>WebRtcLine"]
    end

    subgraph ha["Home Assistant link"]
        bridge["HaBridge"]
        commands["HaCommands<br/>what a message may do"]
        entities["HaEntities<br/>what is reported"]
        mqtt["MqttLink in MqttService"]
        socket["HaSocket<br/>WebSocket API"]
        sensors["SensorPublisher"]
    end

    subgraph device["Device"]
        display["DisplayControl"]
        acc["KioAccessibilityService"]
        admin["KioAdminReceiver<br/>device owner"]
        wake["Wakeups<br/>AlarmManager"]
        motion["MotionWatch<br/>front camera"]
    end

    subgraph data["Data"]
        settings["Settings<br/>DataStore"]
        secrets["Secrets<br/>Android Keystore"]
    end

    ui --> core
    overlay --> cards
    core --> device
    core --> data
    bridge --> mqtt
    bridge --> commands
    bridge --> entities
    commands --> core
    bridge --> sensors
    assist --> socket
    announcer --> socket
    alarms --> wake
    timers --> wake
    sleep --> wake
    sleep --> socket
    display --> acc
    display --> admin
    ha --> data
```

### Packages

All paths are below `app/src/main/java/io/github/oneandonlybaka/kiolauncher/`.

| Package | Responsibility |
|---|---|
| `KioApp.kt`, `MainActivity.kt` | Wiring of all parts; the one activity |
| `ui` (files directly in it) | What the activity shows: the pages, the screens opened from them, the overlays above |
| `ui/home` | Tile grid, all-apps list, edit mode, head line |
| `ui/dashboard` | The WebView, its error handling and recovery |
| `ui/clock` | Clock styles, how each draws an item from Home Assistant (`ItemSkins`) and fits a text into its place (`Words`), the Black Forest scene, the table with photos, newspaper and pocket watch, alarm and timer pages, time and date formats |
| `ui/lock` | Rest screen and pattern pad |
| `ui/media` | Pictures and streams beside each other, with pages (`MediaGrid`, `GridShape`), and the scenes for a message and a call |
| `ui/notify`, `ui/ring`, `ui/call`, `ui/assist` | The cards for messages, ringing alarms and timers, calls, the assistant. Their buttons and sizes are in `ui/CardButtons.kt`; `ui/FittingColumn.kt` makes cards smaller as a whole until they fit the display; `ui/TapGuard.kt` decides which touches do not count because the buttons have only just appeared |
| `ui/settings`, `ui/about`, `ui/theme`, `ui/dim` | Settings, licences, colour schemes, quick panel with the media row |
| `apps` | Installed apps, tiles and their order, what the launcher does itself as a tile (`BuiltIn`), icon packs |
| `mqtt` | Connection, topics, discovery payloads, `HaCommands`, which decides what a message may do, `HaEntities`, which reports to Home Assistant, and `HaBridge`, which ties both to the tablet |
| `assist`, `announce`, `music`, `weather` | Everything that uses Home Assistant's WebSocket and REST API |
| `alarm`, `timer` | Alarms and timers, their storage, the ringer, music alarms |
| `photos` | The slide show of the clock style "Photos": its three sources (folder, album in Home Assistant, uploads), the order, which prints lie on the table |
| `sleep` | The sleep timer and how it silences the tablet |
| `backup` | Settings and alarms as a file, and what may be taken from one |
| `board` | Items from Home Assistant on the clock, kept across restarts (`ClockItemCenter`), and which lines a clock shows in which order (`ClockBoard`); the outlines of the icons (`IconBook`) |
| `notify` | Message cards from Home Assistant, kept across restarts; which pictures belong to them, in which order, and which are shown during a call (`Gallery`) |
| `media` | Fetches pictures and streams: `HaMedia` from Home Assistant, `DoorCamera` from the camera at the door |
| `lock` | Lock state and the pattern hash |
| `device` | Display, brightness, volumes, accessibility service, device admin, lock guard, screen timeout |
| `sensors` | Device sensors for Home Assistant, motion detection, audio meter |
| `sip` | The launcher's side of the telephone: `PhoneLink`, call commands, music ducking |
| `intercom` | The intercom Home Assistant runs: what a message may say (`IntercomCommand`), the course of the calls (`IntercomCenter`), their sound (`WebRtcLine`), its picture (`Picture`) and the ringing (`RingSound`) |
| `setup` | The small web server for first-time setup |
| `data` | Settings, secrets, remote configuration as JSON, background image |

### Process and lifetime

The launcher runs in one process. `MqttService` is a foreground service that keeps the process and
the broker connection alive while another app is in front; `BootReceiver` starts it after a
restart of the tablet and after an update of the launcher. The overlay window (`OverlayHost`) shows the same Compose cards above other apps that the
activity shows when the launcher itself is in front.

## Home Assistant link

Only the package `mqtt` knows MQTT topics. `HaCommands` takes every incoming message: it checks whether the message counts
(signature, kept by the broker, too many) and whether the tablet allows what it asks for, and passes it on through the
interface `Panel`. `HaEntities` announces the entities and publishes their states. Neither uses Android, so the gates
and the announcements are unit-tested as a whole; `HaBridge` connects them to the broker and to the parts of the launcher. Two gates lie behind
`Panel` and are not covered by those tests: whether calls are allowed over MQTT (`KioApp`, `CallCommand.allowedOverMqtt`)
and whether the assistant may listen (`AssistController.trigger`).
`AlarmCenter` and `TimerCenter` are kept free of Android in the same way: they get a file, a clock and `Wakeups`, and
their tests let the time pass by themselves.

Incoming messages are parsed into typed
commands (`LightCommand`, `ShowCommand`, `NotifyCommand`, `CallCommand`, …) by small pure functions
that are unit-tested, and then handed to the part that carries them out. Outgoing states are
retained, so Home Assistant sees the current values after its own restart.

The topic scheme is `kiolauncher/<device id>/…`, or `<prefix>/…` if one was entered in the settings:

| Topic | Direction | Content |
|---|---|---|
| `availability` | out, in | `online` / `offline` (last will; published before the launcher leaves a broker on purpose). `offline` from somebody else is contradicted |
| `state/<key>` | out | Retained value of one entity |
| `signed/<key>` | out | The states in `Keys.SIGNED_STATES` and the lists `alarms` and `timers` once more, signed |
| `set/<key>` | in | Command for one entity |
| `command/error` | out | What was wrong with a command |
| `set/check_signature`, `state/signature` | in, out | Trying the key for signed commands, signed both ways |
| `config`, `config/set`, `config/error` | out, in, out | All non-secret settings as JSON |
| `notify`, `notify/response` | in, out | Message cards and the answers |
| `clock/item` | in | Items on the clock |
| `announce`, `announce/error`, `announce/result` | in, out, out | Something to speak or play; signed, whether it was heard |
| `alarm/set`, `alarm/vacation`, `alarm/command`, `alarm/event`, `alarms` | in, in, in, out, out | Alarms |
| `timer/set`, `timer/command`, `timer/event`, `timers` | in, in, out, out | Timers |
| `call/command` | in | Telephone |
| `numbers/propose`, `numbers/result` | in, out | Numbers somebody at the tablet is asked to accept, and the answer; signed both ways |
| `intercom/command`, `intercom/event`, `intercom/signal` | in, out, out | Intercom; signed both ways |

On every connect the launcher publishes its discovery messages, so the tablet appears in Home
Assistant as one device with its entities. Entities exist only for sensors the tablet really has.

A message with answer buttons, end to end:

```mermaid
sequenceDiagram
    participant HA as Home Assistant
    participant B as MQTT broker
    participant Br as HaBridge, HaCommands
    participant N as NotificationCenter
    participant UI as Card (activity or overlay)
    actor U as Person

    HA->>B: publish notify {id, title, message, actions}
    B->>Br: message
    Br->>N: NotifyCommand.Show
    N->>N: store in notifications.json
    N-->>UI: messages flow changes
    Note over UI: launcher in front: card in the activity,<br/>otherwise in the overlay window
    U->>UI: touches "Open"
    UI->>N: answer(id, action)
    N->>Br: onResult
    Br->>B: publish notify/response {id, action}
    B->>HA: event entity fires
```

## Device control: two levels of rights

Switching the display off and keeping a lock in place are not things an ordinary Android app may
do. The launcher supports two ways of getting the rights and picks what is available at run time.

```mermaid
flowchart LR
    dc["DisplayControl / LockController"]
    dc -->|"if device owner"| owner["Device owner<br/>lockNow, lock task mode,<br/>keyguard disabled"]
    dc -->|"otherwise"| service["Accessibility service<br/>lock-screen action,<br/>foreground app events,<br/>lock guard window"]
    dc --> common["Both: wake lock to switch on,<br/>WRITE_SETTINGS for brightness,<br/>overlay for cards"]
```

| Function | Device owner (set with ADB) | Accessibility service |
|---|---|---|
| Display off | `DevicePolicyManager.lockNow()` | `GLOBAL_ACTION_LOCK_SCREEN` |
| Display on | Wake lock | Wake lock |
| Holding the lock | Lock task mode with only the launcher allowed. Android pins only what is in front, so the launcher comes to the front when it locks behind another app (`KioApp.comeToFrontWhenLocking`) and pins itself whenever it is resumed locked (`MainActivity.pinWhileLocked`) | The launcher returns to the front when another app appears and when it locks behind one, and an invisible window (`LockGuard`) takes all touches so the task bar and the notification shade cannot be used |
| Knowing the app in front | – | Window-state events |

Where the launcher's process ends, for an update above all, Android goes on with the home
screen that lies beneath, the one the tablet came with: always while the display is dark, and often while it is on. The
launcher therefore stores whether it was in front, and opens
itself as the home screen when it starts again (`HomeReturn`). `BootReceiver` starts it after an update; the accessibility
service and the access to notifications would do so too, but not every tablet has them. Coming to the front from the background needs the
accessibility service or "Display over other apps"; without either the launcher is connected and waits behind until somebody presses Home. Another app that was in front stays there, and so does one
opened from the launcher since. An app that opens over it in the dark is noticed only with the accessibility service.

The accessibility service is configured as narrowly as Android allows: it receives only
window-state changes and cannot read window content (`canRetrieveWindowContent="false"`).

Giving device owner rights back (`DisplayControl.giveUpDeviceOwner`) switches Android's lock screen on again first: Android
keeps it off otherwise.

Device owner mode has been tried on one tablet (Android 17) with the lock, calls, a timer, an alarm, a message card, switching the
display off (`lockNow`), an update in the dark, a restart and giving the rights back, with Android's lock screen on again
after that. Not tried there: safe mode.

## Lock and rest screen

`LockController` holds two independent facts: whether the rest screen is showing and whether the
pattern is required. The rest screen shows a clock or a read-only dashboard; a touch asks for the
pattern if one is set.

If the launcher locks while its dashboard is in use (`caughtInUse`), the rest screen draws nothing
and only lays its touch layer over the page, which therefore stays as it was and need not load again.
`home_after_lock` turns this off. When it locks over another app, the tiles or the settings, the clock or
the read-only dashboard appears.

The clock style "Photos" shows one of three sources, and the text in `photoFolder` tells which (`PhotoKind`). `PhotoPlaces`
passes the slide show on to it:

- `PhotoFolder`: a folder from Android's folder picker (`OpenDocumentTree`), which needs no permission for files and
  grants reading of that one folder. It can only be chosen at the tablet, where Android asks.
- `PhotoAlbum`: a folder among Home Assistant's media, read over the WebSocket API (`media_source/browse_media`,
  `resolve_media`). Each photo is fetched when its turn comes and kept scaled down, the last 500 of them. If the
  connection is lost, the album shrinks to what is kept, and Home Assistant is tried again every minute. Home Assistant
  does not say when a picture was changed, so a kept one is fetched anew after a week.
- `PhotoUploads`: photos sent over the setup page, scaled down to the display on arrival.

`PhotoFacts` reads the day and the coordinates of the shot from the file, and `PlaceNames` turns the coordinates into the name
written on the print. It looks them up in a list from GeoNames in the assets, so no server learns where a photo was taken. The list
has every populated place in Europe and elsewhere those with more than 500 people; `scripts/place_names.py` makes it. It is read
from beginning to end for each photo and not kept in memory. The place whose edge is nearest counts, its size reckoned from
its population, up to 15 km away. Copies of photos are JPEG, the format to which Android 11 can add the facts.

`PhotoFrame.run()` is called by the clock itself and cancelled when it goes out of sight, so nothing is read or
fetched in the background. `PhotoReader` decodes each photo at half the length of the screen at most, and five are in
memory at the most, since a small display has 1 GB in all. A JPEG stored in several passes (progressive, or one colour after the other) has to be unpacked as a
whole, so for it, as for other formats, the largest size allowed follows the device's memory.

```mermaid
stateDiagram-v2
    [*] --> Open
    Open --> Resting: idle time over / show clock
    Open --> Locked: display off / lock command / idle with pattern
    Resting --> Open: touch (no pattern set)
    Locked --> PatternPad: touch
    PatternPad --> Open: right pattern
    PatternPad --> Open: password for a forgotten pattern (removes the pattern)
    PatternPad --> Locked: cancel or timeout
    PatternPad --> Blocked: 5 wrong patterns or passwords
    Blocked --> PatternPad: after the pause (the pad stays and counts down)
    Locked --> Open: unlock command from Home Assistant
```

While locked, cards for messages, ringing alarms, timers and calls stay usable; whether a call may
be answered and whether the assistant may be used without the pattern are settings.

## Alarms and timers

Both are stored on the tablet and scheduled through `AlarmManager` (`Wakeups`), so they fire from
deep sleep and after a restart, without network. A music alarm asks Music Assistant to play, but
does not trust that it worked: `AudioMeter` measures whether sound really leaves the tablet.

```mermaid
sequenceDiagram
    participant AM as AlarmManager
    participant AC as AlarmCenter
    participant D as DisplayControl
    participant MA as MusicAlarm
    participant HA as Home Assistant
    participant R as Ringer

    AM->>AC: alarm time reached
    AC->>D: display on, brighten slowly
    AC-->>MA: alarm with music
    MA->>HA: music_assistant.play_media on this tablet's player
    alt sound arrives within 15 s
        Note over MA: music plays, tone stays silent
    else nothing audible
        MA-->>R: failed
        R->>R: ring the alarm tone, rising volume
    end
    AC->>HA: alarm event "ringing" (MQTT)
    opt nobody answers for 3 min
        AC->>HA: alarm event "unanswered" (MQTT)
        AC->>R: if the alarm insists: the tone instead of music, up to full volume
    end
```

An insisting alarm comes back like a snoozed one, at most twice. `FullVolume` writes down the
alarm volume before it raises it, so that it is put back even if the launcher ends in between.

The sleep timer uses `Wakeups` too. No single way silences every player, so `Silence` goes
several: it takes the audio focus and gives it back, sends the pause key, `pause` and `stop` to the media sessions
that play on the tablet, and stops the tablet's own player through Home Assistant.

## Telephone

The launcher shows the call cards and holds the settings; the phone app only speaks SIP. It keeps
neither calls nor the account: on every connection the launcher sends the account and password again.
Without the phone app, or with one signed with another key, the settings and the setup page leave the telephone's area out
(`sectionsShown`, `SetupSection.shown`); what is stored stays.

```mermaid
sequenceDiagram
    participant L as PhoneLink (launcher)
    participant S as PhoneService (phone app)
    participant P as Phone (Linphone)
    participant X as Telephone system

    L->>S: bindService
    Note over L,S: each side checks that the other<br/>is signed with the same key
    L->>S: HELLO (reply channel)
    L->>S: LINE (server, user, password)
    S->>P: line()
    P->>X: REGISTER
    S-->>L: STATE (status ready)
    X->>P: INVITE (door station)
    S-->>L: STATE (call ringing, caller)
    Note over L: call card, display on, music turned down
    L->>S: COMMAND answer
    L->>S: COMMAND keys (door code)
    P->>X: DTMF
    L->>S: COMMAND hangup
```

`Phone` keeps at most two calls: one in front and one behind it (knocking or on hold). A third
caller gets "busy". A call is handed on by SIP `REFER`, at once or by joining the call in front with the one on hold; the telephone system reports
back, and the tablet leaves once the others are connected. Such a system may say so as soon as the other telephone rings (Asterisk does),
and then what happens to a caller nobody answers is its business. After forty seconds without a word the attempt counts as failed.

Up to six doors (`DoorStation`) have a name, a number, a number to call back, buttons and a camera each. The keys of a button travel with the number of
the call they were pressed in, and the phone app compares it with who is on the line when they arrive: the launcher may be a moment behind.

The transport between the apps is Android's `Messenger`, with the whole state
sent on every change instead of deltas, so a reconnect needs no resynchronisation.

## Intercom

A door in Home Assistant or another panel rings, and Home Assistant alone decides who is connected with whom. The panels do not know each
other: a panel says "call `kitchen`", and what that stands for is known to the blueprint
`homeassistant/blueprints/automation/kiolauncher/intercom.yaml` only.

```mermaid
sequenceDiagram
    participant A as Panel A
    participant H as Home Assistant (blueprint)
    participant B as Panel B

    H->>A: targets (whom to call)
    A->>H: event call, target B
    H->>B: ring
    H->>A: reached
    Note over B: card, tone, display on.<br/>The microphone stays closed
    B->>H: event answered (a touch)
    B->>H: signal offer
    H->>A: signal offer
    A->>H: signal answer
    H->>B: signal answer
    A<<->>B: sound, straight from tablet to tablet
    A->>H: event ended
    H->>B: end
```

All of it is signed in both directions. With a door there is no other panel: the panel opens a WebRTC connection to the door's camera through
Home Assistant (`camera/webrtc/offer`), with the microphone if `two_way_audio` is among what the camera can do.

- `IntercomCenter` is free of Android and holds the rules. Like the telephone it keeps two calls, one in front and one that knocks or waits. A call has one
  partner or, once two were joined, up to three, each with a connection of its own; there is no mixer in the middle.
- A description goes to the other side only once, so it must hold the addresses this side can be reached at. The library says it is complete also while it
  does not know the tablet's network yet; `Addresses` then waits for the first one, three seconds at most.
- **Joining** is an event with both calls in it. The blueprint makes a `join` for each side out of it, and a panel takes that only for a call it has with the panel that
  asks for it. A door cannot be asked, so the panel that joins it gives the others its camera, if the automation allows that camera.
- **A door has one speaker.** Tried with go2rtc, a second one is refused. So the panel that brought the door in speaks, the others only listen;
  when it leaves, the first of those left connects anew with its microphone.
- The blueprint remembers nothing: the id of a ring is `<call>.<who calls>.<who was called>`, so every message carries its way.

## Data streams

What flows where, over what, protected how, and what of it stays. The launcher has no server of its own anywhere: every
stream begins or ends at something you entered, and none of them is needed for the clock, the alarms, the timers and the tiles.

```mermaid
flowchart LR
    subgraph tablet["Tablet"]
        L["Launcher"]
        W["Web views<br/>dashboard, live cameras"]
        P["Phone app"]
        S["Squeezelite"]
    end
    subgraph house["Your servers"]
        B[("MQTT broker")]
        H["Home Assistant"]
        M["Music Assistant"]
        X["Telephone system"]
    end
    C["Camera at the door"]
    K["Cameras in Home Assistant"]
    O["Other panels"]
    R["Browser on a phone or computer"]

    L <-->|"1 commands, states, intercom signals<br/>MQTT, TLS"| B
    B <--> H
    L <-->|"2 questions and answers, speech<br/>WebSocket, HTTPS"| H
    H -->|"3 pictures, HLS video"| L
    W <-->|"4 the dashboard<br/>HTTPS, WebSocket"| H
    K -->|"5 live picture, WebRTC"| W
    L <-->|"6 conversation with a door, WebRTC"| K
    L <-->|"6 conversation between panels, WebRTC"| O
    C -->|"7 RTSP or HTTP"| L
    L <-.->|"8 Messenger"| P
    P <-->|"8 SIP and RTP"| X
    M -->|"9 music, Slimproto and HTTP"| S
    R <-->|"10 setup page, HTTPS"| L
```

### At a glance

| No. | Stream | Who opens it | Protection on the way | When | What stays on the tablet |
|---|---|---|---|---|---|
| 1 | [Commands and states](#1-commands-and-states-mqtt) | Launcher to broker, port as entered (8883 with TLS is the default) | TLS, plain only if allowed; commands signed unless switched off | Always, once a broker is entered | Settings, alarms, timers, open messages, items on the clock |
| 2 | [Assistant, announcements, weather, titles, music for alarms](#2-questions-to-home-assistant-websocket-and-rest) | Launcher to Home Assistant | TLS with `https`; plain `http` gets the token only if allowed | While the function is in use | The names of radio stations and playlists |
| 3 | [Pictures and cameras of a message](#3-and-5-pictures-and-cameras-of-a-message) | Launcher to Home Assistant, or to the address of a picture | As 2; an address elsewhere as it is written | While the card is in sight | Nothing |
| 4 | [Dashboard](#4-dashboard) | Web view to Home Assistant or the address entered | TLS with `https`; plain only if allowed | While its page is in use | Its login and cache |
| 5 | [Live camera](#3-and-5-pictures-and-cameras-of-a-message) | Web view, WebRTC, agreed through Home Assistant | DTLS-SRTP | While the card is in sight | Nothing |
| 6 | [Sound of the intercom](#6-conversations-of-the-intercom) | WebRTC, agreed over MQTT (panel) or Home Assistant (door) | DTLS-SRTP | From a touch until the call ends | Nothing |
| 7 | [Camera at the door](#7-the-camera-at-the-door) | Launcher to the camera | None with `rtsp` and `http`, TLS with `https` | During a call with the door, and for the check in the settings | Nothing |
| 8 | [Telephone](#8-telephone) | Phone app to the telephone system | None over UDP and TCP; TLS, and SRTP if the telephone system can | Signed in always, sound during a call | Nothing in the phone app |
| 9 | [Music](#9-music) | Squeezelite to Music Assistant | That app's own, none by itself | While Squeezelite runs | Outside the launcher |
| 10 | [Setup page](#10-setup-page) | Browser or Home Assistant to the launcher, port 8765 | TLS with the tablet's certificate, a code | Only while it is switched on at the tablet | What is entered there |
| 11 | [Photos and background](#11-photos-and-background) | Launcher to Home Assistant; the background to any address | As 2, without the token | While the clock "Photos" is in sight; the background when it changes | Scaled-down copies |
| 12 | [Backup and key file](#12-files) | Nobody: a file, where somebody saves it | The backup with a password; the key file none | When somebody saves it | – |

The only ports the tablet itself **listens** on are those of the setup page and of its announcement (mDNS, UDP 5353) while it is on, one of the telephone while it signs in
over UDP, and those of a conversation while it lasts. The launcher does **not** look for updates; Obtainium does, if you use it, and a button in the settings opens it (`Obtainium`).

### 1 Commands and states (MQTT)

One connection for everything, kept by the foreground service `MqttService`: MQTT 5, or 3.1.1 for a broker that knows no other. It is a clean
session with a keep-alive of 30 seconds, everything goes at least once (QoS 1), and after a break it is tried again after a growing pause of up to 30 seconds.
Messages over 64 KB are not accepted.

```mermaid
flowchart LR
    A["Automation"] -->|"signed with kio_sign"| B[("Broker")]
    B --> R{"kept by the<br/>broker?"}
    R -->|"yes"| X["ignored"]
    R -->|"no"| S{"signature, time,<br/>not seen before"}
    S -->|"wrong"| E["command/error"]
    S -->|"good"| P["parsed into a<br/>typed command"]
    P -->|"not understood"| E
    P --> G{"allowed at the tablet?<br/>not too many?"}
    G -->|"no"| E
    G -->|"yes"| C["NotificationCenter, AlarmCenter,<br/>TimerCenter, LockController, …"]
    C --> T["HaEntities"]
    T -->|"state/…, signed/…, retained"| B
```

| Direction | What | How often |
|---|---|---|
| in | Settings and commands (`set/…`, `config/set`), messages, alarms, timers, announcements, items on the clock, telephone, intercom | When Home Assistant sends them. In a minute at most 30 messages and as many updates of them, 30 timers, 12 announcements, 60 steps of progress on the clock and 60 other items; what is over that is dropped |
| out, retained | Discovery of the entities (`homeassistant/…`), `state/…`, `signed/…`, `config`, `alarms`, `timers`, `availability` | On connecting, and when a value changes. Brightness of the room at most every 5 seconds, the other slow sensors and the diagnostics every minute |
| out, not retained | Answers to messages, events of alarms, timers and the intercom, errors | When it happens |

- What a sensor that is switched off would say is not sent, and what the broker still held of it is removed.
- The signals of the intercom (stream 6) take this way too: they name the tablet's addresses in the home network and the keys of the connection.
- **Never on this way:** passwords, the token, the pattern, the key for signed commands, photos and their names, sound, pictures of the front camera, sender or text of other apps' notifications.
- Whoever may read the tablet's topics at the broker can read all of this, so also who rang and when an alarm goes off. The broker's access rules decide who that is.

### 2 Questions to Home Assistant (WebSocket and REST)

All of it goes to the one address entered at the tablet or on the setup page, with the long-lived token. `HomeAccess` hands out both
together, and no token for an `http` address that is not allowed. Each function opens a WebSocket (`/api/websocket`) of its own and closes it afterwards; there is
no connection when none of them is in use.

| Function | Asks | Sends | Gets | Connected |
|---|---|---|---|---|
| Voice assistant | `assist_pipeline/run` | Microphone, 16 kHz mono, 16 bit, uncompressed, in small pieces; the wake word that was heard | What was understood, the answer, the address of the spoken answer | From the touch, the command or the wake word until the answer. With the wake word "In Home Assistant" all the time, the microphone with it |
| Announcement | `assist_pipeline/pipeline/get`, `POST /api/tts_get_url` | The sentence | The address of the sound, then the sound, at most 20 MB. A sound can also be named by an address elsewhere, which is fetched without the token | While it is prepared and played |
| Weather on the clock | `render_template` | The name of the weather entity | State, temperature, unit, again at every change | While the rest screen is up |
| Title on the clock, quick panel | `render_template`, `media_player.*` | The name of the player; previous, pause, next | State, artist, title | While the rest screen is up or the quick panel is open |
| Music for an alarm | `music_assistant.play_media`, `media_player.*` | Station or playlist, volume | Whether it plays | From the alarm until it is off |
| Stations and playlists | `config_entries/get`, `music_assistant.get_library` | – | At most 500 names of each kind | At the start and every six hours, while Home Assistant may change settings |
| Sleep timer | `media_player.media_stop` | The name of the player | – | When the timer ends |

```mermaid
sequenceDiagram
    actor P as Person
    participant W as Wake word (on the tablet)
    participant A as AssistController
    participant H as Home Assistant

    Note over W: microphone open, the last ten seconds<br/>in memory only, no connection
    P->>W: "Okay Nabu, …"
    W->>A: heard
    A->>H: WebSocket, token, assist_pipeline/run
    A->>H: the waiting seconds, then the microphone
    H-->>A: end of speech: microphone closed
    H-->>A: text, answer, address of the speech
    A->>H: fetch the speech
    A->>P: speaks, and turns the music down meanwhile
```

Where Home Assistant sends speech on for recognising or speaking it is decided there. The sound of an announcement is put into the cache for playing and deleted afterwards.

### 3 and 5 Pictures and cameras of a message

`HaMedia` fetches them. A **camera** is shown the best way that works, and one that failed is not tried again for ten minutes:

```mermaid
flowchart TB
    S["single picture at once<br/>/api/camera_proxy"] --> W
    W{"WebRTC offered?"} -->|"yes"| W1["LiveView, a web view<br/>straight from the camera's server"]
    W -->|"no, or nothing in 15 s"| H{"HLS offered?"}
    H -->|"yes"| H1["ExoPlayer, /api/hls/…<br/>a few seconds behind"]
    H -->|"no, or nothing in 15 s"| J{"camera_proxy_stream"}
    J -->|"answers"| J1["sequence of pictures"]
    J -->|"does not"| E["single pictures,<br/>up to five in a second"]
```

- **WebRTC:** Home Assistant only passes on what both sides say about the connection (`camera/webrtc/offer`, `candidate`). The picture then comes from the server
  that handles the camera (go2rtc, usually in Home Assistant itself), encrypted. STUN servers, which stand in the internet, are taken out of what Home Assistant names (`IceServers`);
  a relay (TURN) stays, since somebody set it up on purpose.
- **HLS** has a key in its address and goes without the token. Single pictures and sequences carry the token, but only below `/local/`, `/media/`, `/api/image_proxy/` and `/api/camera_proxy/`, and no redirect is followed with it.
- A **picture** may also come from a full address elsewhere: then without the token, and its server learns the address of your network.
- It runs only while the card is in sight and the display is on. Nothing is stored.

### 4 Dashboard

The web view loads the address entered, with the login of Home Assistant's own web page, not with the launcher's token. What the page loads beyond that (maps, pictures from
the internet) it loads as in any browser. It cannot use the microphone or the camera, and a certificate Android does not trust is refused. The view shown is reported as "Dashboard view" over MQTT.

### 6 Conversations of the intercom

| Subject | With another panel | With a door |
|---|---|---|
| How they agree | Offer and answer, signed, over MQTT; the blueprint in Home Assistant passes them on | `camera/webrtc/offer` over the WebSocket, with the token |
| The way of the sound | Straight from tablet to tablet. No STUN and no relay: both have to reach each other in the network | To the server that handles the camera, or through a relay if one is set up in Home Assistant |
| What flows | Sound both ways, no picture | Sound both ways, if the camera can; its picture to the tablet |
| Several at once | One connection to each of the others, at most three; no mixer in the middle | One panel speaks, the others listen, each over a connection of its own |

The microphone opens with a touch on "Answer" or on a name, never by a command; muted or on hold, silence is sent. Home Assistant learns who speaks with whom and
for how long, but hears nothing between panels. Nothing is recorded.

### 7 The camera at the door

`DoorCamera` asks the camera itself, past Home Assistant, so that the picture is there even when Home Assistant is not. Over `rtsp` the video comes inside the RTSP connection (TCP, no ports of its own);
over `http` or `https` it is a sequence of pictures, or a single one fetched up to five times in a second. User and password go only to this address, hashed if the camera asks for that ("Digest"), and no redirect is
followed. Sound is not played: it belongs to the call.

### 8 Telephone

```mermaid
flowchart LR
    U["Card, settings"] <--> L["PhoneLink<br/>launcher"]
    L <-->|"account, commands /<br/>state of the call<br/>on the tablet only"| P["PhoneService<br/>phone app"]
    P <-->|"SIP: signing in, ringing,<br/>UDP, TCP or TLS"| X["Telephone system"]
    P <-->|"RTP or SRTP: sound,<br/>door codes as key tones"| X
    L -->|"state, caller"| B[("MQTT")]
```

The launcher holds the account and sends it to the phone app at every connection; only an app signed with the same key gets it. The microphone belongs to the phone app and
is open during a call only, so the launcher never touches the sound of a call. With TLS the sound is encrypted if the telephone system can do that; if it cannot, the call goes on without.
What the call costs in privacy goes over MQTT: that it rings, who calls, that it ended.

### 9 Music

The launcher plays no music from the network itself. It starts and stops the app Squeezelite, which Music Assistant sees as a player; station, title and volume go through Home Assistant
(stream 2). For the quick panel it also reads title and state of whatever plays on the tablet from Android's media sessions, and passes them on to nobody.
Whether sound really comes out is measured on the tablet (`AudioMeter`) and never recorded.

### 10 Setup page

`SetupServer` runs only after somebody switched it on at the tablet, and ends after ten minutes without use. A browser signs in with the code on the tablet's display. The page sends the settings to the browser, never a
stored secret, only whether there is one; it takes settings, secrets, photos, a background, a certificate and a backup. The
key for signed commands is shown there, because it has to get into Home Assistant somehow.

Programs use the same server under `/api/v1` (`SetupApi`), described in [`openapi/setup-v1.yaml`](openapi/setup-v1.yaml); a unit test compares the
description with the code. It offers what the page offers, through the same `SetupForm`, and tells the state of the connections. While the page is on
the tablet announces `_kiolauncher._tcp` with its id, port and version of the interface (`SetupBeacon`). Mostly such announcements do not leave the
network; from another one the address is typed in. The port is always the same, so that a firewall can let it through.

### 11 Photos and background

- **Folder on the tablet:** read through Android's file picker, nothing goes over the network.
- **Album in Home Assistant:** `media_source/browse_media` and `resolve_media` over the WebSocket, then each photo from the signed address Home Assistant gives, without the token. The last 500 stay, scaled down, with the day and the place to about a kilometre.
- **Uploaded:** over stream 10, scaled down at once.
- The name of the place comes from a list in the launcher. No server is asked.
- A **background** given as an address is fetched once and kept, and again when Home Assistant asks for it; without the token, so its server need not be Home Assistant.

### 12 Files

The backup is written where somebody chooses in Android's file picker, or downloaded from the setup page: settings, tiles and alarms, encrypted with the password chosen, without secrets. The file
`kiolauncher.jinja` holds the key for signed commands readable and belongs into Home Assistant only.

### Inside the tablet only

| From | To | What it is for |
|---|---|---|
| Front camera | `MotionWatch` | Compared as a coarse grid of 16 × 12 fields, two or three times in a second, in memory. Out goes only "motion" or "no motion" |
| Microphone | Wake word | About ten seconds in memory. Nothing goes out before the word was heard |
| Loudspeaker | `AudioMeter` | Whether it is quiet: for the alarm that has to ring, and for the sensor "Audio playing" |
| Accessibility service | `KioApp` | Which app is in front. Not what it shows |
| Notification access | Tiles, quick panel | How many wait, and what plays |

## Data on the tablet

| What | Where | Protection |
|---|---|---|
| Settings | Jetpack DataStore (preferences) | App-private storage |
| MQTT password, Home Assistant token, SIP password, pattern hash, hash of the password for a forgotten pattern | SharedPreferences `secrets` | AES-GCM with a key in the Android Keystore; the pattern and its password additionally as salted PBKDF2 hashes |
| Alarms, timers, open messages, items on the clock, whom the intercom can call, radio stations and playlists | JSON files in app-private storage | App-private storage |
| Background image, uploaded photos, up to 500 photos of an album | Copies in app-private storage | App-private storage |
| Dashboard login | WebView storage | App-private storage |

Backups are switched off (`allowBackup="false"`). Secrets never leave the tablet over MQTT.

## Protections

What is built in against misuse. What is still a problem is in [known problems](security.md).

**Secrets**
- MQTT password, Home Assistant token and SIP password are stored encrypted (AES-GCM, key in the
  Android Keystore) and are neither readable nor settable over MQTT; nor is the key of an uploaded
  certificate for the setup page. The setup page and the
  settings never show a stored secret, only whether one is stored.
- The pattern is stored as a salted PBKDF2-HMAC-SHA256 hash and compared in constant time.
- A first pattern is stored only together with a password for the day it is forgotten (`RecoveryPassword`, salted
  PBKDF2 with 200 000 rounds). The right password removes the pattern and itself and unlocks; wrong ones are counted
  with wrong patterns. It is typed on keys the launcher draws (`RecoveryEntry`): Android's keyboard is another app's
  window, which the lock guard covers, key events are dropped while locked, and no other app's keyboard is to see this password.
  So the password is made of what those keys have. Like the pattern it exists only at the tablet: not over MQTT,
  not on the setup page, not in the backup.
- Android backups are off, so settings and secrets do not leave the tablet that way.
- The phone app keeps neither calls nor the account, which it receives on each connection. The
  telephone library runs without its databases.

**Input from MQTT**
- Every payload is parsed into a typed command; unknown keys and invalid values are refused and
  reported on an error topic. Texts are cut to fixed lengths, addresses longer than 2000 characters are refused, lists are limited (four answer
  buttons, six door buttons, twelve items on the clock), numbers have ranges.
- Addresses must be `http` or `https`. Downloads are limited to 20 MB; a background must be served
  as an image.
- The access token is added to a download only for a path on the Home Assistant server itself,
  never for a full address taken from a message.
- Remote settings are off by default and are switched on, as a whole, at the tablet or on the setup page. Signed commands are on by default,
  and the launcher makes its key at the first start (`KioApp.ensureDeviceIdentity`); an installation of version 0.1.0 goes on without until somebody sets them up (`signedOnlyStored`). The broker credentials, the token,
  the SIP account, the topic prefix, the pattern, the switch for the pattern lock, the switches for unlocking and
  for calls from Home Assistant and the accepted certificates of the broker and the telephone system are not remote settings.
- While the tablet waits for the wake word itself, there is no connection for sound at all: it is
  opened after the detection. About ten seconds of sound wait in memory for it, so that a sentence
  spoken without a pause arrives whole; nothing is written to storage. A constant stream
  to Home Assistant instead cannot be chosen from there.
- The Home Assistant address, to which the token and the assistant's microphone go, can be set at
  the tablet and on the setup page only. `config/set` refuses it and says so on `config/error`.
  Left empty, the server of a dashboard entered there is stored; a dashboard address
  set over MQTT later does not move it. A first dashboard address that came over MQTT never becomes it by itself:
  the settings and the setup page show that server and ask to have it entered (`DashboardUrl.homeAssistant`).
  A backup without a Home Assistant address can bring one from its dashboard; its servers are named before, and a stored token is dropped then.
- `UNLOCK` works only with "Home Assistant may unlock", which is off by default and neither readable nor settable over MQTT.
- The numbers of the door intercoms and the key tones of their buttons are set at the tablet or on the setup
  page, or come with a backup restored there, never over MQTT, so `door` over MQTT can only call those intercoms and send those codes. For that call the microphone
  is switched off from the start. While somebody is on the line only the codes of their own door are sent, to anybody else none.
- A call is handed on by a touch at the panel only; no command over MQTT does it.
- The address and user of the camera at the door are neither readable nor settable over MQTT, as some cameras want a key in the address; the password is in the Keystore-encrypted store. An address with
  `user:password@` is refused. Another server entered at the tablet, or the same one with less protection, on the setup page or by a backup, drops the password (`DoorCameraAddress.sameServer`). Redirects are not followed.
- Whom the panel offers to call (`sip_targets`) is readable but set at the tablet or on the setup page only, like the
  door intercom: a touch on a familiar name must not lead to a number that came over MQTT.
  Home Assistant may *propose* names and numbers (`NumberProposal`): only signed, only while signed commands are required, never codes or cameras. The panel shows
  each change with the number it replaces, and nothing counts before somebody accepts, with the pattern where the lock is on. If the numbers
  changed meanwhile, it asks again. A proposal that would leave the first door without a number, and so make every caller the door, is refused,
  and so is one that would give other numbers to a door with codes (`NumberProposal.movesCodes`): who proposes reads the numbers without a signature.
- A sound for an alarm or a timer that arrives over MQTT must be a sound in the tablet's media store (`RemoteTone`), so a
  message cannot have the tablet fetch and play an address or open another app's file. A file chosen at the tablet stays possible.
- The broker is told in the MQTT 5 connection that the tablet takes 64 KB (`MqttLink`), and delivers nothing longer; a broker
  that knows only MQTT 3.1.1 cannot be told, which the settings say. Retained messages on command topics are dropped
  (`HaCommands.onMessage`), so no command is carried out again at every connection. `homeassistant/status` makes the tablet
  announce itself, and an `offline` on `availability` makes it confirm its signed states, each at most every ten seconds.
- While the tablet itself speaks an announcement, rings or plays an alarm's music, the assistant does not wait for its wake word and `set/assist`
  is refused; an announcement waits while somebody talks with the assistant (`KioApp.ownSound`, `Announcer`).
  A conversation that is open when the tablet begins to sound is ended (`AssistController.start`), and an alarm's music
  counts as sounding until its player was told to stop (`MusicAlarm.playing`). A message can therefore not speak an
  order into the tablet's own microphone through the launcher. Other loudspeakers in the room can, and so can the
  tablet's music player when it is started from Home Assistant directly.
- A path in an announcement gets the token only below `/local/`, `/media/` and `/api/tts_proxy/` (`Announcement.tokenAllowed`).
  The WebSocket to Home Assistant follows no redirect, so the token goes to the address entered and nowhere else.
- `dial` and `answer` on `call/command` are ignored unless "Home Assistant may start and answer
  calls" is on. That switch is off by default and is neither readable nor settable over MQTT.
  Ending, declining and holding a call and the door codes work without it.
- **Signed commands.** With "Only accept signed commands" on, `HaCommands.onMessage` passes on only what `SignatureGate` let
  through: an envelope `{"p", "t", "s"}` whose signature fits the key, the topic it arrived on, the time and the text
  (`Signature.mac`, built like an HMAC out of SHA-256 over texts, because that is all a Home Assistant template can compute), not older
  or newer than a minute, not seen before and not from before the launcher started. That is decided at one place, before anybody
  looks at what a message says; only `homeassistant/status` and an `offline` on `availability` are taken unsigned, and all they do is have the tablet announce itself or confirm its signed states. With the switch off an unsigned message counts as before,
  an envelope must still be good. The key is made on the tablet, kept in `Secrets` and leaves it only in the file for Home Assistant
  (`SignatureFile`), saved at the tablet or downloaded from the setup page: never over MQTT, not in the backup, not logged. The
  switch cannot be set over MQTT and is not published, though whoever reads at the broker can tell how it stands from the announced entities,
  which carry a template then, and from the refusals. It is not in the backup, and can be switched on only after Home Assistant
  has signed once with the current key (`SignatureSetup.required`), at the tablet and on the setup page alike. A new key leaves the switch on.
  Entities sign through a `command_template` (`Discovery`); the answer on `notify/response` carries the tablet's signature.
  So do the answers on `announce/result` and `numbers/result` and the events of alarms, timers and the intercom, for programs that check them; the event entities do not. The lists of alarms and timers,
  the lock, motion and the call (`Keys.SIGNED_STATES`) are signed on `signed/<key>`, but only once a check has succeeded, because an entity that checks shows nothing without
  the file. The entities of the lock, motion and the call refuse what is older than a minute or older than the state they have; the time of that is kept as their attribute `signed`,
  as a template has no other memory (`SignatureFile.state`). What the broker kept over a restart of Home Assistant is therefore refused as well, and the tablet signs it anew when `homeassistant/status` says `online`,
  when its clock was set (`HaEntities.announceSoon`), and when anybody but itself says `offline` on `availability` or a check of the signature succeeds (`HaEntities.confirmSoon`). It also does so every five minutes while it is awake
  (`HaEntities.keepConfirming`): an `offline` over 64 KB makes Home Assistant forget the time too, and the broker does not deliver it to the tablet.
  A change of the topics takes back that a check has succeeded (`Config.doubtingSignature`), and what the settings say about the last one.
  In the file the key sits inside a macro that cannot be imported, and that macro uses filters only, which a template that imports
  the file "with context" cannot replace by functions of its own. The time comes from a function, which can be replaced, so `kio_sign`
  compares it with the clock by a filter and signs only for the present moment. Message, time and signature of a command that was taken are
  not kept; only the time of the last one is, so that none from before a restart is taken again. Once the key has been found good, a check
  that fails changes nothing, because anybody at the broker can send one.
- What is wrong with a command is reported on `command/error` with fixed texts, never with what was sent; only the name of an unknown icon is repeated, if it has the form of a name.
  `UNLOCK`, `dial` and `answer` are not commented on at all, or the answer would give away how their
  switches stand. At most 30 reports a minute.
- Which page is in front and the path of the open dashboard view are published. The path is given only
  for the dashboard's own host and port, without query and fragment, and not for `/auth/` and `/api/`, where Home Assistant
  hands around codes that let somebody in. Whoever may read the tablet's topics can follow what is opened on the panel.

**Android surface**
- The accessibility service receives window-state changes only and cannot read window content.
- Notification access is used for four things: the number of waiting notifications per app, never
  sender or text; pausing whatever plays when the sleep timer ends, for which only the state of the media sessions is
  looked at (Home Assistant can set that timer, also while the panel is locked); pausing a film whose app was just left for the launcher, for which the state, the
  kind of sound, whether an album is named, and what the app declares about itself are looked at, at that
  moment (which apps were in front since the launcher was is held in memory until then); and, only while the quick panel is open, title, artist, app and state of what
  plays on the tablet, with play, pause and skip. Titles are cut to a fixed length and are not
  stored, logged or sent over MQTT. The quick panel does not exist while the panel is locked;
  without a pattern lock, anybody at the screen can control what plays.
- The quick panel asks Home Assistant for the tablet's own player over a connection of its own,
  signed in with the token, to the address set at the tablet or on the setup page. It ends when the quick panel closes.
- Motion detection compares pictures on the tablet and neither stores nor sends them.
- Exported components are limited to what Android requires (home activity, accessibility service,
  notification listener, device admin receiver), each guarded by the matching system permission.
- The phone service checks on every message that the sender is the launcher and is signed with
  the same key.

**Encryption**
- No connection that would carry the broker's password, the token or commands goes without encryption unless somebody has switched on "Allow
  unencrypted connections" at the tablet or on the setup page. It cannot be read or set over MQTT, and a backup can only switch it off. `HaBridge` then does not
  connect, and `DashboardController` neither loads an `http` address nor follows a link or redirect to one. A page that came
  without encryption is replaced when the switch goes off or its address changes to `https`, also while another app is in front.
- The telephone over UDP or TCP and the camera at the door do not ask for that consent: many of these devices offer nothing else ([security](security.md#unencrypted-connections-can-be-allowed)).
- `MqttLink` decides about every reconnect by itself, so a connection that is waiting to try again does not come back once
  the settings no longer allow it.
- A connection to Home Assistant that began with `https` does not go on to an `http` address a server redirects it to
  (`StayEncrypted`, and `HaSocket` before it sends the token).
- Whatever sends the token gets address and token together from `HomeAccess`, which leaves the token out where it may not go.
- The assistant's spoken answer is fetched from a path on Home Assistant or from a full `https` address, without the token
  (`SpeechAddress`); a full `http` address only where Home Assistant itself is reached without encryption, and nothing with
  another scheme, such as a file on the tablet. Only the address that is named is judged, not one its server redirects the
  player to.
- An installation from version 0.1.0 that used such a connection keeps it (`Settings.read`); the settings mark it.

**Certificates**
- MQTT over TLS uses version 1.2 or 1.3. A certificate Android does not trust makes the connection
  fail until somebody accepts exactly that one at the tablet or on the setup page; a changed one is refused again.
- Besides the authorities Android brings along, the launcher trusts those somebody installed in
  Android's settings, for the dashboard, Home Assistant, the broker and downloads alike. Only where a broker certificate was accepted at the
  tablet or on the setup page does nothing but that one count. That is what makes a
  home server with an authority of its own work without plain HTTP. It also means that whoever
  holds the key of an installed authority can read and change these connections, the access token
  included. Installing one takes somebody at the unlocked tablet.
- An authority of one's own belongs in the user store. The WebView counts everything in Android's
  system store as a public authority and refuses its certificates for names that exist only at home.

**Dashboard**
- Over MQTT the dashboard can be moved to another page, not to another server: an address is taken
  only if it is on a server that an address entered at the tablet or on the setup page already points to. A tablet
  without any address takes the first one.
- The server in an address is read strictly (`DashboardUrl.server`): a name of ASCII letters, digits, `-`, `_` and `.`
  or an IPv6 address in brackets, and a port from 1 to 65535. A name that ends in a number is an IPv4 address of four
  decimal parts or nothing. A user name and password may stand before it, in
  characters that end a server name for no reader and with a single `@`; they do not count when servers are compared, but over MQTT only those already stored are taken (`DashboardUrl.remoteAllowed`). An encoded
  character in the name, a backslash, a space or a control character make it no address, so that the launcher, the WebView and the client for
  Home Assistant cannot find different servers in one text. Names are compared without regard to case and otherwise
  as written; port 80 with `http` and 443 with `https` is the same as no port, and no other port is. A stored address that names no server this way keeps the first one from outside away as well,
  and counts as one that came over MQTT when the address of Home Assistant is left empty.
- The WebView does not follow links, redirects or forms that leave the host of the configured
  address. A sign-in through another host therefore does not work in the panel.
- No JavaScript interface is exposed to pages. TLS errors are not skipped: a bad certificate
  cancels the load, and `CertificateProblem` picks the text that says why. Pages cannot open further windows.
- To change the view without loading the page anew, the launcher runs a fixed script of its own in the
  open Home Assistant page: only on the same scheme, host and port, with the path passed as an
  escaped text (`ViewSwitch`). If the page does not follow, the address is loaded instead.
- The read-only dashboard on the rest screen, and the dashboard page that stays in sight when the panel
  locks, are covered by a layer that takes every touch. While locked, keys of a keyboard are dropped
  except Back, volume and the like. Home Assistant's sign-in page is never left in sight.

**Photos from Home Assistant**
- The album is chosen at the tablet or on the setup page, never over MQTT.
- Pictures are fetched only from the configured Home Assistant (same scheme, host and port), without following redirects. The
  address is signed by Home Assistant, so the token does not go along (`AlbumJson.address`).
- A token that was refused is not tried again until it or the address changes, since Home Assistant can ban a device for that.
- The kept copies carry of the camera's notes only the day and the place to about a kilometre.
- Another choice deletes the photos kept from the album before, and gives back the access to a folder.

**Pictures and cameras in messages**
- The token goes only to the configured Home Assistant and there only to fixed paths (`HaPath.tokenAllowed`), without following redirects. Web addresses are
  fetched without it.
- One request finds out whether the token is accepted before several tiles ask at once; a refused one is not tried again until it or the address changes.
  A picture that is answered with 401 without the token is not asked for again either, and after ten such addresses nothing is asked for without the token until the launcher starts anew or the address or token changes:
  Home Assistant counts these as failed attempts to sign in and may ban the tablet.
- WebRTC runs in a WebView with one page of the launcher's own (`assets/live.html`), which may load nothing. `LiveView` carries what it has to agree with the
  camera, so the page never sees the token. STUN servers are taken out of what Home Assistant suggests: they stand in the internet and would learn of
  every look at a camera (`IceServers`).
- What is read is bounded: 8 MB for a picture, 4 MB for one of a sequence. Stills are decoded one after the other, those of the camera at the door apart from the others, and one in a message
  that is too large or no picture is not fetched again while it is in sight. What the video player throws over a camera's answer is caught on its own thread (`VideoPlayer`), so nothing that goes wrong with a picture ends the launcher (`Pictures.keepShowing`). Pictures are decoded no larger than they are shown, and neither stored nor logged.
- Streams run only while their page is in sight, the display is on and the launcher or its window over another app is in front.
- Messages that only change pictures or progress (`update`) have a limit of their own, so that they do not use up the room of real ones.
- A stream whose picture stands still for five to ten seconds is ended: an old picture must not pass for what happens now (`VideoPlayer`).

**Backup**
- A file is encrypted with AES-256-GCM, so one that was changed does not open. The key is made from the password with
  PBKDF2 (HMAC-SHA-256, 600,000 rounds, a random salt per file). Files from before there was a password are still read, with a warning.
- A file is written and read only from the settings at the tablet or, after signing in, on the setup page; never over MQTT. Passwords (except one written into an address), the token, the
  pattern, the accepted certificates and the choice of the photos are not in it.
- Restoring drops a stored password or the token before the new address is stored, if the server it
  belongs to changes: broker (host, port, or encryption switched off), Home Assistant (scheme, host, port) or telephone
  system (address, or TLS given up). Unknown servers are named before anything is replaced.
- A file can take permissions away (settings, unlocking and calls by Home Assistant, unencrypted connections) but not give them, and
  cannot switch on the constant microphone stream.
- Size, depth and every value are checked; what does not fit is left out and named.

**Setup web page**
- Off by default; can be switched on only at the tablet, never over MQTT.
- Whoever has signed in can change every setting, those Home Assistant may not change included: the servers,
  the switches for unlocking and calls, the constant microphone stream. The exceptions: the pattern and the password for a forgotten pattern can only be set, changed and
  removed at the tablet, and the lock switch is refused while there is none. Tiles and alarms are not on the page (a restored backup
  replaces them).
- What the page shows and what it takes are the same list (`SetupForm`), one area at a time; a field that is not in it, or not
  offered on this tablet, is ignored, and a switch that was not on the page yet when it was opened keeps its value. Values follow the rules for Home Assistant (`ConfigJson`, one setting at a time) wherever these cover them. One invalid value
  and nothing of the area is stored. A unit test fails if a setting is missing on the page,
  apart from the few it names, such as the choice of the photos, which has a page of its own (`PhotoPage`).
- When the broker or the telephone system changes, its accepted certificate is dropped, as at the tablet. When the broker, Home Assistant or the
  telephone system changes or gives up its encryption, another certificate of the broker or the telephone system is accepted, or unencrypted connections are allowed for a server that was held back until then, the stored password or token is
  dropped before the change is stored, unless a new one came with the same form.
- Permissions are Android's: the page only says that one is missing, the tablet asks.
- HTTPS only, TLS 1.2 and 1.3. A call without encryption gets no answer.
- The tablet makes the certificate itself (`SelfSigned`): P-256, 825 days, the longest Apple documents for
  its systems, for servers only and no authority. Its key is created in the Android Keystore and cannot be
  read out. It is made anew only when it has expired, or was made with a clock that was ahead. The tablet
  shows the SHA-256 fingerprint to compare with the browser's.
- An uploaded certificate is checked before it is used: key and certificate belong together, not expired, for
  servers, RSA from 2048 bits or P-256/P-384. It is stored encrypted like the passwords, is never replaced by
  itself, is not in the backup, and can be dropped on the page and at the tablet.
- **Pairing** (`Pairing`, for `/api/v1`): a second code, twelve random characters (60 bits). Both sides prove that they know it with an HMAC over a random number of
  each, the certificate and the device id, under a key derived with 200 000 rounds of PBKDF2; the tablet goes first. The code is never sent, and with
  somebody in between the certificates differ. One pairing per code. The token that follows is computed on both sides and never sent back, is good for half an hour, and ends with the page. With an
  uploaded certificate pairing is refused, as others may have its key. Requests a browser sends for a site (`Origin`) are refused. What waited for others to finish
  storing is checked once more before it is stored.
- Addresses and the passwords that belong to them are stored under one lock (`Secrets.together`), whether they come from the page, a program, a backup or the form at the tablet.
- Switching off closes open connections; a certificate still on its way is not taken any more.
- Needs a random six-digit code shown on the tablet. Five wrong codes switch it off. It also
  switches itself off after 10 minutes without use, on "Save and switch off" and on every restart.
- Session cookie with `Secure`, `HttpOnly` and `SameSite=Strict`; form posts from another origin are refused;
  request head and body are limited in size, and a request has 30 seconds, a whole connection about 40. Only somebody signed in may send files, for which there are two minutes more; a picture may have 10 MB.
- Photos for the slide show may have 500 MB together and take 15 minutes. They are written to storage while they arrive (`Multipart`),
  never held in memory together. Each is decoded and stored anew, which drops what the camera noted except for the day and the place, rounded to a hundredth of a degree (about a kilometre). File names
  are cleaned, at most 500 photos are kept, and about 300 MB of storage stay free.
- It answers only at the addresses the tablet shows: a connection that arrives another way, from another app over
  localhost or at an address reachable from outside the network, is closed without an answer and without a try at the code.
- A backup sent by a browser changes nothing before a second page has been confirmed; a program says in one request that it replaces everything. An id used once ties the answer
  to the backup that was shown, and one that waits is dropped when the page goes off.

**Intercom**
- **A conversation begins by a touch only.** `IntercomCenter.answer` and `call` are reached from the card and the list, never from a command, and there is no
  command for either. A touch counts for the call that was on the screen for half a second at least, not for one that has just taken its place. Taking a held call back, switching the microphone
  on again, changing and joining ask as well whether calls may be taken now (`mayAnswer`), and calling somebody needs an unlocked panel.
  Without a touch the microphone opens again in two cases, both within a conversation somebody began here: a call that waited goes on when the one in front ends (`drop`), unless it was put on hold by hand
  or the panel is locked and calls may not be taken; and a panel that listened to a door takes over from the one that spoke with it (`takeOver`).
- It does nothing unless signed commands are required (`HaCommands.onIntercom`), whatever the switch says. The switch is a setting of the tablet: not over MQTT, and a
  backup cannot switch it on.
- What panels say to each other is taken only if it describes one encrypted line for sound: no picture, no data, at most 16 KB and 40 addresses (`IntercomJson.isSoundOnly`). The addresses themselves are
  not restricted.
- The one that was called names whom it takes the call to be for, and the panel that called compares it (`target`), so a call to the kitchen cannot be answered by the hall. An id that is over is
  refused for 150 seconds, longer than a signature counts.
- A call that is ringing is not connected: the picture of a door is fetched without its sound, and between panels nothing flows before a touch.
- Limits: an hour for a conversation, joined ones counted from the older; 20 seconds to connect; rings of doors, ends and lists each have a limit of their own beside that for calls between panels, so that a flood of one does not keep the others away.
- On a locked panel where calls may not be taken, the card offers to decline and to unlock (`LockedNote`), and hides the buttons; the telephone's card does the same. Above another app "Unlock" brings the launcher to the front. The pattern is asked for above the card, with the same count of wrong tries.
- The library writes the addresses it finds into Android's log; that is switched off (`WebRtcLine`).
- The doorbell blueprint takes each answer once, for its own ring only, and a button for 15 seconds.

**Lock**
- Five wrong patterns or passwords for a forgotten pattern, counted together, block the pad: 30 seconds, then 1, 2, 5
  and from then on 10 minutes each time (`TryLimit`). Count and end of the pause are stored, so a restart gives no new tries.
- After a start nothing can be touched before the launcher has read whether it is locked (`LauncherRoot` waits for
  `LockController.decided`), and whatever the lock forbids asks `LockController.closed`, which is true until then.
- Where neither the accessibility service nor device owner rights are there, the lock holds the launcher's own window only.
  The settings say so in red where the lock is switched on and mark the section.
- Locking closes open dialogs, which would lie above the lock. Settings left open are closed when Home
  Assistant unlocks: they ask for the pattern.
- With the accessibility service, an invisible window takes all touches while locked, so the task
  bar, the status bar and the notification shade cannot be used; any other app that comes to the
  front is covered by the launcher again.

**Build and logs**
- Dependencies come from Maven Central and Google's repository with fixed versions, but without
  Gradle's dependency verification.
- The phone app and the launcher trust each other because they are signed with the same key, so
  that key must stay private.
- The library now and then reports a call with another Java object than before (seen on a tablet, in 2 of 20 calls). The
  phone app therefore recognises calls and accounts by the native object behind them (`Phone.isOf`); compared by the Java
  object, an answered call went on being shown as ringing. Tried on an emulator with other objects forced on it.
- Every three seconds the phone app compares the call it shows with what the library says it is doing (`Phone.check`),
  and catches up on a report that was missed, of a call or of signing in. Both apps log the course of a call under the
  tag `KioPhone`, without number or name.
- The phone app opens no port for calls where it signs in over TCP or TLS (`Phone.listenOnlyWhereNeeded`), and ends
  the telephone when the launcher's process ends, whoever else is bound to its service. The first was tried on a tablet over
  TCP and TLS; the second has not been tried on a tablet yet.
- Over TLS the library is told whom to believe (`Phone.protect`, `TlsTrust`): everybody Android trusts, with the name in the
  certificate checked, or, once somebody accepted the certificate a telephone system made itself, only that one and what was issued with its key.
  The name is not checked then, because such a certificate seldom fits the address. The launcher keeps the whole
  certificate (`sipCert`), not only its fingerprint, because the library compares certificates, not fingerprints.
- The library does not say why a connection failed. The phone app therefore opens one of its own that only looks at the
  certificate and never completes. Only one that is signed with its own key and valid today is offered: the library does
  not accept any other by itself, only through its authority.
- Each time an account signs in over TLS the connection there was is closed first. The library would use it on, and a
  certificate that was just forgotten would go on being trusted.
- With TLS calls made at the tablet offer encrypted sound (SRTP). If the telephone system refuses that, the library calls once
  more without. The refusal comes over the encrypted connection, so nobody between the tablet and the telephone system can forge it. The microphone stays
  off for a door button in the second attempt too (measured on a tablet).
- A changed account signs in only once the old one is signed out, or has not been answered for two seconds
  (`Phone.leave`): both use one connection, by which a telephone system may tell devices apart, so a late sign-out of
  the old account would sign out the new one too. Until then calls are neither made nor taken. Changes that follow each
  other within 0.3 seconds count as one.
- The other side of a call cannot send the tablet on to somebody else. Left to itself the library follows such a transfer
  (SIP REFER) without asking, to any number and any server, with the microphone open and also while locked; that is
  switched off (`PhoneCore.create`), and a call the app did not begin is ended (`Phone.outgoing`).
- Nor can a new call take the place of the running one by itself (SIP `Replaces`). The library would answer it, with the
  microphone open even if the running call is muted or on hold. That is switched off in the same place, so it rings like
  any second call, and a call that is reported as connected without having been taken here is ended (`Phone.connected`).
  One case stays: where the new call names the same caller as the running one, the library moves it under the call it
  has already and reports nothing, whatever the setting says; see [security](security.md).
- Both were tried on an emulator over UDP, each barrier alone, and on a tablet: the transfer over TCP, the replacing call over UDP. The two settings are not part of the library's documented
  functions: try them again after an update of Linphone.
- The library's `Core` is started once and kept, also while no account is entered, and the phone app's process ends with
  its service or with the launcher (`PhoneCore.create`, `PhoneService.end`). Each start leaves a listener with Android
  that Linphone 5.5.52 never takes back; past about fifty a call rings at the telephone system while the tablet shows
  nothing.
- The launcher's activity takes the wish to light the display from the launcher itself (`WakeWish`), not from an intent
  extra, which any app could send.
- Diagnostic lines in Android's log hold no secrets or message payloads as far as a search for
  obvious cases showed.

## Design decisions

| Decision | Reason | Price |
|---|---|---|
| MQTT with discovery as the base, and a custom integration on top of it that is not required | The tablet works with any broker and nothing installed in Home Assistant; what needs several tablets or a dialogue is in the [integration](https://github.com/OneAndOnlyBaka/ha-KioLauncher), which speaks the same topics | Authorisation is only as fine as the broker's access rules |
| Dashboard in a WebView instead of own cards | Every dashboard works as it is | A large, memory-hungry component; the launcher has to recover from a crashed renderer |
| Accessibility service as an alternative to device owner | Setup without a computer | A weaker lock, and a permission people are rightly wary of |
| Own alarm clock instead of Home Assistant's | Rings without network and server | A second place where alarms live |
| Wake word detected on the tablet (microWakeWord models, LiteRT) | No constant microphone stream through the network, no engine needed in Home Assistant | Up to 7 MB of native code per processor type; three fixed English phrases |
| Telephone as a second app | Launcher stays small | Two APKs that must share a signing key |
| WebRTC library in the launcher for the intercom, not the WebView | A page in the WebView gets no microphone above another app, and its echo cancellation cannot be steered; the library also mixes several partners | About 19 MB more in the app, native code that has to be kept up to date, ARM only |
| Intercom through blueprints, without a server of its own | Nothing runs beside Home Assistant; who may call whom is seen and changed there | Every panel connects with every other one, so four is the most; Home Assistant has to be up to set up a call |
| Squeezelite not bundled | No GPL code to build and ship; updates come from F-Droid | One more app to install |
| No dependency-injection framework, one activity | Few moving parts for a small code base | `KioApp` knows everything |
| Cards shrink as a whole until they fit (`FittingColumn`) instead of scrolling | A button nobody sees is not pressed, "Hang up" above all | On a very low display with a call and a timer at once, writing and buttons are at 60 percent |
| Messages lie beneath calls and ringing alarms, and only as many are shown as stay readable (`CardPile`) | A card that arrives while it rings must not lie under the finger that declines or stops | A message without `call` cannot be answered during a call |
| Clock scenes drawn in code (Compose canvas) | No image assets to license, scales to any panel | Drawing code is long |

## Tests

Unit tests (about 120 test classes in `app/src/test` and `phone/src/test`) cover what can be tested without a device: discovery
payloads, parsers for every MQTT command, settings as JSON, the pattern hash, alarm and timer
arithmetic, tile order, time formats. Run them with `./gradlew test`.

Everything that needs a device was tested by hand and with scripts over ADB, most of it on one tablet, against
a backend in containers (`dev/compose.yaml`: Mosquitto, Home Assistant, Music Assistant, speech
services; `dev/setup-asterisk.sh` for a telephone system). There are no instrumented tests.
