---
name: publish-github
description: Push KioLauncher's branches to GitHub, make a release by merging into main, or cut a feature or bug build - with the privacy checks that have to pass first. Only on the user's explicit instruction.
disable-model-invocation: true
---

# Publishing to GitHub

Every push, tag and pull request happens **only when the user says so in this conversation**. An earlier
go-ahead does not count for a later one. A merge into `main` publishes a release to everybody who uses
Obtainium: say so before proposing it.

## Branches

| Branch | Holds | Gets changes by |
|---|---|---|
| `main` | what is released | pull request from `develop`, `release/*` or `hotfix/*`, as a merge commit |
| `develop` | what comes next | merge of `feature/*` and `bugfix/*`; merge of `main` after every release |
| `feature/*`, `bugfix/*` | one topic | branches from `develop` |
| `release/*` | settling a release, only where needed | branches from `develop` |
| `hotfix/*` | an urgent fix | branches from `main` |
| `local-history` | the detailed history from before the project was public | **never pushed**; the hook refuses it |

The real history is pushed, so every commit is public as it is. Commits use the GitHub noreply address
(`git config user.email` must end in `@users.noreply.github.com`).

## Checks before any push

```bash
git config core.hooksPath dev/hooks     # once per clone: runs the check on every push, deletes merged branches
dev/check-push.sh origin/develop..develop     # or without arguments: everything origin does not have
```

It looks through **every new commit**, not only the files as they are in the end: private addresses, passwords,
tokens and keys, paths and e-mail addresses, key files, and the addresses the commits were made with. Show the
user the result. A hit stops the push until it is removed from the history that is to be pushed (rewrite the
local commits; they are not public yet) or, if the line is fine, added to `dev/check-push.allow`.

Also by eye, on what is new:

- device serials, the tablet's device id, host names of the home network
- `docs/img/`: no logos or icons of other makers' apps, no logo of Home Assistant, of its interface only the forms of our integration, no real addresses or names
- no third-party app icons anywhere in the tree; no brand names on the clock faces
- `dev/.data/` is ignored and absent; test passwords in `dev/` are the documented throwaway ones
- `CLAUDE.local.md`, `.claude/local.env` and `.claude/settings.local.json` are ignored and absent

## A release

1. `develop` is pushed and its `build` is green. Tell the user which problems `docs/security.md` lists.
   `CHANGELOG.md` has a section for the version. Hold every point of it against `git log --no-merges v<last>..develop`: nothing missing that
   somebody notices, nothing claimed that is not there, limits said. `dev/release-notes.sh X.Y.Z` prints the text as it will be published.
2. Open a pull request from `develop` (or `release/*`, `hotfix/*`) to `main` and merge it **as a merge commit**.
3. The build on `main` works out the version (from `develop` or `release/*` the second number goes up, from
   `hotfix/*` the third; `release/1.0.0` names it itself), builds, signs, tags the merge commit and publishes.
   Name a release branch `release/X.Y.Z` in full or with a word (`release/next`): `release/1.0` or `release/v1` is
   refused after the merge, and `main` then holds a merge without a release.
   Nobody raises a version by hand and nobody pushes a tag `vX.Y.Z`.
4. Merge `main` back into `develop` and push it, so that the next version is counted from the new tag.

## A build to try out

Only from the owner, by a tag on a pushed commit whose `build` is green and whose `CHANGELOG.md` has a section `## X.Y.Z-feature.N`: what is
new since the last build and what to try. It is taken out again when the release comes:

```bash
git tag v0.3.0-feature.1 && git push origin v0.3.0-feature.1     # on develop, feature/* or release/*
git tag v0.2.4-bug.1 && git push origin v0.2.4-bug.1             # on hotfix/* or bugfix/*
```

The version is the one that comes next: after 0.2.3 a bug build is `0.2.4-bug.N`, a feature build `0.3.0-feature.N`
(or of the version a `release/1.0.0` branch names); the number after the dot counts up from 1 (at most 98). It is
published as a pre-release, which Obtainium shows only to those who asked for it (`docs/quickstart.md`).
Tags cannot be moved afterwards. A bug build needs its branch on GitHub: cut it before the branch is merged into
`develop`, because it is deleted then.

## What goes by itself

Merged `feature/*` and `bugfix/*` branches (locally with the merge into `develop`, on GitHub after its green build), and
builds to try out that a newer one of the same series or a release takes the place of. Tags, releases and
`local-history` stay. The rules are in `dev/tidy.sh`. Look at the run after a push: a warning there names what was not deleted.

## Settings of the repository

- Issues are on; the forms are in `.github/ISSUE_TEMPLATE/`. Wiki and Projects are off.
- Pull requests into `main` are merged as merge commits (the build reads the branch from the pull request);
  squashing is for pull requests into `develop`.
- "Private vulnerability reporting" is on; `docs/security.md`, the README and the issue forms point to it.
- Rulesets: no force push on any branch; `main` and `develop` cannot be deleted; `main` changes only by pull
  request with a green `build`, without exception; tags `v*` cannot be moved or deleted.
- Environment `release`: holds the four secrets of the key (`KIO_KEYSTORE_BASE64`, `KIO_KEYSTORE_PASSWORD`,
  `KIO_KEY_ALIAS`, `KIO_KEY_PASSWORD`), limited to the branch `main` and the tags `v*`. The same secrets at the
  level of the repository are deleted: there every pushed branch could read them.
- The signing key never goes into the repo. Launcher and phone app are signed with the same key; its
  fingerprint is in `dev/release-cert.sha256`, the README and the quickstart.

## What to keep

- Obtainium (`docs/quickstart.md`) tells the two apps apart by the file names of the APKs, `KioLauncher-v…` and
  `KioLauncher-Phone-v…`, and the builds from the releases by the title `KioLauncher v…`: keep both in the workflow.
  The links in `README.md` and `docs/quickstart.md` carry the same filters.
- Actions in the workflow are named by commit. To update one, look up the commit of the new version
  (`gh api repos/<owner>/<action>/commits/<tag> --jq .sha`) and write the version behind it as a comment.
- A new Gradle version needs its checksum in `gradle/wrapper/gradle-wrapper.properties` (`distributionSha256Sum`).
- GitHub's source archives are complete (no submodules).
