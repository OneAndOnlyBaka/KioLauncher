# KioLauncher and Home Assistant

There are two ways, and they go together:

- **With the [KioLauncher integration](https://github.com/OneAndOnlyBaka/ha-KioLauncher)**, the short one. It sets tablets up, signs by itself, and has actions in which
  you choose tablets, rooms, floors or groups instead of writing topics and JSON.
- **Over MQTT alone**, without anything to install. Everything the launcher can do is described here for this way.

The entities below are there in both, and what you have built over MQTT goes on working when the integration is added.

| You want to | Action of the integration | Over MQTT |
|---|---|---|
| Ask or tell something | `kiolauncher.send_message`, `send_template`, `update_message`, `remove_message` | [`notify`](#messages-with-answers) |
| Write on the clock | `kiolauncher.show_on_clock`, `remove_from_clock` | [`clock/item`](#items-on-the-clock) |
| Show appointments on the clock, and be reminded | [Calendar](https://github.com/OneAndOnlyBaka/ha-KioLauncher/blob/main/docs/guide.md#calendar) in the options of a tablet | An automation with [`clock/item`](#items-on-the-clock) |
| Speak | `kiolauncher.announce` | [`announce`](#announcements) |
| Show a page | `kiolauncher.show_page`, or the choice **Page** | [`set/show`](#showing-a-page) |
| Set alarms | `kiolauncher.set_alarm`, `control_alarm`, `delete_alarm`, `set_vacation` | [`alarm/set`](#alarms) |
| Set timers | `kiolauncher.start_timer`, `control_timer` | [`timer/set`](#timers) |
| Play music | `kiolauncher.play_music`, `fetch_music`, `stop_music` | Music Assistant itself |
| Ring a door | `kiolauncher.ring`, or the blueprint of the integration | [Blueprint or topics](#intercom) |
| Give several tablets the same look | [Profiles](https://github.com/OneAndOnlyBaka/ha-KioLauncher/blob/main/docs/guide.md#profiles) | [`config/set`](#settings-from-home-assistant) |

The actions are in the editor for automations, where tablets and fields can be chosen, and in the [guide of the integration](https://github.com/OneAndOnlyBaka/ha-KioLauncher/blob/main/docs/guide.md).

The launcher talks to Home Assistant over MQTT. As soon as it is connected to the broker it
announces itself through MQTT discovery, and the tablet appears under Settings → Devices & services
→ MQTT as a device with the entities below. Nothing has to be written into `configuration.yaml`.

In the examples, replace `<id>` with the tablet's id. It is part of every topic and is shown in the
launcher's settings; `<tablet>` stands for the prefix Home Assistant gave the tablet's entities.

## Entities

| Entity | Type | What it does |
|---|---|---|
| Display | light | On, off and brightness in percent, with transition time |
| Lock | lock | Locks the launcher; unlocking from here works only if "Home Assistant may unlock" is on, needs no pattern then, and closes settings that were left open on the tablet |
| Night mode | switch | Night brightness and night clock; holds until the schedule next switches |
| Mode | select | `wall` (dashboard first) or `desk` (tiles first) |
| Display timeout | number | Seconds without a touch until the display switches off (the launcher sets Android's display timeout). 0 = never, otherwise 10 to 86400. Shows no value while Android's own setting is in charge; `{"screen_timeout_seconds": null}` on `config/set` hands it back |
| Dim after, Rest screen after | number | Seconds without a touch until the display is dimmed and until the rest screen (clock) appears; 0 = never |
| Clock style, Clock colour, Forest colour, Rest screen | select | Look of the rest and lock screen; the forest colour is that of the woods behind the Black Forest clock. The style "Photos" (`photos`) shows photos whose source can be chosen at the tablet or on its setup page only; they can lie among the [media of Home Assistant](user-guide.md#photo-frame); the seconds per photo are `photo_seconds` (10 to 3600), place and date on the photos `photo_captions` (`true` or `false`), on `config/set` |
| Colour scheme | select | Colours of the launcher's own pages: `ocean`, `amber`, `forest`, `rose`, `violet`, `graphite`, `black` |
| Clock line 1–3 | text | Free lines below the big clock, plain text. For colours, icons and progress see [Items on the clock](#items-on-the-clock) |
| Weather entity, Music player entity | text | Which entity of Home Assistant shows below the clock, such as `weather.home`, and which one is this tablet's player, such as `media_player.kitchen_tablet` (for music alarms, the playing title and turning music down). Empty: none |
| Dashboard URL, Background | text | Background takes an image URL or a colour such as `#102030` |
| Reload dashboard, Reload background | button | Reload dashboard also helps when the page has frozen; it keeps to the page asked for last |
| Announce | notify | `notify.send_message` to it is spoken on the panel, see [Announcements](#announcements) |
| Show dashboard, Show apps, Show clock, Show previous | button | Puts that page in front, see [Showing a page](#showing-a-page) |
| Dashboard view | text | A path such as `/lovelace/door`: shows that view of the dashboard. Empty: the configured dashboard. Its state is the path of the view that is really open, see [Showing a page](#showing-a-page) |
| Page shown | sensor | What is in front: `dashboard`, `apps`, `clock`, `other` (settings, alarms and the like), `app` (another app) or `off` |
| Start voice assistant | button | Same as the button on the tablet. Refused while the panel is locked, unless "Use the voice assistant while locked" is on; with the pattern lock on, showing the clock locks it |
| Start music player, Stop music player | button | Only if the Squeezelite app is installed |
| Alarm *name* | switch | One per alarm: on and off |
| Alarm *name*: sound | select | One per alarm: what it wakes with, a tone of the tablet or a station or playlist of Music Assistant, see [Choosing the sound](#choosing-the-sound) |
| Alarm | event | `ringing`, `unanswered` (nobody has answered for three minutes), `snoozed`, `dismissed`. An alarm that comes back or gives up by itself reports `snoozed` and `dismissed` as well, and so does one that makes way for another alarm that becomes due while it rings |
| Next alarm, Next timer | sensor | Timestamps. Next alarm is there however far away the alarm is, while head line and clock on the tablet show it from 24 hours before |
| Alarms paused until | sensor | The last day of the vacation while at least one alarm that is switched on is paused, the latest day if they differ; otherwise unknown |
| Active timers | sensor | Number; the timers themselves are in the attributes |
| Timer | event | `started`, `finished`, `stopped`, `cancelled` |
| Sleep timer | number | Minutes until everything that plays on the tablet is stopped and the launcher comes to the front; 0–240, 0 switches it off. The state counts down |
| Message response | event | `action`, `dismissed`, `timeout`, `dropped` (the card had to make room, see [Messages](#messages-with-answers)) |
| Voice assistant | sensor | `idle`, `wake_word`, `listening`, `processing`, `responding`, `error` |
| Battery, Charging, Power source, Battery temperature, Battery health | sensor | |
| Illuminance, Proximity, Temperature, Humidity, Pressure | sensor | Only where the tablet has the hardware |
| Media volume, Alarm volume, Notification volume | number | 0–100 %. Android counts volume in a few steps, so the value snaps to the nearest one; the alarm volume cannot go to silent. A player app that sets the media volume itself (Squeezelite follows the volume in Music Assistant) may change it again |
| Motion | binary sensor | Movement seen by the front camera; only while motion detection is switched on in the launcher. Stays on for 10 seconds after the last movement |
| Last touch | sensor | Touches and typing on the launcher itself, at most every 15 seconds |
| Foreground app, Audio playing | sensor | Foreground app needs the accessibility service. Audio playing measures the sound that really goes to the speaker if the launcher has the microphone permission; without it, it is on as long as an app holds a music stream open |
| Accessibility service | binary sensor | Off if Android has switched the launcher's service off |
| Wi-Fi signal, IP address, Free storage, Free memory, Last boot, Launcher version | sensor | Diagnostics |
| Check signature, Signature | button, sensor | Only once a key for [signed commands](#signed-commands) exists. The button sends a signed message to try the key; the sensor shows the tablet's signed answer: `OK`, `wrong key`, `clocks differ` or `not signed` |

Single sensors can be switched off in the launcher's settings; they then disappear from Home Assistant. Their values are no
longer published, and what the connected broker had kept of them is cleared. With "Active timers" goes its
list on `timers`; the timer and alarm events and the list on `alarms` stay.

The entities are named in the tablet's language; the table gives the English names. When the language
changes, so do the names. The ids are made from the English names in every language (`sensor.<tablet>_battery`),
and Home Assistant keeps an id once it is given, so automations go on working.

## Securing the connection

The launcher signs in to the broker with a user name and password. With "Encrypted connection
(TLS)", which is on by default, everything between tablet and broker is encrypted, and the
broker has to show a certificate. One that Android trusts (a public one such as Let's Encrypt) is
accepted by itself; this path has not been tested. With a certificate of your own the connection
fails at first unless its authority is installed in Android, and the settings show the certificate's SHA-256 fingerprint with a button to trust
it. Compare it with the broker's
(`openssl x509 -in server.crt -noout -fingerprint -sha256`) before you touch the button. The
tablet then accepts exactly that certificate until the broker's address is changed. Without TLS,
messages and the password cross the network readable, so the tablet does not connect at all until "Allow unencrypted connections" is switched on
at the tablet or on its setup page. The same goes for an `http` address of Home Assistant, which is not sent the token, and an `http` dashboard, which is not loaded.
Home Assistant can neither read nor set this switch.

Encryption and the password protect the way to the broker. They do not tell the tablet who wrote a message: whoever may
publish to its topics can command the panel. So give the launcher its own broker user, limit by access rules who may
write to its topics, and switch on [signed commands](#signed-commands).

## Signed commands

The integration sets this up when it connects a tablet, and keeps the file named below up to date. What follows is for the way without it.

With signed commands the tablet carries out only what Home Assistant has signed with a key the two share. Somebody
who merely has a login at the broker can then no longer unlock the panel, open the door or change anything else. It is
on from the first start; a launcher updated from version 0.1.0 keeps it off until you set it up.

![The part "Signed commands" in the settings under Connection](img/signature.png)

**Who has what**

| What | Tablet | Home Assistant | Broker |
|---|---|---|---|
| The key | Makes it: 256 random bits, a different one on every tablet. Stored encrypted with the Android Keystore | Has it in the file `config/custom_templates/kiolauncher.jinja`, which the tablet writes | Never sees it |
| Commands | Checks the signature | Signs | Passes them on |
| Answers to messages, events of the intercom | Signs | Can check the signature | Passes them on |
| Lock, motion, call and intercom | Signs | The entities check the signature | Passes them on |

It is one shared key, not a pair of a private and a public one: Home Assistant signs in a template, and templates can
compute a hash but nothing more. So whoever can read the file in Home Assistant can sign like Home Assistant. The key
is never sent over MQTT, is not in the backup and is not logged. Home Assistant 2025.4 or newer is needed.

**Setting it up**

The launcher makes its key at the first start and accepts only signed commands from then on: until
Home Assistant has the file, the tablet reports its states but carries out nothing, and `command/error` says
`not signed`. A launcher updated from version 0.1.0 goes on accepting unsigned commands, says so in red in the settings, and has
the button **Set up signature** to make a key.

1. **At the tablet:** Settings → Connection → "Signed commands". With
   **Save file for Home Assistant** the tablet writes the finished file `kiolauncher.jinja` where you choose. On the
   [setup page](user-guide.md#setup-by-browser) the same is under Connection → "Key for Home Assistant", and the file
   is downloaded by the browser. Nothing has to be typed.
2. **In Home Assistant:** put the file into the folder `custom_templates` inside the configuration folder (create the
   folder if it is not there), so that it is `config/custom_templates/kiolauncher.jinja`. Then run the action
   `homeassistant.reload_custom_templates` under Developer tools → Actions. A restart is not needed.
3. **Try it:** press the button **Check signature** on the tablet's device page in Home Assistant.
   - The tablet shows the result in the settings: "The signature fits" with the time, or what is wrong: another
     key, clocks that are too far apart, or a message that arrived without a signature. Once a check has
     succeeded, a failed one changes nothing on the tablet or on the sensor until there is a new key, because
     anybody at the broker can send one; what is wrong with a command is then on `command/error`.
   - The tablet answers with its own signature, and the sensor **Signature** in Home Assistant shows `OK`. Both
     directions are tried with that.
4. **At the tablet:** **Only accept signed commands** is on by default. Where it is off, switch it on: that
   is possible only after a check has succeeded, so nobody locks Home Assistant out by mistake, and until then
   unsigned commands count. The entities are announced anew and sign by themselves from then on. It can be switched
   off at any time, at the tablet or on the setup page, never over MQTT.
5. **Your own automations** that publish to the tablet's topics have to sign what they send:

   ```yaml
   - action: mqtt.publish
     data:
       topic: kiolauncher/<id>/notify
       payload: >
         {% from 'kiolauncher.jinja' import kio_sign %}
         {{ kio_sign('kiolauncher/<id>/notify',
                     {"id": "door", "title": "Front door", "message": "Someone rang",
                      "actions": [{"id": "open", "label": "Open"}], "timeout": 60, "wake": true}) }}
   ```

   `kio_sign(topic, payload)` takes the topic the message goes to and what it says: a text, a number, or a list or
   mapping, which is sent as JSON. The topic is part of the signature, so it must be the same as in `topic`. Every
   example on this page works that way: wrap its payload in `kio_sign`. Actions on entities (`light.turn_on`,
   `button.press`, `notify.send_message`, …) need no change.

**Checking the tablet's answers.** Once there is a key, the tablet signs what it publishes on `notify/response`. Before
an automation does something that matters, such as opening the door, it can make sure the answer is the tablet's, and
that it belongs to the card just sent:

```yaml
- alias: Someone rings, open the door from the tablet
  triggers:
    - trigger: state
      entity_id: binary_sensor.doorbell
      to: "on"
  actions:
    - variables:
        card: "door-{{ (now().timestamp() * 1000) | int }}"
    - action: mqtt.publish
      data:
        topic: kiolauncher/<id>/notify
        payload: >
          {% from 'kiolauncher.jinja' import kio_sign %}
          {{ kio_sign('kiolauncher/<id>/notify',
                      {"id": card, "title": "Front door", "message": "Someone rang",
                       "actions": [{"id": "open", "label": "Open"}], "timeout": 60, "wake": true}) }}
    - wait_for_trigger:
        - trigger: mqtt
          topic: kiolauncher/<id>/notify/response
          value_template: >
            {% from 'kiolauncher.jinja' import kio_valid %}
            {% if kio_valid('kiolauncher/<id>/notify/response', value) == 'yes' %}{{ value_json.id }} {{ value_json.action }}{% endif %}
          payload: "{{ card }} open"
      timeout: 60
      continue_on_timeout: false
    - action: lock.open
      target:
        entity_id: lock.front_door
```

The id is another one each time, and the automation waits for the answer to this card only, once. That matters because
an answer counts for 60 seconds and `kio_valid` does not remember which ones it has seen: with an id that is always
`door` and a trigger that listens all the time, somebody at the broker who records your "Open" could send it again
within that minute, and the door would open a second time.

`kio_valid(topic, payload)` gives `yes` for a message the tablet signed for that topic within the last 60 seconds, and
`no` otherwise. The event entity "Message response" does not check; use the MQTT trigger where it matters.

The signature proves that somebody tapped the button at the tablet, not who put the card there. As long as "Only
accept signed commands" is off, anybody at the broker can send a card of their own with the same id and action and
wait for a tap. An automation like the one above belongs to a tablet where the switch is on.

**Signed states.** Once a check has succeeded and as long as "Only accept signed commands" is on, the tablet also signs what automations
like to rely on: the lock, motion, and the call with its caller and the second call. The entities then
take their state from `signed/<key>` and believe only what carries the tablet's signature, is not older than 60 seconds
when it arrives and not older than the state they have. A state that somebody else makes up at the broker changes
nothing. You need not do anything for it, and the file in Home Assistant stays the same.

- Use the **entities** in your automations. The topics `state/lock`, `state/motion` and `state/call…` go on without
  a signature for whoever reads them directly, and anybody at the broker can write to them.
- The entities have the attribute `signed`, the time of the signature. It also changes when the tablet reports a
  state again: every five minutes while the tablet is awake, after a restart of Home Assistant, after **Check signature** and after a change of its settings. A state trigger without `to:` or `from:` fires then as well,
  so give it one of them. Each report is also an entry in Home Assistant's history.
- The clocks have to be right here too: if they differ by more than a minute, these entities stay as they are. Once the tablet's clock is
  corrected it reports them again; if it was Home Assistant's clock, they follow within about five minutes, or at once after **Check signature**. If both
  clocks were ahead, they follow once the time they were ahead by has passed, or after a restart of Home Assistant.
- All other states, `availability` among them, are not signed.

**More tablets, a new key, a lost tablet**

- **A second tablet** makes its own key. The file is already there, so do not replace it: **Line for an existing
  file** at the tablet (or the line on the setup page) shows one line such as `'kiolauncher/<id>': '<key>',`. Add it to
  the list of keys at the top of the file, reload the templates and check.
- **A new key:** **New key** at the tablet. The old key stops working at once and the switch stays on, so no command
  gets in until Home Assistant has the new line or file. Replace it, reload, check. Until the check has succeeded, the entities for the lock, motion and the
  call take their state without a signature.
- **A tablet is lost or given away:** delete its line from the file and reload. Also delete its broker user.
- **After a reinstallation, or a backup put back on another tablet**, there is no key: set it up again. A tablet that
  got another topic prefix needs its line changed, as the line starts with the prefix, and a new check.
- **The lock, motion and the call stand still or are "unknown"**, while other entities work: Home Assistant no longer has this tablet's key, for
  instance after it was set up anew, or the clocks differ. Put the file back, or press **New key** and set it up again.
- **Something does not work:** the tablet refuses, and [`command/error`](#topics) says why: `not signed`,
  `signature does not fit` (another key, another topic, or changed on the way), `signed … s ago` (the clocks differ by
  more than a minute) or `sent before, or signed before the launcher started`. If the file is missing in Home
  Assistant, an entity that is used shows an error there and sends nothing. At the tablet the switch can always be
  switched off again.

**How it works, and what it does not cover**

- A signed message is `{"p": "<what it says>", "t": <milliseconds since 1970>, "s": "<signature>"}`. The signature is
  `sha256(key + "\n2\n" + sha256(key + "\n1\n" + t + "\n" + topic + "\n" + p))` in lower-case hex. It covers the topic, so a command for one
  tablet or one purpose is good for nothing else.
- The tablet accepts a signed message if its time is within 60 seconds of the tablet's clock, once only, and not if
  it was signed before the launcher last started or before the last signed message the tablet took. Both clocks have to be right; in the first minute after a start of
  the launcher a command can be refused if Home Assistant's clock is behind.
- `kio_sign` signs for the present moment only. It compares the time it is given with Home Assistant's clock, so
  a template cannot have commands signed for later. It signs nothing for a topic with a line break in it.
- `homeassistant/status` is not signed: all it does is make the tablet announce its entities again, at most every ten seconds.
  Anything but `online` that somebody else writes to the tablet's `availability` makes it say `online` and report its signed states again, just as seldom.
- With the switch on, the display's light is announced as another kind of MQTT light, the only kind that can sign.
  Home Assistant takes that only for a new entity, so the tablet removes the light and announces it again when the
  switch changes. It keeps its id (`light.<tablet>_display`), but what you changed on it in Home Assistant (name,
  area, icon) is gone, and a changed id is the standard one again.
- What stays open is described under [security](security.md#a-broker-login-is-enough-to-command-the-panel): whoever
  may write discovery topics below `homeassistant/` can plant an entity that signs, everybody who may log in to Home
  Assistant can have things signed, and whoever reads Home Assistant's configuration files reads the key.

## Topics

All topics start with `kiolauncher/<id>/`. If the broker's access rules ask for another name, enter it
as **Topic prefix** in the launcher's settings under Connection, or on the setup page. With `kitchen`
the topics are `kitchen/…` instead, and discovery uses `homeassistant/<type>/kitchen/…` instead of
`homeassistant/<type>/kiolauncher_<id>/…`. Use a name that no other tablet
and no other MQTT device has. When the prefix changes while the tablet is connected, it removes what it
announced under the old one; if it was not connected, delete `homeassistant/+/kiolauncher_<id>/#`
and `kiolauncher/<id>/#` at the broker, or Home Assistant keeps showing a tablet that does not
answer. The prefix cannot be changed over MQTT.

The launcher speaks MQTT 5 and tells the broker that it takes messages of up to 64 KB; a broker that knows only
MQTT 3.1.1 is spoken to in that, and the settings then say that it cannot be told so. **A retained message on a
command topic is ignored**: a command is for the moment it is sent. Do not set `retain` on what you publish to the
tablet (the entities the tablet announces do not).

A tablet needs these rights: read and write its own prefix (`availability` included, so that it notices when somebody else calls it offline), write its discovery topics, and read
`homeassistant/status`. Without the last one the tablet does not notice a
restart of Home Assistant and relies on the broker keeping retained messages. With [signed states](#signed-commands) that is not enough:
the entities for the lock, motion and the call then stay "unknown" after a restart for up to five minutes, or longer while the tablet sleeps. The same happens if Home Assistant's birth message is
switched off or goes to another topic. Many brokers drop what is not allowed
without a word, so the launcher then says "Connected" and Home Assistant still shows nothing.

| Topic | Direction | Content |
|---|---|---|
| `availability` | both | `online` / `offline` (last will; also sent when another broker is entered or MQTT is switched off). The tablet reads it too, and contradicts an `offline` from somebody else. Nothing else has to write to it |
| `state/<key>`, `set/<key>` | both | State and command of each entity. A number of seconds is figures with or without a decimal point (`120`, `120.0`), nothing else |
| `signed/<key>` | from tablet | `lock`, `motion`, `call`, `caller`, `call_other` and `intercom` with the tablet's signature, and `alarms` and `timers` as `{"alarms":[…],"changed":{…},"deleted":{…}}` and `{"timers":[…]}`, where [signed commands](#signed-commands) are in use and the key has been checked once |
| `set/check_signature`, `state/signature` | to / from tablet | Trying the key of [signed commands](#signed-commands): always signed, both ways |
| `command/error` | from tablet | What was wrong with a command, see below |
| `notify` | to tablet | A message, also with pictures, camera streams, progress or a countdown, see below |
| `notify/response` | from tablet | What happened to a message |
| `clock/item` | to tablet | A line on the clock with colour, icon, progress or countdown, see [Items on the clock](#items-on-the-clock) |
| `announce`, `announce/error`, `announce/result` | to / from tablet | Something to speak or play; what went wrong with it; whether one with an `id` was heard |
| `alarm/set`, `alarm/vacation`, `alarm/command`, `alarm/error` | to / from tablet | Create, change, pause and answer alarms |
| `alarms`, `alarm/event` | from tablet | All alarms (retained); what an alarm just did |
| `timer/set`, `timer/command` | to tablet | Start and change timers |
| `timers`, `timer/event` | from tablet | Running timers (retained); what a timer just did |
| `intercom/command` | to tablet | Rings, ends a call, sends whom to call, see [Intercom](#intercom). Signed only |
| `intercom/event`, `intercom/signal` | from tablet | What happened with a call; what panels need to connect |
| `numbers/propose`, `numbers/result` | to / from tablet | Numbers somebody at the tablet is asked to accept, see [Proposing numbers](#proposing-numbers). Signed only |
| `config`, `config/set`, `config/error` | from / to tablet | All settings that are not secret |

`command/error` names the topic and the reason when the tablet refuses something, for example
`set/show: expected dashboard, apps, clock, back or JSON; a path starts with / and stays on the dashboard's server`.
It covers `set/…`, `notify`, `clock/item`, `timer/…`, `alarm/command`, `call/command` and `intercom/command`; the other topics have an error topic of
their own. A message that is refused for its [signature](#signed-commands) is reported here whatever its topic. The next command that is carried out clears it with an empty message. It is not retained, so
listen to it while you try things out. Three things get no answer, neither when refused nor when carried out: `UNLOCK`, starting or answering a call, and a command to the intercom while the intercom is off or signed commands are not required.
Whether the tablet allows them is shown at the tablet and on the setup page only.

## Messages with answers

**With the integration**

```yaml
action: kiolauncher.send_message
target:
  area_id: kitchen
data:
  title: Front door
  message: Someone rang
  buttons: [Open, Ignore]
  timeout: "00:01:00"
  wait_for_answer: true
response_variable: answer
```

The next step of the automation has the button in `answer.button`, in small letters (`open`). The message goes to every tablet in the kitchen and disappears from all once it is answered.
[More about it](https://github.com/OneAndOnlyBaka/ha-KioLauncher/blob/main/docs/guide.md#messages).

**Over MQTT**

```yaml
action: mqtt.publish
data:
  topic: kiolauncher/<id>/notify
  payload: >
    {"id": "door", "title": "Front door", "message": "Someone rang",
     "actions": [{"id": "open", "label": "Open"}, {"id": "ignore", "label": "Ignore"}],
     "timeout": 60, "wake": true}
```

The message appears as a card, also over other apps. `wake` switches the display on, or starts the display timeout anew if it is on; without an
answer the card disappears after `timeout` seconds; without `timeout`, or with `0` or `null`, it stays until it is answered. Sending the same `id` again replaces the card,
an empty `message`, without title, buttons or pictures, removes it. A plain text instead of JSON is shown as it is.

At most 20 cards wait at a time; one more puts the oldest away, which is reported once as `dropped`, for example
`{"event_type": "dropped", "id": "door"}`. Cards that are waiting for an answer outlast a restart of the launcher or the tablet. Their
`timeout` keeps counting from when they were sent; one that ran out in the meantime is reported as
`timeout` shortly after the start.

The answer triggers the event entity and is published on `notify/response`, for example
`{"event_type": "action", "id": "door", "action": "open"}`. With a key for [signed commands](#signed-commands) two
fields follow, `t` and `s`, with which Home Assistant can check that the answer is the tablet's.

```yaml
automation:
  - alias: Doorbell on the tablet
    triggers:
      - trigger: state
        entity_id: binary_sensor.doorbell
        to: "on"
    actions:
      - action: mqtt.publish
        data:
          topic: kiolauncher/<id>/notify
          payload: >
            {"id": "door", "title": "Front door", "message": "Someone rang",
             "actions": [{"id": "light", "label": "Light"}], "timeout": 60, "wake": true}

  # Good enough for a light. For a door see "Checking the tablet's answers" under Signed commands.
  - alias: Light at the door from the tablet
    triggers:
      - trigger: mqtt
        topic: kiolauncher/<id>/notify/response
    conditions:
      - condition: template
        value_template: >
          {{ trigger.payload_json.id == 'door' and trigger.payload_json.action == 'light' }}
    actions:
      - action: light.turn_on
        target:
          entity_id: light.front_door
```

### Progress and countdown in a message

A message can show how far something is, below its text and above its buttons. This works together with pictures and cameras too:

```json
{"id": "washer", "title": "Washing machine", "message": "Spinning", "progress": 68, "actions": [{"id": "pause", "label": "Pause"}]}
{"id": "vacuum", "title": "Vacuum", "message": "Cleaning the living room", "progress": "spinner"}
{"id": "alarm", "title": "Alarm system", "message": "Arms itself", "countdown": 45, "timeout": 45, "actions": [{"id": "stop", "label": "Cancel"}]}
```

| Field | Meaning |
|---|---|
| `progress` | 0 to 100 for a bar, or `"spinner"` for something that goes on for an unknown time |
| `countdown` | Instead of `progress`: a duration as for [timers](#timers), up to 24 hours. It runs on the tablet, shows the time left and does not ring. It goes on after a restart |

At its end a countdown stands at 0:00 and nothing else happens: the message goes with its `timeout`, which you can set to the same time.
A message with a value that cannot be used, or with both fields, is refused as a whole. Without title, text and pictures, a gauge alone is no message.

To move the bar on, send only the new value with `update`. The message keeps its place, buttons and timeout, the display is not switched on, and nobody
who is just about to touch a button loses it. A message that has been answered or closed does not come back. The tablet takes 30 updates a
minute, those of pictures included.

```yaml
automation:
  - alias: Progress of the washing machine
    triggers:
      - trigger: state
        entity_id: sensor.washer_progress
    actions:
      - action: mqtt.publish
        data:
          topic: kiolauncher/<id>/notify
          payload: >
            {"id": "washer", "update": true, "progress": {{ states('sensor.washer_progress') | float(0) }}}
```

For something that should be seen all day without a question, an [item on the clock](#items-on-the-clock) is the better place.

### Pictures and cameras in a message

With `media` the message takes nearly the whole display and shows pictures and camera streams side by side, with the text and
the buttons below. Both can be mixed:

```yaml
action: mqtt.publish
data:
  topic: kiolauncher/<id>/notify
  payload: >
    {"id": "garden", "title": "Movement in the garden", "message": "Switch the light on?",
     "media": [{"camera": "camera.garden", "label": "Garden", "priority": 10},
               {"camera": "camera.drive", "label": "Drive"},
               {"image": "/local/plan.jpg"}, {"image": "image.last_visitor"}],
     "actions": [{"id": "light", "label": "Light on"}, {"id": "no", "label": "No"}],
     "timeout": 120, "wake": true}
```

| Field | Meaning |
|---|---|
| `media` | Up to 12 entries. An entry that cannot be used has the whole message refused, which `command/error` reports |
| `camera` | The live stream of a camera entity |
| `image` | A still: an `image.…` or `camera.…` entity, a path in Home Assistant such as `/local/plan.jpg`, or a web address |
| `label` | Written on the picture, up to 60 characters |
| `priority` | A whole number, 0 if missing. Higher ones come first; equal ones keep the order of the list |
| `call` | Whether the message is shown during a call, see [below](#pictures-during-a-call) |

Other messages that came before it wait beneath it; newer ones lie on top.

Up to four are shown at once, fewer where they would become too small. The others are on further pages, reached with the arrows or by swiping. Only
the streams in sight run, without sound, and none while the display is off.

This needs the address of Home Assistant and an access token (Settings → Connection). The token's user must be allowed to see the
cameras.

**How a stream is shown.** The tablet tries, one after the other, what Home Assistant offers for the camera, and stays for ten minutes with what worked:

1. **WebRTC**, nearly without delay. The tablet has to reach Home Assistant directly in the network for that, best at its port 18555 (TCP), and its Android System WebView
   has to play the camera's video format.
2. **HLS**, just as smooth, but a few seconds behind.
3. **Single pictures**, as many as Home Assistant delivers, at most about five a second where it fetches them one by one. That
   can be as few as one every two or three seconds.

A stream that breaks off or stands still is started again by itself. Home Assistant may hand out the last picture of a camera that is gone; the tablet cannot
tell it from a new one.

**Bringing a camera to the front.** With `update` only the pictures of a message that is still waiting are replaced, or its [progress](#progress-and-countdown-in-a-message); its text, buttons
and timeout stay, and streams that go on being shown are not interrupted. If the panel is on another page it goes back to the first, unless somebody has turned the pages in the last ten
seconds. A message that has been answered or closed does not come back.

```yaml
automation:
  - alias: Show the camera that sees movement first
    triggers:
      - trigger: state
        entity_id: binary_sensor.drive_motion
        to: "on"
    actions:
      - action: mqtt.publish
        data:
          topic: kiolauncher/<id>/notify
          payload: >
            {"id": "garden", "update": true,
             "media": [{"camera": "camera.drive", "label": "Drive", "priority": 20},
                       {"camera": "camera.garden", "label": "Garden", "priority": 10}]}
```

### Pictures during a call

While the telephone rings or somebody speaks, messages wait beneath the call, so that they cannot cover its buttons, unless they are meant for it:

| `call` | The message |
|---|---|
| missing or `false` | waits beneath the call and can be answered afterwards; a `timeout` or countdown goes on meanwhile |
| `true` | is shown at once, and beside the call while there is one |
| `"only"` | is shown beside a call only and goes when it ends, or after `timeout` (60 seconds if missing) when none comes; both are reported as `timeout` |

This is about calls by telephone. A call of the [intercom](#intercom) brings its own pictures and buttons along; messages wait beneath it, whatever `call` says.

So it does not matter whether the message arrives shortly before or after the first ring:

```yaml
automation:
  - alias: Show the garden when the door rings
    triggers:
      - trigger: state
        entity_id: binary_sensor.doorbell
        to: "on"
    actions:
      - action: mqtt.publish
        data:
          topic: kiolauncher/<id>/notify
          payload: >
            {"id": "ring", "call": "only", "title": "Somebody is at the door", "message": "Switch the light on?",
             "media": [{"camera": "camera.garden", "label": "Garden"}],
             "actions": [{"id": "light", "label": "Light on"}]}
```

The [camera at the door](user-guide.md#the-camera-at-the-door), which is set at the tablet, always comes first, then the pictures of all these messages by
`priority`. Of their texts and buttons the newest is shown, below the call card. An answer or the × closes that message together with its pictures.

## Announcements

The panel speaks a sentence or plays a sound. The tablet needs no speech engine of its own: Home
Assistant speaks, with the voice of the voice assistant, and the panel plays it. This needs the
Home Assistant address and token in the launcher's settings, and a speech engine (such as Piper)
in Home Assistant. Music from the tablet's player gets quieter meanwhile.

**With the integration**

```yaml
action: kiolauncher.announce
target:
  area_id: kitchen
data:
  message: Dinner is ready
```

For all tablets there is the text field **Announcement** of **All tablets**.
[More about it](https://github.com/OneAndOnlyBaka/ha-KioLauncher/blob/main/docs/guide.md#announcements).

**Over MQTT**

```yaml
actions:
  - action: notify.send_message
    target:
      entity_id: notify.<panel>_announce
    data:
      message: Dinner is ready
```

More is possible by publishing JSON to `kiolauncher/<id>/announce`:

```yaml
actions:
  - action: mqtt.publish
    data:
      topic: kiolauncher/<id>/announce
      payload: '{"url": "/local/gong.mp3", "message": "Somebody is at the door", "volume": 60, "wake": true}'
```

| Key | Meaning |
|---|---|
| `message` | The sentence to speak |
| `url` | A sound, played before the sentence: `http(s)://…`, or a path on the Home Assistant server such as `/local/gong.mp3`. At most 20 MB; not for radio streams. The access token goes along only for paths below `/local/`, `/media/` and `/api/tts_proxy/`; any other path is asked for without it |
| `volume` | Media volume in percent while it plays; afterwards it is as before. Without it the media volume applies |
| `language`, `engine` | Another language or speech engine (e.g. `tts.piper`) than the voice assistant's |
| `wake` | `true` also switches the display on |
| `stop` | `true` stops what is playing and drops what waits |
| `id` | Up to 64 characters. With it the tablet reports on `announce/result` how it went: `{"id":"…","heard":true}`, or `false` with a `problem`. With the tablet's signature, if it has a key |

Announcements play one after the other. `kiolauncher/<id>/announce/error` says what went wrong
with the last one, and is empty if it was heard. While somebody talks with the voice assistant an announcement
waits, up to a minute; and while the panel announces or rings, its assistant does not listen for the wake word and
`set/assist` is refused, so that nothing the panel says itself is taken for an order.

## Showing a page

Home Assistant can put a page in front on the panel, for instance the door camera when the bell
rings. The display comes on, and the launcher steps in front of whatever app is showing. If the display is on
already, the display timeout starts anew, so the page does not vanish after a moment.

**With the integration**

```yaml
action: kiolauncher.show_page
target:
  area_id: kitchen
data:
  page: "Home: Cameras"
  duration: "00:02:00"
```

Dashboards and views are chosen by their names, and afterwards the tablet goes back by itself.
[More about it](https://github.com/OneAndOnlyBaka/ha-KioLauncher/blob/main/docs/guide.md#pages).

**Over MQTT**

Press one of the buttons *Show dashboard*, *Show apps*, *Show clock*, *Show previous*, or publish to
`kiolauncher/<id>/set/show`: either just `dashboard`, `apps`, `clock` or `back`, or JSON that also names
the view of the dashboard:

```yaml
automation:
  - alias: Doorbell shows the door view on the panel
    triggers:
      - trigger: state
        entity_id: binary_sensor.doorbell
        to: "on"
    actions:
      - action: mqtt.publish
        data:
          topic: kiolauncher/<id>/set/show
          payload: '{"page": "dashboard", "path": "/lovelace/door"}'
      - delay: "00:02:00"
      - action: mqtt.publish
        data:
          topic: kiolauncher/<id>/set/show
          payload: back
```

In the JSON, `page` is one of the four words as a text; without it, or with `null`, the dashboard is meant. A `path`
of `null` is no path, which is what a template writes when it has none.

The same can be done with the *Dashboard view* text entity (`text.set_value` with the path).

- `path` is a path on the server of the configured dashboard URL, starting with `/`. Other
  addresses are refused. The view stays until another one is asked for; an empty path or a plain
  `dashboard` goes back to the configured dashboard.
- If the dashboard is open already, only its view changes, which is quick. The whole page is loaded where that
  does not work, for example after an error or when Home Assistant does not follow.
- Whether it worked is told by two states: *Page shown* turns to `dashboard`, and *Dashboard view* to the path that was
  opened, once the page is there. The path comes without what follows a `?`. It also changes when somebody moves on inside the
  dashboard, and is empty while the dashboard cannot be loaded or asks for a sign-in.
  What was refused is on `command/error`.
- While the pattern lock is on, the dashboard appears on the lock screen to look at only. Drawing
  the pattern opens that same view for use. `apps` does nothing while locked.
- A panel that locks while its dashboard is open goes on showing that view, and *Page shown* stays `dashboard`,
  unless "Go to the start page when locking" is on; from here that is `{"home_after_lock": true}` on `config/set`.
  To have the clock on a panel that is locked already, ask for `clock`.
- `clock` shows the rest screen, and locks if the pattern lock is in use.
- `back` returns to what the panel showed before Home Assistant put a page in front: the clock,
  the tiles, or the dashboard view that was open. Several requests in a row count as one. It does
  not open the pattern lock, and it leaves an app alone that somebody opened in the meantime.

## Display

The display is an ordinary light:

```yaml
- action: light.turn_on
  target:
    entity_id: light.<tablet>_display
  data:
    brightness_pct: 40
    transition: 5
```

A message published to `set/display` by hand is `ON`, `OFF` or JSON with `state`, `brightness` (0 to 100; a
fraction is cut off) and `transition` (0 to 3600 seconds). If one of them is of another kind or outside its range,
as `"brightness": [50]` or `100.9`, the whole message does nothing and `command/error` says so.

Below 5 percent the launcher darkens its own picture as well, which is darker than the panel can
go by itself. Switching the display off needs the accessibility service or device owner mode;
without either the tablet says so on `command/error`, and the integration shows a note under **Repairs**.

## Alarms

**With the integration**

```yaml
action: kiolauncher.set_alarm
target:
  area_id: bedroom
data:
  name: Work
  time: "06:30"
  days: [mon, tue, wed, thu, fri]
```

One alarm can also be [shared by several tablets](https://github.com/OneAndOnlyBaka/ha-KioLauncher/blob/main/docs/guide.md#alarms-and-timers).
[More about it](https://github.com/OneAndOnlyBaka/ha-KioLauncher/blob/main/docs/guide.md#alarms-and-timers).

**Over MQTT**

Alarms are created on the tablet or by a message to `alarm/set`. Only `id` and, for a new alarm,
`time` are required; everything else keeps its value or default.

```json
{"id": "weekdays", "name": "Work", "time": "06:30",
 "days": ["mon", "tue", "wed", "thu", "fri"], "snooze_minutes": 9}
```

| Field | Meaning |
|---|---|
| `id` | 1–24 characters of `a-z`, `0-9` and `_` |
| `time` | `HH:MM` |
| `enabled` | `true` / `false` |
| `days` | Weekdays; empty means a one-off alarm |
| `date` | `YYYY-MM-DD` for a one-off alarm; without it the next occurrence of the time |
| `skip_next` | `true` leaves out the next ring of a repeating alarm |
| `pause` | `{"from": "2027-01-01", "until": "2027-01-09"}`: a repeating alarm stays silent on these days, first and last included, and rings again afterwards. Without `from` it begins at once; `null` ends it |
| `tone` | URI of the alarm sound; empty is the system's alarm sound. Only a sound of the tablet's own collection (`content://media/…`, as the alarm's select offers them) or the one that is set: no address and no file. The same holds for `timer_tone` in `config/set` |
| `snooze_minutes` | 1–60 |
| `insist` | `true`: if nobody answers, it gets loud after three minutes and comes back up to twice, see [Alarms](user-guide.md#alarms) |
| `music` | `{"uri": "library://radio/1", "type": "radio", "name": "My station"}`; type `radio` or `playlist`; `null` for the tone |
| `music_volume` | 5–100 percent; the music starts at a quarter of it and gets there within a minute |
| `shuffle` | Playlists in random order |
| `delete` | `true` removes the alarm |
| `changed` | When somebody made this change, in milliseconds since 1970, if it is handed on from another tablet; now if it is missing. A message older than the last change at the tablet does nothing |

Invalid fields are reported on `alarm/error`; the valid ones are applied all the same.
Dates have to lie in the years 2000 to 2199.
`alarm/command` takes `{"command": "snooze"}` and `{"command": "dismiss"}`. Both are for the alarm that rings. If none
rings, `dismiss` ends every snooze that is waiting, so that those alarms do not come back; alarms that have not rung
are left alone. `{"command": "dismiss", "id": "weekdays"}` is for that alarm only, ringing or snoozed; an `id` of `null` is the same as none.
`snooze` takes an `id` too and then does nothing if another alarm rings. With `"minutes": 20` (1 to 60) it takes that long this once.

In `signed/alarms`, `changed` has by id when somebody last changed an alarm, apart from its tone and the volume of its music, and `deleted`
which alarms were deleted when, the last 50 of them. That is for keeping an alarm the same on several tablets: an alarm that is missing without being in
`deleted` was lost, as on a tablet set up anew.

`alarm/event` says what an alarm did, with `event_type`, `id` and `name`: `ringing`, `unanswered` after three minutes, `snoozed` and
`dismissed`. With the last two, `answered` is `false` if nobody touched it and it ended or comes back by itself. `snoozed` says in `minutes` how long it takes.

Music needs the Music Assistant integration, the long-lived access token in the launcher's settings and
the tablet's player there or in the entity "Music player entity". The `uri` is the one Music Assistant uses; the alarm editor on the tablet lists
the stations and playlists of the library. If no music plays 15 seconds after the alarm went off, or
it falls silent later, the alarm tone rings instead.

### Choosing the sound

Every alarm has a select with the default alarm sound, the alarm tones installed on the tablet and,
if music is set up as described above, the radio stations and playlists of Music Assistant's library,
at most 100 of each. Choosing music keeps the tone, which rings if the music does not come;
choosing a tone takes the music off the alarm. Volume and shuffle are set at the tablet or with `alarm/set`.

The tablet fetches the library when it starts, when the player or the access to Home Assistant
changes, and every six hours; after a failure it tries again every five minutes, but not with a token that
was refused. Opening the choice of music in the tablet's alarm editor fetches it at
once. A sound that is set but in none of the lists is offered too, a tone of that kind as "Own file".

```yaml
action: select.select_option
target:
  entity_id: select.<tablet>_alarm_work_sound
data:
  option: "Radio station: My station"
```

The options are written in the tablet's language, and equal names get a number. An automation that
should not depend on that sends `music` or `tone` to `alarm/set` instead. While Home Assistant may not change
settings, the select is refused and offers no stations or playlists besides the one that is set; `command/error` says so, and also if a sound is not on offer.

### Vacation

With the integration, `kiolauncher.set_vacation` takes `first_day` and `last_day` for one or several tablets. Over MQTT:

A message to `alarm/vacation` pauses several alarms at once, like the page **Vacation** on the tablet:

```json
{"from": "2027-01-01", "until": "2027-01-09", "alarms": ["weekdays"]}
```

Both days are included. Without `from` it begins at once. `alarms` lists the ids; without it all
repeating alarms that are switched on are paused. The pause of every other alarm ends, so a new
message replaces the vacation before. `{"end": true}` ends it. An alarm created later
rings, until a further message without `alarms` includes it. If the last day is over already or
something is wrong with the message, nothing is changed and `alarm/error` says why.

This script asks for the two days when it is started in Home Assistant:

```yaml
script:
  alarm_vacation:
    alias: Enter vacation
    fields:
      first_day:
        name: First day
        required: true
        selector:
          date:
      last_day:
        name: Last day
        required: true
        selector:
          date:
    sequence:
      - action: mqtt.publish
        data:
          topic: kiolauncher/<id>/alarm/vacation
          payload: '{{ {"from": first_day | string, "until": last_day | string} | to_json }}'
```

And this takes it from a calendar with all-day entries. Home Assistant gives the end of such an
entry as the day after it, hence the day less. `from: "off"` keeps a calendar that was unavailable for a
moment from sending the vacation again, and `alarms` keeps it to these alarms. Only the template has
been tried, not the automation with a calendar:

```yaml
automation:
  - alias: Vacation from the calendar
    triggers:
      - trigger: state
        entity_id: calendar.vacation
        from: "off"
        to: "on"
    actions:
      - action: mqtt.publish
        data:
          topic: kiolauncher/<id>/alarm/vacation
          payload: >-
            {{ {"until": (as_datetime(state_attr("calendar.vacation", "end_time"))
               - timedelta(days=1)).date() | string,
               "alarms": ["weekdays"]} | to_json }}
```

### Stopping the alarm by voice

With the integration "stop", "snooze", "ten more minutes" and "wake me at half past seven" are understood already, in [English and German](https://github.com/OneAndOnlyBaka/ha-KioLauncher/blob/main/docs/guide.md#voice).
Otherwise, or for other words: the voice assistant passes what was said to Home Assistant, which needs a sentence for it:

```yaml
automation:
  - alias: Alarm by voice
    mode: queued
    triggers:
      - trigger: conversation
        id: dismiss
        command:
          - "(stop|turn off) [the] alarm"
          - "alarm off"
      - trigger: conversation
        id: snooze
        command: "(snooze|five more minutes)"
    actions:
      - action: mqtt.publish
        data:
          topic: kiolauncher/<id>/alarm/command
          payload: '{"command": "{{ trigger.id }}"}'
      - set_conversation_response: "Okay"
```

Snoozing takes as long as is set in the alarm, whatever the sentence says, unless it sends `minutes` along. The alarm goes on ringing while you speak, so a loud one may
drown the wake word or the sentence. A locked panel listens only with "Use the voice assistant while
locked" on. The sentences and the message they send were tried as text, not spoken to a ringing tablet.

### When nobody gets up

```yaml
automation:
  - alias: Alarm unanswered
    triggers:
      - trigger: state
        entity_id: event.<tablet>_alarm
    conditions:
      - condition: template
        value_template: "{{ trigger.to_state.attributes.event_type == 'unanswered' }}"
    actions:
      - action: notify.mobile_app_<phone>
        data:
          message: "Nobody has answered the alarm {{ trigger.to_state.attributes.name }}"
```

The event comes with every alarm, whether `insist` is on or not.

### Lights with the alarm

The integration has a [blueprint](https://github.com/OneAndOnlyBaka/ha-KioLauncher#blueprints) for a light before the alarm. By hand:

```yaml
automation:
  - alias: Light with the alarm
    triggers:
      - trigger: state
        entity_id: event.<tablet>_alarm
    conditions:
      - condition: template
        value_template: "{{ trigger.to_state.attributes.event_type == 'ringing' }}"
    actions:
      - action: light.turn_on
        target:
          entity_id: light.bedroom
        data:
          brightness_pct: 60
          transition: 300
```

This starts when the alarm rings. To have the room get lighter **before** it, start from the sensor "Next alarm":

```yaml
automation:
  - alias: Sunrise before the alarm
    triggers:
      - trigger: time
        at:
          entity_id: sensor.<tablet>_next_alarm
          offset: "-00:30:00"
    actions:
      - action: light.turn_on
        target:
          entity_id: light.bedroom
        data:
          brightness_pct: 60
          transition: 1800
```

It follows the sensor when the alarm is moved, skipped or paused, and starts before every alarm of the tablet. An alarm
set less than half an hour ahead gets no sunrise, and one that is cancelled after the start leaves the light on. The lamp has to
support such a long `transition`. The automation was run in Home Assistant with a stand-in for the tablet's sensor and for the lamp.

## Timers

**With the integration**

```yaml
action: kiolauncher.start_timer
target:
  area_id: kitchen
data:
  name: Pasta
  duration: "00:09:00"
```

[More about it](https://github.com/OneAndOnlyBaka/ha-KioLauncher/blob/main/docs/guide.md#alarms-and-timers).

**Over MQTT**

```yaml
action: mqtt.publish
data:
  topic: kiolauncher/<id>/timer/set
  payload: '{"id": "pasta", "name": "Pasta", "duration": "00:09:00"}'
```

`duration` is `HH:MM:SS`, `MM:SS` or a number of seconds, in figures only and at most 24 hours; `id` and `name` are optional. Setting an `id` that
is already running starts that timer again. `timer/command` takes
`{"command": "pause", "id": "pasta"}`, likewise `resume`, `cancel`, `stop` (a ringing timer) and
`add` with a `duration`, and `{"command": "cancel_all"}`. `add` never leaves more than 24 hours on a timer.

`timer/event` says what a timer did: `started`, `paused`, `resumed`, `extended`, `finished`, `stopped` or `cancelled`, with `id`, `name` and
`left`, the milliseconds it still has.

Once set, a timer needs neither Home Assistant nor the network.

### Sleep timer

```yaml
action: number.set_value
target:
  entity_id: number.<tablet>_sleep_timer
data:
  value: 30
```

A part of a minute counts as a whole one; only 0 switches the timer off. It works also while Home Assistant may not change settings. What it stops is described in the
[user guide](user-guide.md#sleep-timer).

With the integration "sleep timer 30 minutes" is understood already. Otherwise Home Assistant needs sentences of its own. In `config/custom_sentences/en/kio_sleep.yaml`:

```yaml
language: en
intents:
  KioSleepTimer:
    data:
      - sentences:
          - "[set] [a|the] sleep timer [for|to|of] {minutes} minute[s]"
          - "(stop|turn off) the music in {minutes} minute[s]"
  KioSleepTimerOff:
    data:
      - sentences:
          - "(cancel|stop|turn off) [the] sleep timer"
lists:
  minutes:
    range:
      from: 1
      to: 240
```

For German the same file in `config/custom_sentences/de/`, with `language: de` and these sentences:

```yaml
          - "(Sleeptimer|Sleep-Timer|Sleep Timer|Schlaftimer) [auf|für|in] {minutes} Minute[n]"
          - "(stell|stelle) [den|einen] (Sleeptimer|Sleep-Timer|Sleep Timer|Schlaftimer) [auf|für|von] {minutes} Minute[n]"
          - "(Musik|alles) in {minutes} Minute[n] (aus|ausschalten)"
```

```yaml
          - "(Sleeptimer|Sleep-Timer|Sleep Timer|Schlaftimer) (aus|abbrechen|ausschalten)"
```

And in `configuration.yaml`, followed by a restart of Home Assistant:

```yaml
intent_script:
  KioSleepTimer:
    action:
      - action: number.set_value
        target:
          entity_id: number.<tablet>_sleep_timer
        data:
          value: "{{ minutes | int }}"
    speech:
      text: "Sleep timer set for {{ minutes | int }} minutes."
  KioSleepTimerOff:
    action:
      - action: number.set_value
        target:
          entity_id: number.<tablet>_sleep_timer
        data:
          value: 0
    speech:
      text: "Sleep timer cancelled."
```

An `intent_script:` that is there already gets the two entries added; the word may stand in the file only once. The
sentences were tried as text in both languages, not spoken.

### A spoken timer

Home Assistant's own voice timers belong to the satellite device that heard them and do not reach
the tablet by themselves. A sentence of your own passes the timer on. In
`config/custom_sentences/en/kio.yaml`:

```yaml
language: en
intents:
  KioTimer:
    data:
      - sentences:
          - "tablet timer [for] {minutes} minute[s]"
lists:
  minutes:
    range:
      from: 1
      to: 180
```

and in `configuration.yaml`:

```yaml
intent_script:
  KioTimer:
    action:
      - action: mqtt.publish
        data:
          topic: kiolauncher/<id>/timer/set
          payload: '{"duration": {{ minutes | int * 60 }}}'
    speech:
      text: "Timer set for {{ minutes }} minutes."
```

This example has not been run against a Home Assistant installation; adapt the sentence to your language.

## Telephone

With the app "KioLauncher Phone" installed beside the launcher and the telephone switched on (Settings → Telephone (SIP),
or the setup page in the browser; both offer it only while the app is installed), the tablet signs in at a SIP telephone system such as Asterisk or a FRITZ!Box. A call shows as a
card with large buttons, also above the lock and above other apps; the display comes on and stays
on while it lasts. Sound only. Without a telephone system, doors in Home Assistant and other panels ring through the
[intercom](#intercom).

| Entity | Type | Meaning |
|---|---|---|
| Call | sensor | `idle`, `ringing`, `dialing` or `active` |
| Caller | sensor | Name or number of the other side; empty without a call |
| Telephone line | sensor | `ready`, `connecting`, `failed`, `off`, or `missing` while the telephone is switched on but the phone app is not installed |
| Answer call, Hang up | button | |

More goes over `kiolauncher/<id>/call/command`.

**Starting and answering a call from Home Assistant is off by default**, because both open the
microphone. This covers the Answer call button, `answer` and `dial`. Switch on "Home Assistant
may start and answer calls" under Settings → Telephone (SIP) at the tablet or on the setup page to allow them; the
switch cannot be set over MQTT. Hanging up, declining, holding and the door buttons always work.

```yaml
# Call the door station (a number or name the telephone system knows)
- service: mqtt.publish
  data:
    topic: kiolauncher/<id>/call/command
    payload: '{"command":"dial","number":"**610"}'
# Press the first door button, or the one with the given name
- service: mqtt.publish
  data:
    topic: kiolauncher/<id>/call/command
    payload: door
- service: mqtt.publish
  data:
    topic: kiolauncher/<id>/call/command
    payload: '{"command":"door","button":"Garage"}'
# With several doors: at the one with this name
- service: mqtt.publish
  data:
    topic: kiolauncher/<id>/call/command
    payload: '{"command":"door","door":"Garden","button":"Gate"}'
```

A `number` is made of the letters a to z, the digits 0 to 9 and `+ * # - _ .`, up to 64 of them. Anything else, a blank,
an `@` or a letter such as `ü` for example, is refused, and `command/error` says so.

A door button sends its key tones into the call that is running, if that is a call with its door; to anybody else
nothing is sent, as they would hear the code. Only a single first door without a number counts as every caller. Without a call the panel calls
the intercom by itself, waits for it to answer and for its tone, sends the keys with the
microphone off and hangs up; that takes as long as the intercom needs to answer.

`answer` and `hangup` are plain words as well. While a call runs, a second caller knocks: `answer`
takes that caller and puts the first call on hold, `decline` turns the caller away. `hold` and
`resume` do what they say, `swap` changes between the call spoken in and the one on hold, and
`dial` during a call rings a second party while the first waits. When the call in front ends, the
one on hold comes back by itself. The Call sensor reads `idle`, `ringing`, `dialing`, `active` or
`held`; the Second call sensor reads `none`, `waiting: Name` or `held: Name`.

Besides, `{"command":"keys","keys":"12#"}` sends any key
tones. The panel turns down its own music while a call rings or runs; an automation on the Call
sensor can do the same for other loudspeakers in the room.

Whom the panel offers to call ("Call" in its head line: `sip_targets`) and the door intercoms
(`sip_door_name`, `sip_door_number`, `sip_door_call`, `sip_door_buttons` for the first, `sip_more_doors` for the others) can be read in `config` but are set at the tablet or on the setup page only (or come with a restored backup),
like server, user and password of the account: they decide whom the panel calls by itself, where a touch on a
familiar name leads, and what opens the door. Up to version 0.2.3 `sip_targets` could be set with `config/set`; that is refused now.

### Proposing numbers

The integration does this from its [list of doors and telephones](https://github.com/OneAndOnlyBaka/ha-KioLauncher/blob/main/docs/guide.md#telephone).

Home Assistant can propose names and numbers. The panel then shows a card with every change and the number it replaces, and nothing counts before somebody
there touches **Accept**, with the pattern where the lock is on. `numbers/propose` takes, signed and only while signed commands are required:

```json
{"id": "directory-7", "targets": ["Office=30"], "doors": [{"slot": 1, "name": "Street", "number": "20", "call": ""}]}
```

`targets` is the whole list of whom to call; without it the list stays. `doors` names places from 1 to 6, with all four fields, or with `slot` and `name` only for a door that keeps its numbers; the others stay.
Codes and cameras cannot be proposed. The last proposal counts, and one with neither list takes it back. It does not survive a restart of the launcher. The answer comes signed on `numbers/result`:
`{"id":"directory-7","result":"accepted"}`, or `refused`, `unchanged` (the tablet has these numbers already) or `impossible`, without asking anybody: it would have left
the first door without a number, and so taken every caller for the door, or it would have given other numbers to a door with buttons. Their codes were
entered for the numbers it has; change those at the tablet.

## Intercom

A door that hangs in Home Assistant rings at the panel, with the picture of its camera, buttons of your own and, where the
camera can do it, a conversation. Panels call each other. Neither needs a telephone system or the phone app: Home Assistant
runs it, either with the integration or with two blueprints that come with the launcher.

**With the integration** you add doors, groups and times under [Intercom and doors](https://github.com/OneAndOnlyBaka/ha-KioLauncher/blob/main/docs/guide.md#intercom-and-doors), and its own blueprint
**Doorbell** rings them. Do not run the blueprints below beside it, or tablets ring twice; it says so under Repairs.
The two sections about setting up are for the way without it. What is needed, and how a conversation goes, is the same.

![A door rings: its picture, two buttons, answer and decline](img/intercom.png)

**What it needs**

- **At the panel:** "Intercom through Home Assistant" under Settings → Voice and sound, or on the setup page. It is off at first
  and cannot be switched over MQTT. The launcher needs the microphone to be heard; without it you can only listen. An ARM
  processor is needed, which nearly every tablet has.
- **[Signed commands](#signed-commands)**, with "Only accept signed commands" on. Without it the intercom does nothing, because
  anybody at the broker could ring as "Kitchen" and listen in after a touch.
- **Home Assistant 2026.11 or newer.** For speaking with a door also "Two-way audio" under Settings → System → Labs, and a camera
  that Home Assistant can send sound to. Without either you see and hear the door but cannot speak, and the card says so.
  A camera for which Home Assistant offers no WebRTC has a picture here but no sound at all.
- **Between panels:** the tablets have to reach each other in the network. A guest network or a Wi-Fi that keeps its devices apart
  does not let them.

**A conversation begins only by a touch at the panel.** Home Assistant can ring, end a call and send the list of whom to call. It can
neither answer nor start a call, and there is no setting for it. Of two calls the one that waits goes on by itself when the other ends.

### Setting up a doorbell

1. Copy [`homeassistant/blueprints/automation/kiolauncher/`](../homeassistant/blueprints/automation/kiolauncher) into
   `config/blueprints/automation/kiolauncher/` and reload the automations (Developer tools → YAML), or import each file by its address on GitHub.
2. Create an automation from **KioLauncher: doorbell**, one for each door:

   | Field | What to enter |
   |---|---|
   | When it rings | Any trigger, such as the button of the bell |
   | Name of the door | Shown on the card |
   | Camera of the door | With picture and sound. Without one there are only the buttons |
   | More cameras | Up to 12, shown beside it, without sound |
   | Topics of the panels | One line each, such as `kiolauncher/<id>` |
   | How long it rings | 10 to 300 seconds |
   | Button 1 to 4 | A label, and what it does: open the door, switch the light on |

It rings at all these panels. Once somebody answers, it stops at the others. The buttons work without answering, too, and while
speaking.

**A button counts for 15 seconds** after the touch, so that nobody at the broker can hold it back and open the door later. The clocks of
tablet and Home Assistant have to agree that well.

### Setting up calls between panels

Create one automation from **KioLauncher: intercom between panels**, for all panels together:

| Field | What to enter |
|---|---|
| Panels | Name and topic of each, up to 12. The name is what the others see |
| Name for calling all of them | Offered from three panels on; whoever answers first gets the call. Empty: not offered |
| Doors that may be brought into a conversation | Cameras. See [several at once](#several-at-once) |
| How long it rings | 10 to 80 seconds |

Each panel then lists the others under **Call** in its head line. The blueprint sends the list when a panel comes online and when Home
Assistant starts.

The sound goes directly from panel to panel, encrypted. Home Assistant only passes on how they reach each other.

### Several at once

As with the telephone, a second call knocks while somebody speaks and can be taken; the first then waits. **Switch** changes between
the two, **Join together** makes one conversation of them, with up to four taking part, this panel included.

- Between panels everybody hears everybody, also after the one who joined them has left.
- **A door speaks with one panel at a time**, as most doorbells do. The panel that brought it in speaks with it; the others see and
  hear it, and their card says that they cannot speak. When the first one leaves, another takes over.
- The others get the door only if its camera is listed under "Doors that may be brought into a conversation". Otherwise the door
  stays with the panel that answered it.
- When two conversations are joined that several panels are in already, only those who were in contact with the panel that joins them
  are connected with each other.

### Entities

| Entity | Type | Meaning |
|---|---|---|
| Intercom | sensor | `idle`, `ringing`, `dialing` or `active`. Signed, like the state of a call |
| Intercom event | event | `call`, `answered`, `declined`, `ended`, `timeout`, `busy`, `action`, `held`, `resumed`, `join`. The entity does not check the signature: open no door because of it, the blueprints do check |

### Without the blueprints

Commands go to `kiolauncher/<id>/intercom/command`, always [signed](#signed-commands):

```yaml
- action: mqtt.publish
  data:
    topic: kiolauncher/<id>/intercom/command
    payload: >
      {% from 'kiolauncher.jinja' import kio_sign %}
      {{ kio_sign('kiolauncher/<id>/intercom/command',
                  {"command": "ring", "id": "door-" ~ (now().timestamp() | int), "name": "Front door",
                   "camera": "camera.front_door", "timeout": 45,
                   "actions": [{"id": "open", "label": "Open"}, {"id": "light", "label": "Light"}],
                   "media": [{"camera": "camera.garden", "label": "Garden"}]}) }}
```

| `command` | Fields | Does |
|---|---|---|
| `ring` | `id`, `name`; `camera` or `"panel": true`; `timeout` (5 to 300 seconds, 45 if missing), `actions` (up to four), `media` (as in a [message](#pictures-and-cameras-in-a-message)), `from` | Rings. With neither camera nor panel there are only the buttons |
| `end` | `id`; `reason`: `unanswered`, `declined`, `busy`, `taken` or `failed`; `from` | Ends it. With one of the first four reasons only if nobody speaks yet |
| `targets` | `targets`: up to 12 of `{"id": "kitchen", "name": "Kitchen"}` | Whom the panel offers to call. It keeps the list over a restart |
| `note` | `id`, `text` (up to 60 characters) | Says something on the card of a door for six seconds, such as that it has really opened. Not in a call between panels |
| `reached` | `id`, `timeout` | It rings where this panel has called. Without it the panel gives up after ten seconds |
| `signal`, `hold`, `join` | | What panels tell each other; made by the blueprint |

An `id` has up to 64 letters, digits, `_`, `.` and `-`. **Use a new one for each ring** between panels: one that is over is not taken again for two
and a half minutes, so that nobody can repeat it.

What happens at the panel comes on `intercom/event`, signed like the
[answers to messages](#signed-commands), with `event_type` and `id`: `action` names the button in `action`, `call` the one called in
`target`, `ended` a `reason` (`hung_up`, `failed`, `limit` or `unanswered`). An `end` from Home Assistant is not confirmed. `kio_valid(topic, payload, 15)` accepts an answer that is at most 15 seconds old.
What panels need to connect goes over `intercom/signal`.

**Limits:** two calls at a time, a third caller gets `busy`; a conversation ends after an hour; thirty commands a minute for calls between panels (one call
needs several), thirty rings of doors and thirty `end`. While the telephone is in use, a ring gets `busy`; a telephone call that is answered ends the intercom's.
Alarms go on ringing beside the call. The wake word is not listened for, and an announcement waits up to a minute and is then dropped
(`announce/error` says so).

## Weather below the clock

Enter a weather entity (such as `weather.home`) in the launcher's settings under "Rest screen and
clock", or in Home Assistant in the tablet's entity "Weather entity" (`weather_entity` in `config`). The clock then shows the condition and the temperature, for example
"Partly cloudy, 7.5 °C", with a small picture of the weather beside it, and follows every change. This needs the Home Assistant address and token
in the launcher's settings. For anything else (a forecast, the rain of the next hour) use the free
lines below.

The clock style "Black Forest" (`forest`) shows this weather in its wood instead of in words: rain,
snow, hail, fog, lightning, stronger wind, sunlight between the trunks or stars at night. Its shield
clock carries the temperature and the date in the arch above the dial. The style "Photos" (`photos`) prints it
in its newspaper, together with the newest message as the headline.

## Lines below the clock

```yaml
automation:
  - alias: Temperature on the tablet's clock
    triggers:
      - trigger: state
        entity_id: sensor.outside_temperature
    actions:
      - action: text.set_value
        target:
          entity_id: text.<tablet>_clock_line_1
        data:
          value: "Outside {{ states('sensor.outside_temperature') }} °C"
```

## Items on the clock

The topic `clock/item` puts things on the clock that have a meaning: a colour, an icon and how far they are. Every clock style draws
them in its own manner, from the cogwheel of the Black Forest clock to the flaps of the flip clock. One message is one item:

```json
{"id": "washer", "text": "Washing machine", "category": "household", "tone": "info", "icon": "mdi:washing-machine", "progress": 68}
{"id": "oven", "text": "Oven", "category": "household", "icon": "mdi:stove", "countdown": "00:25:00"}
{"id": "vacuum", "text": "Vacuum is cleaning", "icon": "mdi:robot-vacuum", "progress": "spinner"}
{"id": "window", "text": "Bathroom window is open", "tone": "alarm"}
{"id": "washer"}
```

The last one takes the washing machine away again.

![The same items on the Black Forest clock, the radio alarm, the seventies clock and the flip clock](img/clock-items.png)

| Field | Meaning |
|---|---|
| `id` | Required. A message with the same `id` replaces the item; one with only the `id`, or with an empty `text`, removes it. Letters without accents, digits, `_`, `.` and `-`, up to 64, so an entity id fits |
| `text` | What it says, up to 60 characters; a longer one is cut after a whole word. How large it is written follows from the room the clock has, see below |
| `tone` | `alarm`, `warning`, `info`, `done` or `neutral` (the default). The colour follows from it and is tuned to the clock colour; free colours are not possible |
| `icon` | Any icon of Home Assistant that starts with `mdi:`, except the logos of brands. Without one, `alarm`, `warning`, `info` and `done` have their own. With an unknown name the item appears all the same, with the icon of its tone, and `command/error` says so |
| `progress` | 0 to 100 for a bar, or `"spinner"` for something that goes on for an unknown time |
| `countdown` | Instead of `progress`: a duration as for [timers](#timers), up to 24 hours. It runs on the tablet, shows the time left, **does not ring** and goes a minute after its end. It has nothing to do with the launcher's timers |
| `category` | Items of the same category share one line and take turns every 8 seconds, marked "1/2". Same characters as `id` |
| `timeout` | Seconds until the item goes by itself, 1 to 604800 (7 days); 86400 (a day) if left out |

A message with anything else in it, a misspelt field for example, is refused as a whole and reported on `command/error`.

So that the clock does not get crowded:

- At most **three lines** come from Home Assistant, the free lines among them; two while three or more of the launcher's timers run.
- Alarms come first, then warnings, then the rest in the order in which they came. Of two alarms the newer one comes first. The next alarm
  of the alarm clock keeps its line; the title playing and the count of notifications give way.
- Alarms and warnings without a line of their own take turns on the last one, with "+2" beside it for how many are not to be seen. Others wait without a word.
- While something in a category is an alarm, only that is shown of the category; then only warnings, then the rest.
- The style **Minimal**, meant for the night, shows alarms and warnings only, at most two and dimmed, and with them the free lines. **Photos** prints as many as its newspaper has room for.
- The tablet keeps up to 12 items. With one more, the oldest of the least important goes. It takes 60 messages with progress or countdown a minute, and 60 others.

A text that is too long for its place, here and in the free lines, is written a little smaller first, then with its words hyphenated, then smaller
still and in one line more, down to a good half of the usual size. Only what does not fit even then ends with "…", after a whole word where it has several. Words
are hyphenated by the rules of the **tablet's language**, so write the texts in that language. Android brings these rules for German, English,
French and Spanish among others; where it has none, words stay whole and are written smaller.

Items do not wake the display and make no sound; use a [message](#messages-with-answers) for that. They can be read while the
panel is locked, and come back after a restart of the launcher. What came in the last five seconds before it may be missing. They do not
need "Home Assistant may change settings". On the start page and on the dashboard they do not appear.

Progress of a washing machine, and away with it when it is done:

```yaml
automation:
  - alias: Washing machine on the clock
    triggers:
      - trigger: state
        entity_id: sensor.washer_progress
    actions:
      - action: mqtt.publish
        data:
          topic: kiolauncher/<id>/clock/item
          payload: >
            {% set done = states('sensor.washer_progress') | float(0) %}
            {{ {'id': 'washer', 'text': 'Washing machine', 'category': 'household', 'tone': 'info',
                'icon': 'mdi:washing-machine', 'progress': done} | to_json if 0 < done < 100
               else {'id': 'washer'} | to_json }}
```

A window that is open:

```yaml
automation:
  - alias: Open window on the clock
    triggers:
      - trigger: state
        entity_id: binary_sensor.bathroom_window
        to: ["on", "off"]
    actions:
      - action: mqtt.publish
        data:
          topic: kiolauncher/<id>/clock/item
          payload: >
            {{ {'id': 'window', 'text': 'Bathroom window is open', 'tone': 'warning', 'icon': 'mdi:window-open'} | to_json
               if trigger.to_state.state == 'on' else {'id': 'window'} | to_json }}
```

With [signed commands](#signed-commands) the payload has to be signed, as for every other topic.

## Night

Night mode can follow a schedule set on the tablet. To let Home Assistant decide instead, leave the
schedule off and use the switch:

```yaml
automation:
  - alias: Tablet night mode with the bedroom light
    triggers:
      - trigger: state
        entity_id: light.bedroom
    actions:
      - action: "switch.turn_{{ 'on' if trigger.to_state.state == 'off' else 'off' }}"
        target:
          entity_id: switch.<tablet>_night_mode
```

## Voice assistant

The launcher uses Home Assistant's Assist pipeline directly. It needs, in the launcher's settings,
the address of Home Assistant and a long-lived access token (Home Assistant → your profile →
Security). Whatever pipeline is the preferred one is used, including one with Home Assistant Cloud.

With "Listen for the wake word" the tablet listens by itself and starts the pipeline at speech
recognition once the word was spoken, so Home Assistant needs no wake word engine. In `config` the
word is `assist_wake_word_model`: `okay_nabu` (default), `hey_jarvis` or `hey_mycroft`. `assist_device` is the id Home Assistant gives the
tablet as a device: with it "turn on the light" means the room the tablet is in. The integration sets it; empty is the default.
With `home_assistant` the microphone is streamed to Home Assistant all the time and the pipeline's
own engine, such as openWakeWord, does the detecting; that can be chosen at the tablet or on the setup page only. If the player entity is entered, the tablet's music
is turned down while the assistant listens and answers.

## Settings from Home Assistant

The integration takes tiles, colours, clock, night and display settings from one tablet and gives them to others as a
[profile](https://github.com/OneAndOnlyBaka/ha-KioLauncher/blob/main/docs/guide.md#profiles). It needs the same permission at the tablet as the messages described here.

`config` holds all settings that are not secret as one JSON document. A message to `config/set`
changes any part of them, for example to give several tablets the same tiles:

```yaml
action: mqtt.publish
data:
  topic: kiolauncher/<id>/config/set
  payload: >
    {"mode": "desk", "idle_dim_seconds": 120, "idle_dim_brightness": 5,
     "night_schedule": true, "night_start": "22:00", "night_end": "06:30",
     "tiles": ["org.jellyfin.mobile", "im.fluffychat"]}
```

`{"pause_video_on_leave": false}` keeps the launcher from pausing a film when its app is left for the launcher,
which it otherwise also does when Home Assistant puts a page in front.

Unknown keys and invalid values are reported on `config/error`; the rest is applied. `tiles` takes up to 200 entries: package names of apps, and `@call`, `@dashboard`, `@alarm` and `@clock` for what the launcher
does itself. One of those as a tile takes its word out of the head line; `@call` shows only where there is somebody to call.
A whole number may be written the way a template on a number helper writes it, `120.0` or `1.2e2`; `120.5` is invalid.
`auto_brightness_min` must not be above `auto_brightness_max`; to move both, send them in one message.
`device_name` is one line of at most 64 characters. The MQTT
password, the access token and the pattern can neither be read nor set this way. The Home
Assistant address (`ha_url`) can be read but not set: the token goes to that address, so it is
entered at the tablet or on the setup page. Left empty there, it becomes the server of the
dashboard address entered there. If the first dashboard address came from Home Assistant instead, enter the
Home Assistant address yourself; the settings show which server it would be. Changing the dashboard address or the view shown from Home
Assistant still works and does not change it.

The dashboard addresses (`dashboard_url`, `rest_dashboard_url`) can be changed to another page on
the same server, not to another server; that is done at the tablet or on the setup page. The server is the scheme, the
name and the port as they are written, whatever the case of the letters, and the usual port of the scheme (80 for `http`, 443 for `https`) is the same as none. A user name and password before the server
(`user:word@…`) can only be entered at the tablet or on the setup page: an address with others than those stored is refused, one without any is taken and drops them. An address with a name in other than ASCII letters, digits, `-`, `_` and `.`, or with a port that is no number from 1 to 65535, or longer than 2000 characters, is refused. A tablet without any address
yet takes the first one from Home Assistant. `set/lock` with `UNLOCK` works only while "Home
Assistant may unlock" is on in the lock settings. It is off by default; tablets set up when it was on by default keep it on. The whole remote configuration is off in a new
installation and is switched on at the tablet or on the setup page ("Allow Home Assistant to change settings"); tablets set up when it was on by default keep it on.
