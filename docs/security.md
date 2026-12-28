# Security: known problems

What is a problem in KioLauncher today, who can use it, and what to do about it. The list comes
from the project's own reading of the code and tests on one tablet, not from an independent audit;
there may be problems nobody has found yet. How the launcher protects secrets and input is
described in the [software architecture](architecture.md#protections); what the panel tells about
the people around it is in [privacy](privacy.md).

| Problem | Who can use it | Severity |
|---|---|---|
| [A broker login is enough to command the panel](#a-broker-login-is-enough-to-command-the-panel) | Anybody who may publish to the tablet's topics | Medium |
| [Traffic is unencrypted unless you set it up](#traffic-is-unencrypted-unless-you-set-it-up) | Anybody who can read your network's traffic | Medium |
| [The setup web page can be imitated if the browser's warning is ignored](#the-setup-web-page-can-be-imitated-if-the-browsers-warning-is-ignored) | Somebody in your network, while the page is on; also if it is opened as `http://` | Low |
| [A backup file is trusted](#a-backup-file-is-trusted) | Somebody who gets you to restore their file | Low |
| [The pattern lock can be passed](#the-pattern-lock-can-be-passed) | Somebody alone with the tablet for a while | Low |

## A broker login is enough to command the panel

MQTT messages are not signed. The tablet cannot tell Home Assistant from anybody else who may
publish to its topics. Such a person can

- **unlock the panel** without the pattern, if "Home Assistant may unlock" is on. It is off by default, but on tablets
  set up when it was on by default it still is until you switch it off;
- **open the door**, if the telephone and a door button are set up: `door` calls the intercom and
  sends the code, and there is no switch against it;
- create, change, delete, switch off and pause alarms, so that one does not ring;
- show messages, wake the display, ring timers and have the panel speak, at night too. Only
  floods are cut off, and a flood also keeps real messages away for up to a minute;
- stop everything that plays and bring the launcher to the front with the sleep timer, and set an alarm that gets loud;
- change the remote settings, and make the tablet request any `http` or `https` address, also one
  only reachable inside your network. They learn little more than whether it worked.

Whoever may only read the topics sees which page and dashboard view is open on the panel,
when the alarms ring and from when to when a vacation is entered. If music for alarms is set up, the names of
Music Assistant's radio stations and playlists are there too.

**What to do**

- Give each tablet its own broker user, and let only Home Assistant's user write to the tablets'
  topics. For Mosquitto:

  ```
  user homeassistant
  topic readwrite kiolauncher/#
  topic readwrite homeassistant/#

  user tablet-kitchen
  topic read kiolauncher/abcd1234/#
  topic write kiolauncher/abcd1234/#
  topic read homeassistant/status
  topic write homeassistant/+/kiolauncher_abcd1234/#
  ```

  With a topic prefix of its own, `kitchen` for example, the tablet's lines name `kitchen/#` and
  `homeassistant/+/kitchen/#`, and the user `homeassistant` also needs `kitchen/#`.
- Leave "Home Assistant may unlock" off, or switch it off if no automation needs it, and leave "Home Assistant may
  start and answer calls" off: with the latter on, a broker login can also listen to the room through a
  telephone call.
- Switch the remote settings off once the tablet is set up, if you do not use them. The switch
  of each alarm in Home Assistant goes on working.
- Do not expose the broker to the internet.

*What stays:* a tablet must be able to write its own topics, so its stolen login still commands
that tablet. It can also announce an entity in Home Assistant that commands another one once
somebody uses it.

## Traffic is unencrypted unless you set it up

MQTT without TLS is the default, and `http` is accepted for the dashboard and Home Assistant. The
MQTT password, the Home Assistant access token and all commands then cross the network readable.
The token gives full access to Home Assistant with the rights of its user. The settings warn about
a token with an `http` address, but nothing forces encryption.

**What to do**

- Switch on TLS for the broker and use `https` for Home Assistant.
- If the tablet asks whether to trust the broker's certificate, compare the fingerprint with the
  broker's before accepting (`openssl x509 -in server.crt -noout -fingerprint -sha256`).
  Accepting it unseen may mean accepting an attacker's.
- Create the token for a separate Home Assistant user, not for an administrator.

## The setup web page can be imitated if the browser's warning is ignored

The page is encrypted, but with a certificate the tablet made itself, which no browser knows. The browser
warns at the first visit, and the warning looks the same whether the page is the tablet's or that of
somebody in between. Whoever clicks it away without comparing may give the code, and with it the page, to
that person. They can then read what is typed there, enter servers of their own and so be sent the **stored**
passwords or token, take the backup, see which folders there are among the media of Home Assistant, add or delete uploaded photos, change all settings, switch the pattern lock off, let Home Assistant
unlock and start calls, or put in another certificate.

It also works **without any warning** if the address is opened with `http://` or without the `https://`: the
tablet only answers such a call with the way to the encrypted page, but somebody in between can answer first
with a page of their own. A certificate your devices trust does not help against that.

Whoever had the page once can also leave a certificate there whose key they keep, and imitate the page later
under the fingerprint the tablet shows.

This takes somebody in your network at the time you use the page. The page is off by default, can be
switched on only at the tablet, and switches itself off after 30 minutes without use.

**What to do:** type the address exactly as the tablet shows it, with `https://`; a page that asks for the code
without `https://` in the address is not the tablet's. Before you
continue past the warning, compare the SHA-256 fingerprint of the certificate in
the browser with the one on the tablet. Or upload a certificate your devices trust, then there is no warning
to click away. If the tablet says that a certificate of your own is in use and you uploaded none, press "Use
the tablet's certificate again" there. Press "Save and switch the page off" when done.

## A backup file is trusted

A backup is not signed. One that somebody else has made or changed can name their servers, and the
passwords and the token typed in after restoring it would go there. The launcher forgets
what it had stored for a server that changes and shows the new servers before anything is replaced, but
it cannot tell whether they are the right ones. The file is not encrypted either, see [privacy](privacy.md#a-backup-file-can-be-read-by-whoever-has-it).

**What to do:** restore only files of your own, and read the servers named in the question.

## The pattern lock can be passed

The lock keeps out guests and children, not somebody with time or a computer:

- The pattern leaves traces on the glass.
- Whoever reaches Android's settings can switch the accessibility service off, and the lock then
  no longer covers other apps and the system bars.
- ADB access passes it.

Device owner mode would pin the launcher more firmly. It is implemented but **has not been tested
on a device**.

**What to do:** do not rely on the pattern where a stranger is alone with the tablet, and leave USB
debugging off when you do not need it.

## Reporting a problem

Please report a security problem privately through GitHub's "Report a vulnerability" on the
repository's Security tab, not in a public issue.
