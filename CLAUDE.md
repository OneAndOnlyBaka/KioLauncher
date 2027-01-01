# KioLauncher – instructions for Claude

An Android launcher for a tablet used as a wall or desk panel with Home Assistant. Two apps in
one Gradle build: `:app` (the launcher) and `:phone` (optional SIP telephone), sharing
`phone-api/src`. Kotlin, Jetpack Compose, `minSdk` 30, no Google services. GPL-3.0-or-later.

Read before larger work: `docs/architecture.md` (how it is built and why), `docs/security.md`
(known problems), `docs/homeassistant.md` (the MQTT interface).

## Build and test

```sh
./gradlew -q testDebugUnitTest assembleDebug
dev/test-scripts.sh          # after a change to dev/release-version.sh, dev/release-notes.sh, dev/check-push.sh, dev/tidy.sh or dev/hooks
```

APKs: `app/build/outputs/apk/debug/app-debug.apk`, `phone/build/outputs/apk/debug/phone-debug.apk`.
Unit tests cover parsers, payloads, arithmetic and the parts kept free of Android (`HaCommands`, `HaEntities`,
`AlarmCenter`, `TimerCenter`, `Gallery`: give a new gate or rule a test there); everything else is checked on a tablet (skill
`tablet`) against a backend in containers (skill `test-backend`).

A change is not done when it compiles. If it shows on the screen or goes over MQTT, try it on the
tablet and look at the result. Say plainly what was checked and what was not.

## Conventions

- **Everything in the repository is English:** code, identifiers, comments, documentation, the
  original texts, test data, skills and commit messages. Other languages appear only in the
  translation folders (`values-xx/strings.xml`), in proper names, and where a test is about a
  language's letters or date format. Commit messages are short and imperative, saying what
  changed for the user; no prefixes.
- Every source file starts with `// SPDX-License-Identifier: GPL-3.0-or-later`.
- Comments explain why, in plain sentences. No comment that repeats the code.
- `KioApp` creates and wires every long-lived object; parts get what they need through their
  constructor and talk through `StateFlow`s and callbacks. No dependency-injection framework, one
  activity.
- Anything that arrives from outside (MQTT, the setup page, Home Assistant) is parsed by a small
  pure function into a typed command, bounded in size, with a unit test. Only the package `mqtt`
  knows topics: `HaCommands` decides what a message may do, `HaEntities` reports, `HaBridge` ties both to the tablet.
- User-visible texts go into `strings.xml` in **all eight languages** in the same change (skill
  `translations`). Dates and times go through `ui/clock/TimeFormat.kt`; technical values use
  `Locale.ROOT`.
- Layouts are made for landscape tablets around 1280 × 800 and must survive long words (German,
  French, Polish) and right-to-left.
- The Black Forest scene and the clocks are drawn in code. No image assets for them.

## Things that must stay true

- **Never readable or settable over MQTT:** broker credentials, the Home Assistant token, the SIP
  account, the pattern and the password for a forgotten pattern, the switch for the pattern lock, the switches that allow unlocking and
  calls over MQTT, the switch of the intercom, the switch for unencrypted connections, the key for signed commands and the switch that asks for them, the accepted certificates of the broker and the telephone system. Dashboard addresses change server only at
  the tablet or on the setup page (`DashboardUrl.remoteAllowed`).
  The address and user of a camera at a door are not even readable there, and its password is a secret like the others.
  The Home Assistant address, the door intercoms' names, numbers and codes and whom the panel offers to call are readable but set only at
  the tablet or on the setup page, or restored from a backup there. Home Assistant may propose names and numbers, signed (`NumberProposal`): never codes or cameras, and nothing counts before somebody accepts at the tablet; nothing that carries the token may take its address from a remote setting.
  `dial` and `answer` over MQTT need that switch. A call is handed on by a touch only, and a door code goes only into a call with its own door. The intercom has no command that answers or calls: its microphone opens by a touch at the panel only (a call that waited goes on by itself when the one in front ends), and it takes
  signed commands only. The setup web page can be switched on only at the tablet; it may
  set everything except the pattern (as may a program that paired with the code shown there, `SetupApi`, by the same rules), its password and a photo folder on the tablet (`SetupForm`, `PhotoPage`), and a new setting gets a field there.
- Where the photos come from (`photoFolder`: a folder on the tablet, an album in Home Assistant or the uploaded ones) is chosen at
  the tablet or on the setup page only: never on MQTT, not in the backup. Photos are fetched from `config.haUrl` only, without the token.
  Photos are never sent or logged; their names appear on the panel and on the setup page only. Where a photo was taken is
  looked up in the launcher itself (`PlaceNames`), never at a server, and stored copies keep the place to about a kilometre only.
