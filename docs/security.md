# Security: known problems

What is a problem in KioLauncher today, who can use it, and what to do about it. The list comes
from the project's own reading of the code and tests on one tablet, not from an independent audit;
there may be problems nobody has found yet. How the launcher protects secrets and input is
described in the [software architecture](architecture.md#protections); what the panel tells about
the people around it is in [privacy](privacy.md).

| Problem | Who can use it | Severity |
|---|---|---|
| [A broker login is enough to command the panel](#a-broker-login-is-enough-to-command-the-panel) | Anybody who may publish to the tablet's topics, where signed commands were switched off; less with them | Medium |
| [Unencrypted connections can be allowed](#unencrypted-connections-can-be-allowed) | Anybody who can read your network's traffic, once you have allowed them | Medium |
| [Over UDP the telephone takes calls from anybody in the network](#over-udp-the-telephone-takes-calls-from-anybody-in-the-network) | Any device in your network, where the telephone signs in over UDP | Medium |
| [The setup web page can be imitated if the browser's warning is ignored](#the-setup-web-page-can-be-imitated-if-the-browsers-warning-is-ignored) | Somebody in your network, while the page is on | Low |
| [A backup file from somebody else is trusted](#a-backup-file-from-somebody-else-is-trusted) | Somebody who gets you to restore their file | Low |
| [The pattern lock can be passed](#the-pattern-lock-can-be-passed) | Somebody alone with the tablet for a while | Low |

## A broker login is enough to command the panel

The launcher accepts only [signed commands](homeassistant.md#signed-commands) unless that is switched off. Where
it is, the tablet cannot tell Home Assistant from anybody else who may publish to its topics. Such a person can

- **unlock the panel** without the pattern, if "Home Assistant may unlock" is on. It is off by default;
- **open the door**, if the telephone and a door button are set up: `door` calls the intercom and
  sends the code, and there is no switch against it. Ending, declining and holding a call and sending
  key tones into one that runs have none either;
- **switch on the voice assistant, its wake word and the motion detection**, where the remote settings are on:
  microphone and camera are among them. What they take in stays on the tablet or goes to your Home Assistant, never
  to an address of that person's choosing, and Home Assistant listening all the time cannot be chosen this way;
- **have the panel say a sentence** (`announce`), and so speak to whatever listens in the room. The panel's own
  assistant does not wait for its wake word while the panel itself speaks, rings or plays an alarm's music, and
  Home Assistant cannot start it then; a conversation that is open when the panel begins to sound ends there. A smart
  speaker beside the panel does listen, and so does the panel when its music player is started from Home Assistant or
  Music Assistant directly, or when an alarm's music plays on because Home Assistant did not take the order to stop
  it. Announcements sent one after the other, a
  silent sound file among them, keep the wake word off for as long as they come; the button on the panel still works.
  Give the assistant in Home Assistant no locks and no alarm system;
- create, change, delete, switch off and pause alarms, so that one does not ring;
- **show any camera** the access token may see, on the panel, over the lock as well, and put any picture with any label beside a call, a false view of
  the door for instance. The pictures go to the panel only, not to that person;
- **cover the panel** with messages whose pictures take the whole display, the pattern pad included. × closes each, and up to thirty a minute can follow, with as many changes of their pictures.
  Alarms, timers and calls stay above them;
- **write on the clock**, over the lock as well: an item can look like one of the launcher's own lines, such as a next alarm that does not
  exist, stays up to seven days and comes back after a restart. Such a person can also remove or replace real items, and with alarms of their own keep
  yours from being seen most of the time. At the tablet nobody can clear them; only a message with the same `id` or the end of its time does;
- show messages, wake the display, ring timers and have the panel speak, at night too. Only
  floods are cut off, and a flood also keeps real messages away for up to a minute;
- stop everything that plays and bring the launcher to the front with the sleep timer, and set an alarm that gets loud;
- change the remote settings, and make the tablet request any `http` or `https` address, also one
  only reachable inside your network, for a picture in a message again and again until it works or the message is gone. They learn little more than whether it worked. Where Home Assistant bans addresses after failed sign-ins, up to ten requests for closed paths after each start of the
  launcher, and announcements, can get the tablet banned;
- **send a message of any length**, where the broker speaks only MQTT 3 (the settings then say so). A tablet
  with little memory may stop over it, and a retained one comes again with every connection. A broker that
  speaks MQTT 5 is told that the tablet takes 64 KB and delivers nothing longer.

Whoever may only read the topics sees which page and dashboard view is open on the panel,
when the alarms ring and from when to when a vacation is entered. If music for alarms is set up, the names of
Music Assistant's radio stations and playlists are there too. So is a user name and password that somebody wrote
into the address of a dashboard (`https://user:word@…`).

**What to do**

- Set up [signed commands](homeassistant.md#signed-commands) and switch on "Only accept signed commands". The tablet
  then carries out only what Home Assistant signed with the key the two share, for this tablet and this topic, within
  the last minute and once. Reading the topics stays possible.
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
- Leave the remote settings off if you do not use them (they are off by default), or switch them off once the tablet is set up. The switch
  of each alarm in Home Assistant goes on working.
- Do not expose the broker to the internet.
- Do not let the voice assistant open locks or disarm an alarm system: in Home Assistant, expose to Assist only
  what anybody in the room may switch. A sentence can reach a microphone from any loudspeaker.
- Limit the size of messages at the broker too. For Mosquitto: `message_size_limit 65536`.

The [intercom](homeassistant.md#intercom) is not in this list: it takes signed commands only and is off where they are not required.

*What stays without signed commands:* a tablet must be able to write its own topics, so its stolen login still commands
that tablet.

*What stays with them:*

- **Whoever may write discovery topics below `homeassistant/`** can announce an entity of their own whose template
  signs a command for any tablet in the file. The command is signed when somebody uses that entity, or when an
  automation does. A tablet's own broker user may write such topics for its own entities, so a stolen tablet login is
  enough for this, and it can also announce one of that tablet's own entities anew with another template: nothing
  new appears then, and the switch you use every day signs something else. Look at devices and entities that appear
  or change in Home Assistant without your doing, and make a new key after you found one.
- **Everybody who may log in to Home Assistant** can have things signed, by using the entities or by writing a
  template. Signatures keep out those who have only the broker; they do not sort Home Assistant's users. The file
  signs for the present moment only, so nobody can take signatures for later along.
- **Much of what the tablet reports is not signed.** Signed are `notify/response`, `announce/result`, `numbers/result`, what happens at the
  intercom, with an alarm or a timer, the answer to the check and, once a check has succeeded, the lists of alarms and timers on
  `signed/alarms` and `signed/timers` and the entities for the lock, motion and the call. A broker login can still make up everything else
  towards Home Assistant, such as the settings, the next alarm, the page shown or the battery. What an alarm, a timer or the intercom does is
  signed, but the entities for these events do not check it: a broker login can have them say that an alarm was dismissed. Only a program
  that checks the signature, such as the KioLauncher integration, is safe from that. A broker login can also write to the unsigned topics
  `state/lock`, `state/motion` and `state/call`. Do not let an automation do something that matters on such a state alone.
- **A signed state can be held back, or shown again for about five minutes, or longer while the tablet sleeps.** `availability` is not signed, so a broker login can
  make the tablet look offline. When it "comes back", Home Assistant no longer knows the time of the last state, and
  accepts one recorded less than a minute ago. If the tablet notices that it was called offline, it reports the signed states again, at most every ten
  seconds. It does not notice a message that the broker does not deliver to it, for instance one over 64 KB with MQTT 5: then the old state stays until the state changes or
  the tablet reports by itself, every five minutes while it is awake; if it sleeps with the display off, that can take longer. Somebody can repeat both until the recording is a minute old;
  an automation on that state may run several times. Do not let one that opens a door rest on such a state alone.
  A state that was signed while the tablet's clock was more than a minute ahead can be shown later, when that time has come, and stays just as long. Whoever can keep the tablet away from the broker, for instance by signing in with its client id where the broker lets another user do so,
  can make the entities stand still and look available.
- **Whoever can read Home Assistant's configuration files**, or a backup of them, reads the key in
  `custom_templates/kiolauncher.jinja`, and so does whoever gets the file on its way from the tablet. Make a new key at
  the tablet if the file may have got into the wrong hands.
- **Whoever is on the tablet's setup page** can download the key or replace it; see below for when somebody else can be.
- **An answer of the tablet** (`notify/response`) that Home Assistant checks counts for 60 seconds, and Home Assistant
  does not remember which ones it has seen: somebody who records one can send it again within that minute. Give each card an id
  of its own and wait for the answer to that card only, as in [the example](homeassistant.md#signed-commands).
- **With the intercom, the key of one panel is enough to ring and answer as that panel**: whoever has it gets the calls to "Everybody" and can be let in on a
  conversation by a touch at another panel, under the name of the panel the key belongs to. The key is in Home Assistant's file and on the tablet.
  Take a lost tablet out of the file and out of the automation.
- **A broker login can disturb the intercom.** It can hold messages back or make a panel look offline, so that a call does not come about, a ring stops late, or
  somebody is shown as being on hold who is not. It cannot open a microphone, ring under a false name or press a button, unless it may write discovery topics (see above): then it can have a ring signed under any name,
  and whoever answers is listened to. It does read who calls whom,
  when, and the addresses of the tablets in your network.
- **Whoever is in a conversation can bring others in.** A panel that joins two calls connects those who take part, and lets another panel see and hear a door
  listed in the automation. The others see each name on their card, hear a tone, and may hang up. When the panel that speaks with a door leaves, another one
  that is in the conversation takes its place without a further touch.
- **What is said to a door is encrypted from the tablet to Home Assistant or the camera's own WebRTC.** Where Home Assistant passes it on to a camera, that depends on the camera; many take it unencrypted.
- **Messages are not hidden by the signature.** Only TLS keeps them from being read.
- **Before the first check that fits**, a broker login can make the tablet say that the key is wrong or that the
  check arrived without a signature, by sending such a check itself. That is no reason to switch signatures off: a
  check that fits always replaces the message, and from then on failed ones no longer show.
- **Whoever can set the tablet's clock back**, have the launcher started anew and publish at the broker can send a
  recorded command of that earlier moment once more. Android takes the time from the network without proof.
- A command can be refused in the first minute after the launcher starts, or when the clocks of tablet and Home
  Assistant are more than a minute apart: an alarm automation that relies on the tablet should not depend on that minute.

## Unencrypted connections can be allowed

The launcher connects to a broker without TLS, sends the access token to an `http` address and loads an `http`
dashboard only if "Allow unencrypted connections" (Settings → Connection) is on. It is off by default, and the settings mark it with a red dot while it is on. While
it is on, the MQTT password, the access token, the sign-in at the dashboard and all commands to such servers cross the network
readable. The token gives full access to Home Assistant with the rights of its user.

The switch does not cover three things:

- **Calls.** The telephone signs in over UDP by default, or TCP, and then neither the sign-in nor the sound of a call is
  encrypted. The password itself is not sent, but whoever records the sign-in can try passwords against it. With "TLS"
  the sign-in is encrypted, and the sound of a call as well if the telephone system can do that (SRTP). If it cannot, the
  call goes on without, and the panel does not say so.
- **Pictures and sounds** that Home Assistant names by an `http` address, for a message, the background or an announcement.
  Neither the password nor the token goes along.
- **The camera at the door.** `rtsp` and `http` are not encrypted, and few cameras offer anything else: whoever can read the traffic sees the picture.
  Most cameras ask for the password in a way that does not show it ("Digest"). One that asks in the plain way ("Basic") gets it readable, and so does
  whoever can answer in the camera's place. RTSP with encryption is not supported.

**What to do**

- Switch on TLS for the broker, use `https` for Home Assistant and the dashboard, and switch "Allow unencrypted connections" off.
  Then change the MQTT password and make a new token: the old ones may have been read.
- If the tablet asks whether to trust the broker's certificate, compare the fingerprint with the
  broker's before accepting (`openssl x509 -in server.crt -noout -fingerprint -sha256`).
  Accepting it unseen may mean accepting an attacker's.
- Create the token for a separate Home Assistant user, not for an administrator.
- Give the camera at the door a user of its own that may only look, with a password used nowhere else, and keep cameras in a part of the network guests cannot reach.
- Use "TLS" for the telephone if your telephone system offers it, switch encrypted sound on there (in Asterisk
  `media_encryption=sdes` for the tablet's account), and use a long password. If the tablet asks whether to trust the
  telephone system's certificate, compare the fingerprint first, as for the broker. Give the telephone system a
  certificate of its own, not that of an authority you use for other devices too: whatever was issued with an accepted
  certificate could pass as the telephone system.

## Over UDP the telephone takes calls from anybody in the network

The telephone signs in at your telephone system, and calls are meant to come from there. Over UDP, which is what
it uses unless you choose otherwise, they arrive at a port of the tablet that any device in your network can send to as
well. Such a device can make the panel ring, at night too, and name itself as it likes: with the number of the door
intercom the call shows as the door, with its buttons and the picture of its camera. Whoever answers it and presses one sends the door's code
to that device. If "Home Assistant may start and answer calls" is on, that device and a broker login together are
a microphone in the room.

With TCP or TLS the telephone opens no port at all: it connects to the telephone system, and calls come over that
connection only.

Both were tried on a tablet: over UDP a call sent straight to it, past the telephone system, rang under the name and
number it gave itself; over TCP there was no open port, and every such call was refused. Over TLS there was no open port
either.

Whoever can also read the traffic between the tablet and the telephone system can take over a call that runs: a new
call that names the same caller and the marks of the running one takes its place, and the panel shows no change.
Seen on an emulator and on a tablet, over UDP. A muted microphone stayed muted. A call on hold was not taken over, but
the panel went on showing it until somebody hung up there. A call that names somebody else rings like any other.

**What to do:** choose "TCP" or "TLS" for the telephone (Settings → Telephone) if your telephone system offers it.
Do not press a door button in a call you did not expect.

## The setup web page can be imitated if the browser's warning is ignored

The page is encrypted, but with a certificate the tablet made itself, which no browser knows. The browser
warns at the first visit, and the warning looks the same whether the page is the tablet's or that of
somebody in between. Whoever clicks it away without comparing may give the code, and with it the page, to
that person. They can then read what is typed there, take a backup, see which folders there are among the
media of Home Assistant, add or delete uploaded photos, change all settings, switch the pattern lock off, let
Home Assistant unlock and start calls, download the key for signed commands or replace it, switch "Only accept
signed commands" off, or put in another certificate. With the settings they can also **listen to the room**, if the
launcher may use the microphone: by entering a Home Assistant of their own and choosing the wake word that sends
the microphone there all the time. They do not get the stored passwords or
the token: these are deleted as soon as another server is entered, another certificate of the broker
or the telephone system is accepted, or unencrypted connections are allowed on the page.

Whoever had the page once can also leave a certificate there whose key they keep, and imitate the page later
under the fingerprint the tablet shows.

**A program can pair with the page as well**, which is how Home Assistant's integration sets a tablet up: with a code of twelve
characters that the tablet shows beside the six digits. Nobody in between can take part in that, as the code covers the certificate. But whoever
sees it on the display while the page is on, and is quicker than you, has the same power as whoever is signed in to the page. It is good
for one pairing, and the tablet then says that something has paired.

The tablet does not answer at all without encryption. A page that does open with `http://` is somebody
else's, and there the browser does not warn.

Whoever reaches the page can also keep you from it without knowing the code: five wrong codes switch it off, from
whomever they come, and two connections held open leave no room for a third. The same goes for a pairing. Nothing is learned that way but the tablet's id, which it also
announces in the network (mDNS) while the page is on. An app on the tablet that occupies port 8765 keeps the page from being switched on; the tablet says so. The page
answers only at the addresses the tablet shows and only to other devices: not to what comes from an address of the tablet itself and not at
an address that can be reached from outside your network. After the tablet got another address, switch the page off and on.

This risk is accepted, because the page is meant to be used once: it is off by default, can be switched on only at
the tablet, and switches itself off after 10 minutes without use. While the assistant of Home Assistant is open after pairing it counts as
used, so the page can stay on for about 40 minutes; then it goes off even if nobody closes the assistant.

**What to do:** type the address exactly as the tablet shows it, with `https://`. Before you
continue past the warning, compare the SHA-256 fingerprint of the certificate in
the browser with the one on the tablet. Or upload a certificate your devices trust, then there is no warning
to click away. If the tablet says that a certificate of your own is in use and you uploaded none, press "Use
the tablet's certificate again" there. Press "Save and switch the page off" when done, and leave the page off after that; the integration does so by itself.
If the tablet says that something has paired and it was not you, switch the page off and look through the settings.
If somebody else may have been on the page, make a new key for signed commands at the tablet.

## A backup file from somebody else is trusted

Backups are locked with a password, and a file that was changed does not open. That says that nobody changed your
file, not whose file it is: one that somebody else made opens with the password they tell you. Files made by
version 0.1.0 and before have no password at all, and they can still be restored. Such a file can name their
servers, and the passwords and the token typed in after restoring it would go there; it can switch the telephone
on, towards their telephone system, and the voice assistant and the motion detection. The launcher says when a
file has no password, forgets what it had stored for a server that changes and shows the new servers before
anything is replaced, but it cannot tell whether they are the right ones. A file cannot allow unencrypted
connections, remote settings, unlocking or calls from Home Assistant, or answering calls on a locked panel: it
can only take these away.

A password protects the file only as well as it was chosen: whoever has the file can try passwords as long as they like.

**What to do:** restore only files of your own, and read the servers named in the question. Make a new
backup with a long password and delete the old files.

## The pattern lock can be passed

The lock keeps out guests and children, not somebody with time or a computer:

- The pattern leaves traces on the glass.
- Patterns can be tried. Five wrong tries, patterns and passwords together, block the pad: for half a minute at
  first, then longer each time, up to ten minutes, and a restart does not begin the count anew. Across a restart
  the pause is kept by the time of day: whoever can set the tablet's clock forward and have the launcher started anew ends it early. That still leaves
  about 700 tries a day, and there are fewer than 400 000 patterns, most of them never chosen. A simple shape
  falls within days.
- The password for a forgotten pattern is a second way in. Whoever knows or guesses it removes the pattern.
  Choose one that is not a word or a date.
- **Without the accessibility service and without device owner rights the lock holds the launcher only.** A swipe
  from the edge still opens Android's bars, and from there the settings and every other app. That is how the
  launcher is after installing, until one of the two is set up; the settings say so in red where the lock is
  switched on, and mark the section while it is so.
- With the accessibility service the lock rests on that service. Whoever reaches Android's settings can
  switch it off, and the lock then no longer covers other apps and the system bars. Some systems switch it off
  themselves after an update.
- Calls can be answered on the locked panel, and with the [intercom](homeassistant.md#intercom) the buttons beside a ring be pressed there, a button that opens the door among them. Switch
  "Take calls while the tablet is locked as well" off if not everybody in the room may do that.
- ADB access passes it.

As [device owner](user-guide.md#a-firmer-lock-device-owner) the launcher pins itself while it is locked: Home, the
overview, the notification shade and the power menu do nothing, no other app can be started, and it comes back
locked after a restart. This has been tried briefly on one tablet, not in daily use. After a restart about a
quarter of a minute passes there until the launcher is in front and pinned. The traces on the glass and ADB stay, and so does Android's safe mode: on many tablets
holding a key while it starts brings it up without any added app, and so without the launcher and its lock.

**What to do:** do not rely on the pattern where a stranger is alone with the tablet, and leave USB
debugging off when you do not need it. Where the lock matters, make the launcher device owner.

## Reporting a problem

Please report a security problem privately through GitHub's "Report a vulnerability" on the
repository's Security tab, not in a public issue.
