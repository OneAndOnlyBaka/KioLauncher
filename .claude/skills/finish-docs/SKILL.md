---
name: finish-docs
description: The last step of every change to KioLauncher - go through the change and bring the documentation up to date before committing or reporting it as done. Use at the end of any task that changed code, settings, texts, MQTT topics or behaviour, before the final commit, and when asked whether something is documented.
---

# Documentation before "done"

A change is finished when somebody who only reads the documentation would expect what the launcher
now does. The usual gap is not the new feature but its side effects: what else behaves differently
now, and which old sentence has become wrong.

## 1. List what changed

Read the whole change, not only what you remember of it: `git status --short` (new files too) and
`git diff`, or `git diff <last documented commit>` if parts are committed already. Write down, in
one line each:

- what somebody at the tablet sees or does differently, **including what was fixed along the way**;
- what Home Assistant sees, sends or gets back differently;
- every new or renamed setting, key, topic, entity, permission and default;
- what is different in the special cases: locked, after a restart, without a pattern, with another
  app in front, without network, switched off in the settings;
- what could now be read, stored or sent that was not before.

## 2. Find the places

| Changed | Look at |
|---|---|
| Behaviour or a setting at the tablet | `docs/user-guide.md`: the section of the feature **and** the settings reference **and** troubleshooting |
| Entity, topic, command, `config/set` key | `docs/homeassistant.md`: the tables, the section, the exact key with an example payload |
| First steps, permissions | `docs/quickstart.md` |
| A port, or who connects to whom | `docs/network.md` |
| Anything the integration sends, reads or shows | `README.md` and `docs/guide.md` in the repository `ha-KioLauncher` |
| Structure, a protection, a decision | `docs/architecture.md`: text, "Protections" and the Mermaid diagrams |
| A problem that appeared, or is solved | `docs/security.md`: only what is a problem now; delete what is solved |
| What is shown, stored or sent about people | `docs/privacy.md` |
| A default that matters for security, how updates arrive, what is recorded, how problems are reported, anything earned with the project | `docs/cra.md`: the tables there |
| What the launcher can or cannot do, what was tested | `README.md` |
| Anything somebody who uses it notices | `CHANGELOG.md`, the section of the version that comes next: one point in plain words, with a link into the guide |
| The look of a screen that has a picture | `docs/img`, skill `doc-screenshots` |
| How to build, test or drive the tablet | `CLAUDE.md` and the skills in `.claude/skills` |

Then look for old sentences that are wrong now: `grep -rn` for the words of the feature, the names
of settings and keys, over `README.md docs CLAUDE.md .claude/skills .claude/agents`. Read the hits;
do not judge from the file name.

## 3. Write

- For each line of the list from step 1: name the sentence that covers it, or write it. "Nobody
  outside notices" is a valid answer for a pure refactoring.
- Names of settings exactly as in `values/strings.xml`, keys exactly as in `ConfigJson`.
- Plain sentences about what happens now, not about the change ("now", "new", "no longer").
- Limits as they are. Claim no test that was not run.
- English, with placeholders for addresses, names and ids.

## 4. Commit and report

- The documentation belongs in the same commit as the change that makes it wrong.
- Tell the user in one or two lines which documents changed, or that none had to and why. Do not
  say "documented" before steps 1 to 3 are done.