- Secrets are stored through `data/Secrets.kt` (Android Keystore) and never logged.
- The accessibility service keeps `canRetrieveWindowContent="false"`; notification
  access is used for counts, never sender or text, and for showing and controlling what plays while
  the quick panel is open, for pausing a film whose app was just left (`VideoPause`), and for stopping what plays when the sleep timer ends (`Silence`), never
  stored, logged or sent over MQTT; motion detection neither stores nor sends pictures.
- The phone app stores neither calls nor the account, and serves only a launcher signed with the same key.
- A new MQTT topic or remote setting follows the skill `remote-setting`, which starts with the
  question whether it may be remote at all. Have the `security-reviewer` agent look at changes
  that touch any of the points above.
- **No icons, logos or brand names of others in the repo:** no app icons, no screenshots with
  them, no maker's name on a clock face. Generated source images and scratch files stay outside
  the repo. The icons of clock items (Material Design Icons) come from a Maven package when the app is built, without those marked as
  brands (task `MdiIcons` in `app/build.gradle.kts`); do not add any by hand.
- No keys, tokens, passwords, private addresses, host names, device serials or e-mail addresses
  in the repo. Documentation uses placeholders. Test secrets live in `dev/.data/` (ignored).

## Documentation

**Before the last commit of every change, and before reporting it as done, go through the skill
`finish-docs`.** Keep these true in the same change that makes them wrong:

| File | Covers |
|---|---|
| `README.md` | What it is, honestly: includes "What it cannot do yet" |
| `CHANGELOG.md` | What is new for the people who use it, per version; becomes the text of the release |
| `docs/quickstart.md`, `docs/user-guide.md` | Using it; settings reference; limits; troubleshooting |
| `docs/homeassistant.md` | Entities, topics, remote settings, example automations, each with the action of the integration where there is one |
| `docs/network.md` | Ports and firewall, containers, separate networks |
| `docs/architecture.md` | Structure, protections and decisions, Mermaid diagrams |
| `docs/security.md` | Only what is a problem now, and what to do about it; delete a problem once it is solved |
| `docs/privacy.md` | What data goes where, what stays, and what is a privacy problem now |
| `docs/cra.md` | Whether the EU Cyber Resilience Act applies, and how the launcher stands to its requirements: update the tables when a default, the update path, logging or the reporting of problems changes |

The README states limits as they are (tested on one tablet, untested features, machine
translations). Do not soften them, and do not claim a test that was not run. Screenshots come
from the skill `doc-screenshots`.

Do not write plan, decision or analysis documents unless asked.

## Git and publishing

- Gitflow: work on `feature/<topic>` or `bugfix/<topic>` branched from `develop`, with small commits, each
  building and passing the tests, and merge it into `develop` (`--no-ff`). `hotfix/<topic>` branches from `main`.
  `main` changes only by a pull request on GitHub from `develop`, `release/*` or `hotfix/*`, and **every merge into
  `main` is a release** that the build publishes by itself. Never commit on `main`.
- Commit only when asked or when the task is plainly finished work the user asked for. **Never push, tag or open a
  pull request** unless the user says so in this conversation; the skill `publish-github` has the steps.
- The real history is pushed, commit by commit. So nothing private may ever be committed, not even to be removed
  in the next commit: `dev/check-push.sh` looks through every new commit before a push (`dev/hooks/pre-push`, switched
  on with `git config core.hooksPath dev/hooks`). The branch `local-history` holds the history from before the
  project was public and is never pushed.
- No file holds the version: the build works it out (`dev/release-version.sh`, `docs/architecture.md`).
- Commits use the GitHub noreply address.

## Devices and services

- The tablet is the user's own. Restore whatever a test changes; do not change Android settings,
  install apps or grant permissions beyond what was approved without asking. **Setting the device
  owner needs the user's explicit approval each time.**
- Test only against the `kio-test-*` containers. Other containers on this machine, the user's real
  Home Assistant, broker, router, telephone system and door intercom are off limits unless the
  user says otherwise.

## Skills and agents in this repo

| Skill | For |
|---|---|
| `tablet` | Driving the launcher on the tablet: install, MQTT, screenshots, languages, restore |
| `test-backend` | The containers, test calls, the stand-in door intercom |
| `translations` | Texts in eight languages, a new language, date and time formats |
| `remote-setting` | Checklist for anything Home Assistant can set or read |
| `security-finding` | Closing or adding a security problem: the gate, the ways around it, tablet proof, two reviews |
| `doc-screenshots` | Pictures for the documentation without others' logos |
| `finish-docs` | Last step of every change: find and close the gaps in the documentation |
| `publish-github` | Pushing branches, a release, a build to try out, and the privacy checks before (user-invoked only) |

| Agent | For |
|---|---|
| `translator` | One language's `strings.xml`, one agent per language in parallel |
| `tablet-tester` | One described check on the tablet, reported with screenshots; one at a time |
| `security-reviewer` | A change against the threat model, read-only |

Machine-specific values (tablet serial, device id, addresses) are in `.claude/local.env` and
`CLAUDE.local.md`, both ignored by git.
