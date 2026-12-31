---
name: remote-setting
description: Checklist for adding a setting, an entity or a command that Home Assistant can use over MQTT (a new config key, a switch/number/select/sensor entity, a new command topic). Use when a feature should be controllable or settable from Home Assistant, or a new state should be reported to it.
---

# A new setting or entity for Home Assistant

A setting that Home Assistant can change touches the same places every time. Work through all of
them; the ones that get forgotten are the translations, the documentation and the security
question.

Paths are below `app/src/main/java/io/github/oneandonlybaka/kiolauncher/`.

## 0. First: may this be remote at all?

Whoever may publish to the broker can use it where the user has switched off signed commands, which are on by default (see `docs/security.md`).
So before anything else:

- **Never remote, neither readable nor settable:** broker credentials, the Home Assistant token,
  the SIP account and password, the address, user and password of the camera at the door, the pattern and the password for a forgotten pattern, the switch for the pattern lock, the switches that
  allow calls and unlocking over MQTT (`sipRemoteCalls`, `lockRemoteUnlock`), the switch of the intercom (`intercomEnabled`), the accepted
  certificates of the broker (`mqttCertPin`) and the telephone system (`sipCert`), the switch for unencrypted connections (`allowPlain`), the key for signed commands and its switch (`Secrets.signatureKey`, `signedOnly`), the setup web page. An address that arrives over MQTT must
  pass `DashboardUrl.remoteAllowed` (same server as one entered at the tablet or on the setup page). The Home Assistant address and
  the door intercoms' names, numbers and codes, and whom the panel offers to call, are readable but not settable (`LOCAL_ONLY` in
  `ConfigJson`). Code that sends the token gets it with the address from `HomeAccess`, never from the dashboard address.
- **Think twice** about anything that decides where the tablet sends a secret or what it loads
  (addresses), anything that opens the microphone or the camera, and anything that weakens the
  lock. If it has to be remote, bind it to a switch that can only be set at the tablet or on the setup page, and add a
  line to "Protections" in `docs/architecture.md`, and to `docs/security.md` if a problem remains.
- Bound every value: ranges for numbers, lengths for texts and lists, `http`/`https` for addresses.

If in doubt, ask the user before building it. A setting that must stay at the tablet, or a gate
for something that is remote already, follows the skill `security-finding`.

## 1. The setting itself

- `data/Config.kt`: field in `Config` with its default. `data/Settings.kt`: a preferences key,
  reading and writing.
  Constants for limits go here too.
- `ui/settings/SettingsFormState.kt`: a state variable and the field in `draft` (an invalid value
  falls back to the stored one). The field or switch itself goes into the fitting `*Section.kt`
  beside it, with a hint line if the meaning is not obvious. There is no Save button: `draft` is saved by itself.
- `setup/SetupForm.kt`: a field in the same area of the setup page (`SetupFormTest` fails without it).
- Texts in all eight languages (translations skill).

## 2. Remote configuration

- `data/ConfigJson.kt`: add the key to `encode`, to the list of known keys and to `apply`.
  Invalid values return null there, which reports the key on `config/error`; valid parts of the
  same message are still applied. JSON `null` may mean "hand back to Android" where that makes
  sense.
- Test in `app/src/test/…/data/ConfigJsonTest.kt`: accepted, refused, round trip.

## 3. An entity of its own (only if it is used often)

- `mqtt/Keys.kt`: the key. `mqtt/Discovery.kt`: the entity in its group (`switch`, `number`, `select`, `text`,
  `sensor`, `button`). Settings are `config` category entities, diagnostic values `diagnostic`.
  The English name there makes the entity's id: do not change it later. The name people see is a
  text `entity_<key>` in all eight languages, listed in `mqtt/EntityNames.kt` (a test looks for gaps).
- `mqtt/HaEntities.kt`: publish the state when the setting changes (`publishSettings`). A setting is
  parsed in `mqtt/SettingCommand.kt` (with a test); for anything else handle the
  command in `mqtt/HaCommands.kt`, carry it out through `Panel` (in `mqtt/HaBridge.kt`), and test it in `HaCommandsTest`. Settings entities are refused while remote settings are switched off on
  the tablet; plain commands (display, messages, timers) are not.
- Signatures need nothing here: `onMessage` checks them before it hands a message on, and `Discovery.message` gives
  every entity with a `command_topic` its signing template (a test goes through all of them). An entity kind that
  writes its command itself, as the light does, needs templates of its own in `SignatureFile`. An answer of the
  tablet that an automation may act on goes out through `sealed`, as `notify/response` does.
- Test in `mqtt/DiscoveryTest.kt`.
- An entity that only exists on some tablets (a sensor) is announced only where it exists.

## 4. A command with a payload of its own

Parse it in a small pure function next to the feature (`LightCommand.parse`, `ShowCommand.parse`,
`CallCommand.parse`, `NotifyJson.parse`): strict, bounded, returning null for anything unknown,
with a unit test. `HaCommands` only routes.

## 5. Documentation

- `docs/homeassistant.md`: the entity table, the topic table, the list of remote settings, and an
  example automation if the use is not obvious.
- `docs/user-guide.md`: the settings reference and the section of the feature.
- `docs/security.md` if step 0 found something.

## 6. Check on the tablet

With the tablet skill: set the value over MQTT and read it back (`state <key>`, `topic config`),
send an invalid value and read `config/error`, change it in the settings and watch the state
follow, and check that it does what it says. Restore the tablet's value afterwards.
