---
name: publish-github
description: Prepare and push KioLauncher to GitHub as a squashed public branch, with the privacy checks that have to pass first. Only on the user's explicit instruction.
disable-model-invocation: true
---

# Publishing to GitHub

Creating the repository and every push happen **only when the user says so in this conversation**.
An earlier go-ahead does not count for a later push. Never push `main`: the local history is
detailed and stays local.

## How the public history is made

- Local work happens on `main` with small commits.
- GitHub gets the branch `public`, pushed as `main` there: one commit "Initial release" the first
  time, then one commit per version.

```bash
# first time
git checkout --orphan public && git commit -m "Initial release"
# later versions
git checkout public && git read-tree -u --reset main && git commit -m "Version x.y"   # merge --squash refuses: no common history
git checkout main
```

Commits use the GitHub noreply address, never the user's private e-mail
(`git config user.email` must end in `@users.noreply.github.com`).

## Checks before any push

Run them on the tree that will be pushed and show the user the result. Any hit stops the push
until it is explained or removed.

```bash
git checkout public
git grep -nIE "192\.168\.|10\.[0-9]+\.[0-9]+\.[0-9]+|172\.(1[6-9]|2[0-9]|3[01])\." -- . ':!docs/security.md'
git grep -nIiE "password *[:=] *[^ <$\"']{4,}|token *[:=] *[A-Za-z0-9_\-\.]{20,}|BEGIN ([A-Z]+ )*PRIVATE KEY"
git grep -nIiE "(password|passwd|secret|token|api_?key)[a-z_]*[\"']? *[:=] *[\"'][^\"'\$<@{ ]{6,}[\"']"   # quoted values
git grep -nI -e "/home/" -e "@gmail" -e "@gmx" -e "@web.de"
git ls-files | grep -iE "\.(jks|keystore|apk|aab|pem|p12)$|local\.properties|\.data/|\.env$|CLAUDE\.local"
git log --format='%ae %ce' | sort -u            # only noreply addresses
```

Also by eye:

- device serials, the tablet's device id, host names of the home network
- `docs/img/`: no logos or icons of other makers' apps, no Home Assistant interface, no addresses
- no third-party app icons anywhere in the tree; no brand names on the clock faces
- `dev/.data/` is ignored and absent; test passwords in `dev/` are the documented throwaway ones
- `CLAUDE.local.md`, `.claude/local.env` and `.claude/settings.local.json` are ignored and absent

## Settings of the repository

- Issues are on; the forms are in `.github/ISSUE_TEMPLATE/`. Wiki and Projects are off. Pull requests are squashed.
- "Private vulnerability reporting" is on; `docs/security.md`, the README and the issue forms point to it.
- Rulesets: no force push on any branch, without exception; `main` cannot be deleted and changes only by pull request with a
  green `build`, except for the owner, who pushes the squashed versions; tags `v*` cannot be moved or deleted.

## Releases

- A tag `v*` on the pushed commit makes the release: `.github/workflows/build.yml` builds, signs and publishes both APKs. Tags
  cannot be moved afterwards, so wait for the green build of `main` first. Raise `versionCode` and `versionName` in both apps.
- Try the signed APKs in the emulator before: `assembleRelease` with the key, which only the user can do as they have the password.
  The phone app has libraries for ARM only and does not install there.
- The signing key never goes into the repo. The workflow reads it from repository secrets
  (`KIO_KEYSTORE_BASE64`, `KIO_KEYSTORE_PASSWORD`, `KIO_KEY_ALIAS`, `KIO_KEY_PASSWORD`). Launcher
  and phone app must be signed with the same key.
- GitHub's source archives are complete (no submodules).
- Obtainium (`docs/quickstart.md`) tells the two apps apart by the file names of the APKs, `KioLauncher-v…` and
  `KioLauncher-Phone-v…`: keep these names in the workflow. The links in `README.md` and `docs/quickstart.md` carry the same filters. The filters were tried with 0.1.0; an update through Obtainium is still to be tried with the next release.
- The problems in `docs/security.md`: tell the user which there are before publishing.
