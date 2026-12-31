---
name: security-finding
description: How to close or add a problem in docs/security.md of KioLauncher - building a gate for something reachable over MQTT (tablet-only setting, consent switch, address pinning), proving it on the tablet, writing the finding up honestly and having it reviewed twice. Use when asked to fix open security points or to close one of the listed problems, for a new protection, or when a review reports a way around one.
---

# Closing a finding

A finding is closed when the way in is shut, the ways around it have been looked for by somebody
else, and the document says exactly what was checked. Twice in this project the first fix was
correct for the key it named and open through a neighbour.

Paths are below `app/src/main/java/io/github/oneandonlybaka/kiolauncher/`.

## 1. Choose the gate

| Case | Gate | Example |
|---|---|---|
| A value decides where a secret or the microphone goes | Readable, not settable over MQTT: `LOCAL_ONLY` in `data/ConfigJson.kt` (the stored value coming back is accepted, so a whole configuration can be republished) | `ha_url`, `sip_door_number` |
| An address Home Assistant should still be able to steer | Same server as one entered at the tablet: `DashboardUrl.remoteAllowed` | `dashboard_url` |
| A command that is useful but dangerous | A switch that exists only at the tablet; decide the default by asking whether an existing automation breaks (then on) or whether it opens microphone or camera (then off) | `sipRemoteCalls` off, `lockRemoteUnlock` off (was on; existing tablets keep what is stored) |
| Trust in something the tablet is shown | Accepted by a touch at the tablet, stored, dropped when what it belongs to changes | `mqttCertPin`, `sipCert` |
| Nuisance | `mqtt/RateLimit.kt`, counted **after** parsing | `notify`, `announce`, `timer/set` |

A tablet-only setting is a field in `data/Config.kt` with key, read and write in `data/Settings.kt`, a
state and its place in `draft` in `ui/settings/SettingsFormState.kt`, texts in eight languages, and
**nothing** in `ConfigJson`, `Discovery`, `SettingCommand`, `HaCommands`, `HaEntities` or `setup/SetupForm.kt`.

## 2. Look for the way around before anybody else does

These were all real:

- **A fallback.** `haUrl.ifBlank { origin(dashboardUrl) }`: the guarded value was empty by default
  and then followed an unguarded one. Search for every reader of the value, not for its setter.
  Store what a fallback would compute at the moment somebody at the tablet saves.
- **Emptying, then setting.** A rule "allowed while nothing is set" is passed by clearing first,
  in one JSON message or in two. `ConfigJson.apply` works through keys in order on the changing
  configuration.
- **The second door.** The same key through `config/set` and through `set/<key>` in
  `mqtt/HaCommands.kt`; the same setting on the setup page (`setup/SetupForm.kt` writes
  the fields of one area and keeps the rest; what a change must drop is dropped in `settled`).
- **Check, then write.** A check against a remembered configuration followed by
  `settings.update` in a coroutine. Check inside `settings.update { … }`.
- **A neighbouring command.** `dial` was gated, `door` still dialled a number that was a remote
  setting.
- **Fail open at the start.** A flag read from settings starts as "not allowed" (`@Volatile`,
  fed by a collector), and the decision is made in the order the messages arrive, not in a
  coroutine per message.
- **Counting rubbish.** A limit counted before parsing lets anybody use up the room of real
  messages.

## 3. Tests

A unit test for the pure part of each gate: accepted, refused with the exact error text, and each
way around from step 2 as a case of its own. For a tablet-only setting: the key is "unknown" to
`ConfigJson.apply` and absent from `ConfigJson.encode`.

## 4. On the tablet

With the tablet skill (sections "Settings that only the tablet may change" and "Checking a
refusal"). Always both directions: refused when it should be, **and still working** when allowed
(the door button, the dashboard, the page switch from Home Assistant). A migration of stored
values is checked by installing over the old build and reading `topic config`.

Measure what can be measured: the microphone with `wav_level.py` (test-backend skill), TLS
against `dev/setup-mqtt-tls.sh` including a changed certificate.

## 5. Review, twice

Give the change to the `security-reviewer` agent with what it intends and the instruction to look
for ways around it, not for confirmation; list the candidates from step 2. If the agent type is
not offered in this session (it was created during it), start a general-purpose agent and tell it
to read `.claude/agents/security-reviewer.md` first. After fixing what it found, **have the fixes
reviewed again**: the second round found as much as the first.

## 6. Write it up

`docs/security.md` lists only what is a problem now: who can use it, what they get, what the
operator can do.

- A closed problem is **deleted** there, not marked as closed; the commit message says what the
  weakness was and what was checked on the tablet.
- What somebody can still do afterwards stays in the document, under the problem it belongs to.
  Never leave it out to make the problem look finished.
- The mechanism goes to "Protections" in `docs/architecture.md`. A test that was not run is
  not claimed there.

Then the other places that state the same fact: the "never over MQTT" lists in `CLAUDE.md`, the
skill `remote-setting` and the agent `security-reviewer`; `docs/homeassistant.md` (what stopped
being settable, what needs a switch now); `docs/user-guide.md` (settings reference); the README's
"What it cannot do yet".

Tell the user what changes for an existing installation: a button in Home Assistant that now does
nothing, a value that has to be entered at the tablet, a stored value that was filled in.
