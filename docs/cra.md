# KioLauncher and the EU Cyber Resilience Act

The Cyber Resilience Act (CRA), [Regulation (EU) 2024/2847](https://eur-lex.europa.eu/eli/reg/2024/2847/oj/eng), sets
cybersecurity rules for "products with digital elements" that are made available on the market of the European Union.
This page says how KioLauncher stands to it: whether the regulation applies, and how the launcher measures up to its
requirements all the same.

It is the maintainer's own reading of the regulation as of December 2026, written to be honest about gaps. **It is
not legal advice**, and no authority or lawyer has looked at it. What was read and what was not is listed
[at the end](#what-this-rests-on).

## In short

- **The CRA's duties for manufacturers do not apply to KioLauncher as it is published today.** It is free and
  open-source software that one private person gives away without earning anything with it. That is not "making
  available on the market", which the regulation ties to a commercial activity.
- **That changes for whoever uses it commercially.** Somebody who sells tablets with KioLauncher on them, or
  builds it into a product or a paid service, is the manufacturer of that product and answers for the launcher in it.
- **Measured against the CRA's requirements anyway, KioLauncher meets a good part and misses some clearly:** there
  are no automatic security updates, no promised support period, no machine-readable list of components (SBOM), no
  record of security events on the tablet, and the pattern lock is something the owner has to set up.
- The [integration for Home Assistant](https://github.com/OneAndOnlyBaka/ha-KioLauncher) is given away in the same way; this page does not go through the requirements for it.
- There is no CE marking and no declaration of conformity, and none is claimed.

## Does the CRA apply?

### What the regulation covers

| Question | What the regulation says | KioLauncher |
|---|---|---|
| Is it a "product with digital elements"? | Software or hardware whose use includes a data connection to a device or network (Article 2(1), Article 3(1)) | Yes in kind: an app that talks to an MQTT broker and Home Assistant |
| Is it "made available on the market"? | Supply for distribution or use on the Union market "in the course of a commercial activity", for payment or free of charge (Article 3(22)) | No, see below |
| Is there a "manufacturer"? | Whoever develops a product and markets it under their name (Article 3(13)); the duties fall on products made available on the market | Not in the sense of the regulation, as long as nothing is marketed |
| Is the maintainer an "open-source software steward"? | A legal person, other than a manufacturer, that supports free software meant for commercial activities on a sustained basis (Article 3(14), Article 24) | No: a private person, not a legal person, and the launcher is not made for commercial use by others |

### Why it is not a commercial activity

The recitals of the regulation say how free and open-source software is to be judged:

- Software that is openly shared and **not monetised** by whoever makes it is not a commercial activity (recital 18).
  How the development is paid for does not matter, and regular releases alone do not make it commercial.
- Signs of a commercial activity are a price, charging for support beyond the costs, an intention to monetise,
  requiring personal data for other reasons than security or compatibility, and donations that exceed the costs
  (recital 15).
- Hosting on an open repository alone is not making available on the market (recital 20).
- People who contribute source code to software that is not theirs are outside the regulation (recital 18).

Held against that, as things are in December 2026:

| Sign of a commercial activity | KioLauncher |
|---|---|
| A price for the software | None. GPL-3.0-or-later, the APKs are free on GitHub |
| Paid support, a paid edition, a licence check | None |
| Donations or sponsoring | None are asked for or accepted |
| Advertising, or data collected from users | None. The launcher sends nothing to its developer, see [privacy](privacy.md) |
| A company behind it, or a trademark | None. One private person maintains it in their spare time |
| Sold with hardware, or as part of a service | Not by the maintainer |

So the launcher is outside the scope, and neither the manufacturer's duties (Article 13, Article 14, Annex I) nor
the lighter ones for stewards (Article 24) apply to the maintainer. **This holds only as long as the table stays
true.** A price, paid support, donations meant to earn something, or an edition for companies would make the
launcher a product on the market, with everything below as a duty.

### If you sell or build on it

The GPL allows commercial use. The CRA then looks at whoever does it:

- Somebody who **sells tablets, panels or kits with KioLauncher installed**, or offers it within a paid product or
  service, is the manufacturer of that product. The launcher is a component in it, and the manufacturer has to
  "exercise due diligence" when integrating components from others, free ones included (Article 13(5)): know
  what is in it, check that it gets security updates, and that it does not weaken the product.
- A manufacturer who finds a vulnerability in a component has to report it to whoever maintains the component
  (Article 13(6)). For KioLauncher that is the private report described under
  [Reporting a problem](security.md#reporting-a-problem).
- The maintainer promises no support period and no response times, so a manufacturer has to be able to fix and
  ship the launcher themselves. The sections below show what else is missing for that.
- Installing it at home, for yourself or as a favour, is not placing anything on the market.

### Dates

| Date | What applies |
|---|---|
| 10 December 2024 | The regulation entered into force |
| 11 June 2026 | The rules on notified bodies (Chapter IV) |
| 11 September 2026 | Manufacturers have to report actively exploited vulnerabilities and severe incidents (Article 14): an early warning within 24 hours, a notification within 72 hours, a final report after 14 days or a month |
| 11 December 2027 | Everything else, among it the essential requirements of Annex I. Products placed on the market before that date are covered only once they are substantially modified, except for the reporting duty (Article 69) |

### If it were in scope: which class?

The regulation lists "important" and "critical" products with stricter conformity procedures (Annexes III and IV).
A home-screen launcher is not in the lists. Three entries come near and, in the maintainer's reading, do not fit:
"standalone and embedded browsers" (the dashboard is shown in Android's own WebView, and showing web pages is not
what the launcher is for), "smart home general purpose virtual assistants" (the voice assistant is Home Assistant's;
the tablet is its microphone) and "smart home products with security functionalities", such as door locks and alarm
systems (the launcher can call a door intercom and send it the code somebody stored, but it is not the lock).
A product that merely contains such a function does not fall into the class for that alone (Article 7(1)). The
Commission's technical descriptions of these categories were not read for this page, so this is not settled. As a
product of the default class, a manufacturer could assess conformity themselves.

## Measured against the requirements anyway

Not being obliged is no reason not to look. The tables hold the launcher against the essential requirements of
Annex I as they would apply to a manufacturer. "Met" means the maintainer thinks the requirement is fulfilled in
substance; nothing here has been assessed by anybody else.

### Annex I, Part I: properties of the product

| Requirement | State | How |
|---|---|---|
| (1) Designed and produced for a level of security that fits the risks | Partly | Threats and protections are written down in [architecture](architecture.md) and [security](security.md), and changes that touch them are reviewed against that. There is no formal, dated risk assessment as Article 13(2) and (3) ask for |
| (2)(a) No known exploitable vulnerabilities when released | Not met | Releases come with weaknesses that are known and published in [security](security.md): where signed commands are switched off a broker login is enough to command the panel, a login that may write Home Assistant's discovery topics can still have commands signed, the telephone set to UDP takes a call from any device in the network, and the pattern lock can be passed. They are design limits with a way to deal with each, but they are known |
| (2)(b) Secure by default; can be reset to the original state | Partly | Off by default: unencrypted connections, unsigned commands, settings changed by Home Assistant, unlocking and calls by Home Assistant, the intercom, the setup web page, motion detection. TLS is on, and the launcher makes its signing key at the first start and carries out nothing from Home Assistant until that has the key. Apart from motion detection, which Home Assistant can switch once it may change settings, each of these can be switched only at the tablet or on its setup page. **Not** on by default: the pattern lock, which needs a pattern and a password that only the owner can choose; a panel on a wall is meant to be touched by everybody in the house. Resetting is Android's "Clear storage" for the app; there is no button for it in the launcher, and a launcher that is device owner has to give those rights back first |
| (2)(c) Security updates, automatic by default, with a way to opt out and to postpone | Not met | The launcher does not update itself and does not look for updates. New versions are on GitHub; the integration for Home Assistant says when there is one; [Obtainium](../README.md#getting-it-and-keeping-it-up-to-date) can tell about them, which has been tried for installing on two devices and for updating on two tablets. Without either, nobody learns of an update |
| (2)(d) Protection from unauthorised access, and reports about it | Partly | Broker login, optional [signed commands](homeassistant.md#signed-commands), secrets and the switches that matter settable only at the tablet, a code and five tries for the setup page, a code of 60 random bits for a program that pairs with it, the pattern lock (weak, see [security](security.md#the-pattern-lock-can-be-passed); firmer as device owner, which has been tried briefly on one tablet), with a password for a forgotten pattern and pauses that grow to ten minutes after wrong tries. Refused commands are reported on an MQTT topic while they happen; nothing is recorded, and nobody is told of wrong patterns or codes |
| (2)(e) Confidentiality of data, stored and sent | Partly | Connections are encrypted unless somebody allows otherwise; passwords, the token and the signing key are encrypted with the Android Keystore; backups are encrypted with a password. The camera at the door is not encrypted unless it offers `https`. Telephone calls are not encrypted unless TLS is chosen; the sound of a call is then encrypted only if the telephone system can do that. The sound of the intercom is always encrypted between panels; to a door it is as far as Home Assistant or the camera's own WebRTC, and beyond that as the camera does it |
| (2)(f) Integrity of data, commands and configuration, and reports of corruption | Partly | Signed commands protect commands, and once a check has succeeded the reported state of the lock, motion and calls and the lists of alarms and timers; backups are sealed so that a changed file is refused; Android checks that an update is signed with the same key. Without signed commands a command's origin is not checked. Settings on the tablet are not protected against somebody with ADB or root |
| (2)(g) Only data that is needed | Met | See [privacy](privacy.md): nothing goes to the developer, sensors can be switched off one by one, pictures of the camera are neither stored nor sent |
| (2)(h) Essential functions stay available, also under attack | Partly | Clock, alarms and timers work without network. Floods of messages are cut off, which also keeps real ones away for up to a minute. With a broker that speaks MQTT 5 the launcher takes no message over 64 KiB; commands the broker kept (retained) are dropped. Not tested against deliberate overload |
| (2)(i) Does not harm the availability of other devices and networks | Met | Reconnects wait longer each time, up to half a minute; error reports are limited to thirty a minute, and "last touch" to one message in fifteen seconds |
| (2)(j) Small attack surface, external interfaces included | Partly | Few exported components, each guarded by an Android permission; the setup page, with its interface for programs and its announcement in the network, is off unless switched on at the tablet and switches itself off; the accessibility service cannot read window contents. The MQTT interface is wide by nature: about seventy entities and a settings topic |
| (2)(k) Limited impact of an incident | Partly | What an attacker over MQTT can reach is bounded by switches that only the tablet sets, secrets are never readable there, addresses that carry the token cannot be moved. The launcher itself has broad rights on the tablet (accessibility service, notification access, optionally device owner) |
| (2)(l) Security-relevant activity is recorded and can be monitored | Not met | There is no log of refused commands, failed sign-ins or changed settings. `command/error` shows refusals only to whoever listens at that moment |
| (2)(m) Users can remove all data and settings for good | Partly | Uninstalling or "Clear storage" removes everything on the tablet, the key in the Keystore included. What the tablet left elsewhere stays: retained messages at the broker (it removes them only when it changes broker or prefix while connected), the device in Home Assistant, the key file in Home Assistant's configuration, backups |

### Annex I, Part II: handling vulnerabilities

| Requirement | State | How |
|---|---|---|
| (1) Know and document components and vulnerabilities, with a machine-readable SBOM | Partly | [THIRD_PARTY_LICENSES.md](../THIRD_PARTY_LICENSES.md) is generated from the libraries that are really in the app, with versions, and a test fails if one is missing. It is a list for people, not an SBOM in a standard format, and the libraries are not checked against vulnerability databases automatically. The WebRTC library is native code that takes data from the network, so its updates matter most |
| (2) Fix vulnerabilities without delay, with security updates apart from feature updates where possible | Partly | Problems are fixed as the maintainer finds time; there is no promise. Security fixes come with ordinary releases, not apart |
| (3) Test and review security regularly | Partly | Unit tests for everything that parses input from outside, a review of every change that touches the protections, tries on a tablet and in an emulator. The consent for unencrypted connections and password-locked backups have been tried in emulators only so far, signed commands, the intercom and pictures and cameras in messages and calls also on one tablet, device owner mode briefly on one tablet. No audit or penetration test by anybody else, and nothing on a schedule |
| (4) Publish fixed vulnerabilities | Partly | GitHub's security advisories are there for it; none has been needed so far. [security](security.md) lists what is a problem now and drops what is solved, so the history is in the commits and release notes only |
| (5) A policy for coordinated disclosure | Partly | Private reports through GitHub are asked for in the [README](../README.md#problems-ideas-reports) and in [security](security.md#reporting-a-problem). There is no written policy with times for an answer and for publication |
| (6) A contact address for reports | Met | "Report a vulnerability" on the repository's Security tab |
| (7) Secure distribution of updates | Partly | APKs are signed with the maintainer's key and come from GitHub over HTTPS; Android refuses an update signed with another key, and the key's fingerprint is in the [README](../README.md#getting-it-and-keeping-it-up-to-date), and in the links for Obtainium, which then refuses a file signed with another key. The key is used by a build on GitHub, in a job apart from the one that builds, which runs nothing from the repository and no action of others; the actions of the build are named by commit and the Gradle download by its checksum. The libraries the build fetches are not checked against known checksums. Nothing is automatic |
| (8) Security updates without delay and free of charge, with a message about what to do | Partly | Free, yes. Release notes say what changed; there are no advisory messages to users, and no way to reach them |

### Other duties a manufacturer would have

| Duty | State |
|---|---|
| A support period of at least five years, stated with its end date (Article 13(8) and (19)) | None is promised. KioLauncher is a spare-time project of one person and may stop at any time |
| Updates stay available for ten years (Article 13(9)) | Releases stay on GitHub as long as the repository does; nothing is promised |
| Technical documentation, kept for ten years (Article 13(12) and (13), Annex VII) | [architecture](architecture.md), [security](security.md), [privacy](privacy.md) and this page cover much of the content; not in the required form |
| Information for users (Annex II) | Mostly there: purpose and limits in the [README](../README.md), secure setup in the [quickstart](quickstart.md) and the [Home Assistant guide](homeassistant.md#securing-the-connection), known risks in [security](security.md), removing data above. Missing: an end date of support, an SBOM, how to switch automatic updates off (there are none) |
| Reporting exploited vulnerabilities and incidents to the authorities (Article 14) | Not applicable to the maintainer; nothing is set up for it |
| Conformity assessment, EU declaration of conformity, CE marking | None, and none claimed |

## What would bring it closer

Not promises, but the list the gaps above lead to, most useful first:

1. An SBOM in a standard format (CycloneDX or SPDX) attached to every release, made by the build.
2. A check of the libraries against known vulnerabilities in the build, so that an affected version is noticed.
3. A written disclosure policy (`SECURITY.md`): what to report where, when to expect an answer, when it is published.
4. A note in the launcher when a newer release exists, with a switch for it, for tablets without Obtainium.
5. Release notes that name security fixes as such, and an advisory for each one that matters.
6. A record on the tablet of refused commands, wrong codes and patterns, and changes to the switches that matter.
7. Asking at the first start whether to set up the pattern lock, instead of leaving it off silently.

A support period cannot be promised by one person in their spare time, and without one the launcher cannot be the
only thing a commercial product relies on.

## What this rests on

- The text of Regulation (EU) 2024/2847 in the Official Journal of 20 November 2024, read in December 2026: the
  articles and annexes, and recitals 15 to 21 on free and open-source software. Recitals 48 to 99 were not read.
- The European Commission's page on the CRA and open source, as updated on 30 November 2026.
- **Not read:** the Commission's guidance on the CRA of July 2026 (C(2026) 6013) and its list of frequently asked
  questions, both of which say more about open source and about when software counts as placed on the market; the
  implementing act with the technical descriptions of the product categories; national rules and decisions.
- The state of KioLauncher described here is the one of this repository at the time of writing; the other documents
  are the ones to trust for details.
