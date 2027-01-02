# User guide

How to use KioLauncher day to day and what each setting does. If the launcher is not installed
yet, start with the [quickstart](quickstart.md). What Home Assistant can do with the tablet, with
all topics and example automations, is in the [Home Assistant guide](homeassistant.md). Several tablets are
managed together with the [KioLauncher integration](https://github.com/OneAndOnlyBaka/ha-KioLauncher), which has a
[guide of its own](https://github.com/OneAndOnlyBaka/ha-KioLauncher/blob/main/docs/guide.md).

The pictures were taken on a 1280 × 800 tablet in landscape, with the "Forest" colour scheme and
the Arcticons icon pack.

- [The home screen](#the-home-screen)
- [The dashboard](#the-dashboard)
- [Rest screen and clocks](#rest-screen-and-clocks)
- [Pattern lock](#pattern-lock)
- [Messages from Home Assistant](#messages-from-home-assistant)
- [Alarms](#alarms)
- [Timers](#timers)
- [Sleep timer](#sleep-timer)
- [Brightness and night mode](#brightness-and-night-mode)
- [Voice assistant and announcements](#voice-assistant-and-announcements)
- [Music](#music)
- [Telephone and door intercom](#telephone-and-door-intercom)
- [Intercom through Home Assistant](#intercom-through-home-assistant)
- [Other apps' notifications](#other-apps-notifications)
- [Settings reference](#settings-reference)
- [Backup and moving to another tablet](#backup-and-moving-to-another-tablet)
- [Setup by browser](#setup-by-browser)
- [Languages and time formats](#languages-and-time-formats)
- [Limits you should know](#limits-you-should-know)
- [Troubleshooting](#troubleshooting)

## The home screen

![Home screen](img/home.png)

Large tiles start the apps the tablet is there for. Above them, the head line shows the time and
date on the left and, on the right, what is going on and where you can go:

| In the head line | Meaning |
|---|---|
| Bell with day and time | The next alarm, from 24 hours before it rings |
| Chips with a name and a time counting down | Running timers |
| "Sleep" and a time counting down | The [sleep timer](#sleep-timer) |
| "No network", "MQTT offline", battery | Shown only when something needs attention (the battery level always, if switched on) |
| **Assistant** | Starts the voice assistant (only if set up) |
| **Call** | Opens the list of numbers and door buttons (only with the telephone set up and its app installed) |
| **Dashboard**, **Clock**, **Alarm** | Go to that page |
| | **Call**, **Dashboard**, **Clock** and **Alarm** can be [tiles](#changing-the-tiles) instead, and then have no word here |
| **More** | Appears when the words do not all fit, and lists the ones that gave way |
| Gear | Opens the settings |
| Pencil | Change the tiles |

If the head line gets too full, the items on the left of the row give way first. Then the words go into **More**, starting
with **Clock**, then **Alarm**, **Dashboard** and **Call**; gear and pencil always stay.

### Changing the tiles

![Edit mode](img/edit.png)

Touch the pencil or hold a tile. Each tile then shows arrows to move it and a cross to remove it;
**Add tile** opens the list of installed apps. Before the apps it offers what the launcher does itself: **Call**
(where there is somebody to call), **Dashboard**, **Alarm** and **Clock**. Chosen as a tile, each of them is large and
where you want it, and its word leaves the head line; removed, the word comes back. **Done** leaves the mode. **All apps** is always the
last tile and lists everything installed.

Tiles show the app's banner if it has one (apps made for TVs do), otherwise its icon. With an icon
pack installed, such as Arcticons from F-Droid, all tiles can use icons in one style
(Settings → Home screen). The launcher's own tiles then take the pack's icon for a telephone, a clock and Home
Assistant, where it has one; the alarm keeps the launcher's drawing, as packs give alarm clocks the icon of the clock. Home Assistant can set the tiles too, which is handy for several tablets.

### Two modes

- **Desk display:** the tiles are the start page, the dashboard is one swipe away.
- **Wall display:** the dashboard is the start page, the tiles are one swipe away.

## The dashboard

Enter the address of a Home Assistant dashboard under Settings → Home screen, for example
`http://homeassistant.local:8123/lovelace/tablet`. The page is embedded as it is; you sign in once
and stay signed in. Leave the address empty to use the launcher without a dashboard.

The server in an address is a name of the letters a to z, digits, `-`, `_` and `.` (a container's
name such as `home_assistant` is one), or an IP address in its usual form (`192.0.2.7`, not `192.0.2`), with a port from 1 to 65535 if it has one. A name
with other letters (`ü`, `é`) is not accepted. A user name and password may stand before the server
(`https://user:word@…`) for a proxy that asks for them; with special characters written as `%40` and the like. That is for
other pages: Home Assistant's own dashboards show only an error with such an address, because the browser part refuses to load their texts. They are part
of the address, so they are not kept secret: the address goes to the MQTT broker and into a backup. The same
rules hold for the address of Home Assistant and for a background image, but do not write a user name or password there: the launcher does not sign in with them. An address without `http://` or `https://`
gets `http://` put before it; one that begins with `http:` or `https:` and not both strokes (`https:/…`) is refused, not guessed at.

Home Assistant can bring the dashboard to the front, on a view of its choice, for instance the
door camera when the bell rings, and send the tablet back to where it was afterwards.

An address with `http://` is loaded only if "Allow unencrypted connections" is on under Settings → Connection; the page says so otherwise.

If the page cannot be loaded, the launcher says why and tries again by itself.

## Rest screen and clocks

After a time without a touch, or when you touch **Clock**, the rest screen appears. It shows a big
clock or, if you prefer, a dashboard that is displayed live but takes no input. One touch brings
the launcher back. Typing in one of the launcher's fields counts as a touch, so the rest screen does not come
while you type; typing into a field of the dashboard does not.

Eight clock styles are built in. Colour, style and the lines below the clock are settings, and
Home Assistant can change them.

| Picture | Clock |
|---|---|
| ![Black Forest clock](img/clock-forest.png) | **Black Forest** – a shield clock in a thicket. Animals pass now and then, very rarely a figure from the old tales, and the woods take on the weather Home Assistant reports. |
| ![Seventies clock](img/clock-seventies.png) | **70s alarm clock** – in the manner of a 1970s alarm clock, with a hand pointing to the next alarm, from 24 hours before it rings. |
| ![Radio clock](img/clock-radio.png) | **Radio alarm** – seven-segment digits. |
| ![Flip clock](img/clock-flip.png) | **Flip** |
| ![Digital clock](img/clock-digital.png) | **Digital** |
| ![Analogue clock](img/clock-analog.png) | **Analog** |
| ![Minimal clock](img/clock-minimal.png) | **Minimal** – hours and minutes, very dark, for the night. |
| ![Clock with photos](img/clock-photos.png) | **Photos** – prints of your own photos, a newspaper with date, weather and news, and a pocket watch. See [Photo frame](#photo-frame). |

Below or beside the clock:

- the **date**,
- the **weather** from a weather entity of Home Assistant (symbol and temperature),
- the **next alarm**, from 24 hours before it rings,
- running **timers**,
- the **title playing** on the tablet's music player,
- up to three **free lines** that Home Assistant fills, an outside temperature for example,
- up to three **items** from Home Assistant with a colour for their meaning, an icon, and a bar, a countdown or a spinner: a washing machine,
  an open window, the oven. The free lines count among the three. Every clock draws them in its own manner. How to send them is in [Items on the clock](homeassistant.md#items-on-the-clock),
- how many **notifications** are waiting in apps that have a tile.

Alarm and timers have an icon in front. A text too long for its place is written smaller or hyphenated by the rules of the tablet's
language, and shortened only as a last resort. With the picture upright, the Black Forest and the seventies clock become smaller and have their
lines below them; beside a message card the seventies clock becomes smaller as well.

The clock creeps a few pixels to the side, up or down every minute so that nothing burns into the panel. Swiping up and
down on the rest screen changes the brightness.

### Photo frame

Choose the style **Photos** under Settings → Rest screen and clock, then where the photos come from:

- **Album from Home Assistant**: a folder among its media, with the folders in it. Put photos there in Home Assistant under
  Media → My media, where a browser can upload them, or on a network share it has as media storage. Several tablets can show the
  same album, and photos added or deleted there follow by themselves. Folders that integrations offer as media,
  photo albums for example, can be chosen too, as long as Home Assistant itself hands out the pictures; none of these has been tried.
  It needs the address and token under Settings → Connection. The tablet keeps the last 500 photos it has shown and
  goes on with these when there is no connection. A photo replaced by another of the same name may take a week to change. A single
  folder with some 25,000 pictures or more is too long a list to be read.
- **Uploaded photos**: sent from a phone or computer over the page of [Setup by browser](#setup-by-browser), under Photos. Several at once,
  up to 500 MB together and 50 MB each; the tablet keeps up to 500, scaled down to its display. The page also lists and deletes them. The
  first ones are shown at once if nothing else was chosen.
- **Folder on the tablet**: Android's file picker opens; the folder can be on the tablet, a memory card or a USB stick. Android 11 and later do
  not offer the top level of the storage or the folder Download itself, only folders inside them.

- Up to four prints lie on the table. After the set time, 10 to 3600 seconds, the next one falls onto
  the oldest. With four photos or fewer they simply stay.
- The order is that of the names, "Photo 2" before "Photo 10": first the photos of the folder, then its
  subfolders one after the other. At most 5000 photos are used. After a pause or a restart it goes on with the next one.
- **Place and date** of the shot are written on the white border, as far as the camera stored them in the file; without a place only the
  date, without both nothing. A date that lies more than a day ahead, from a camera whose clock was wrong, is left out. The place is the nearest town or village from a list in the launcher, so this needs no connection. The list
  has practically all places in Europe, elsewhere those with more than 500 people. Farther than 15 km from any of them, at sea for example, only the
  date appears. A quarter, a street or a sight is not named, and close to a border between two villages it may be the wrong one. JPEG, and WebP when uploaded, have been tried; on
  Android 11 the notes in a PNG are not found. Phones may leave the place out when photos are uploaded with their browser. "Write place and date on
  the photos" switches the writing off.
- New and deleted photos are noticed after each round, or after ten minutes. Photos are read and fetched only while the clock is in
  sight, and the originals are never changed. Which formats work depends on Android: JPEG and PNG have been tried, HEIC has not.
- The **newspaper** can be read where it says the date, the weather and the news; the rest is only grey lines.
  The headline is the newest message from Home Assistant, whose card with the buttons still appears. Without
  a message, the headline is what is wrong: no network, battery nearly empty, photos that are missing or cannot be reached, one that
  cannot be read, with its file name. Below that follow timers, the next alarm, the free lines and the playing title, as
  far as there is room. When there is much news, the text of the message goes first, then these.
- The **pocket watch** always has twelve hours. The clock colour has no effect on this style.

**The photos can be seen on the locked tablet too**, and Home Assistant can switch to this style by itself. Choose photos
that everybody in front of the tablet may look at. "Remove" takes the choice back, and with it the access to the folder or the photos
kept from the album. Uploaded photos stay until you delete them.

Home Assistant cannot choose the photos over MQTT. The choice is not in the [backup](#backup-and-moving-to-another-tablet), nor are the uploaded
photos, so both have to be done anew on another tablet.

## Pattern lock

![Pattern pad over the clock](img/lock-pattern.png)

Optional. Set a pattern of at least four dots under Settings → Lock. The tablet then locks
when the display goes off, after the idle time, on restart and when Home Assistant says so. A touch
on the locked screen shows the pad. Five wrong patterns block it for half a minute, and each further five for
longer, up to ten minutes; after the right pattern the pauses begin short again. The pad goes away by itself after
twenty seconds without a touch, except during such a pause, where it stays and counts down. The same pattern
guards the settings.

**The lock needs the accessibility service** (or device owner rights, see below). Without either it holds the
launcher only: Android's bars can still be pulled in from the edge, and from there its settings and every other app.
The settings say so in red while it is like that, and mark the section "Lock"; some systems switch the service
off after an update.

**If the pattern is forgotten.** Together with the first pattern you set a password of at least 8 characters:
letters without accents, digits and `- _ . ! ? @ # + *`. "Forgot the pattern?" under the pad asks for it, on keys
the launcher draws itself: the lock keeps fingers off Android's keyboard, and no keyboard app gets to see this password. The right password removes
the pattern, and itself with it, and opens the tablet; set a new pattern in the settings afterwards. Wrong passwords
count with wrong patterns: five of either block the pad, as described above. Write the password down somewhere else.
Without pattern and password only deleting the launcher's data in Android's settings opens it again, and with
them go all settings; as device owner not even that can be reached from the locked tablet. A pattern that was set
before there was such a password goes on working: Settings → Lock says that the password is missing and has the
button to set it. The password can be changed there at any time, and is removed with the pattern.

The launcher stays where it was: after the pattern you are back on the same page and the same view
of the dashboard. If the dashboard was open when the tablet locked, it even stays in sight, live
but only to look at. Over the tiles, the settings or another app the rest screen covers everything,
and after another app you come back to the launcher, not to that app. After the idle time, if one
is set, and after a restart the rest screen appears in any case. A dialog left open, such as the list
of whom to call, is closed when the tablet locks.

The launcher comes to the front the moment it locks. That also happens when the idle time runs out while you
watch a film in another app, because touches there do not count: set no idle time, or a long one, on a tablet
that is used like that.

If you would rather start afresh each time, switch on "Go to the start page when locking". The
start page then opens whenever the display goes off or the launcher locks, and the locked tablet
shows the rest screen. The switch also works without a pattern, whenever the display goes off.

While locked you can still answer messages, stop alarms and timers and, if you allow it, take
calls and use the assistant. If you allow it, Home Assistant can unlock without the pattern;
settings that were left open are closed then, because they ask for it.

### A firmer lock: device owner

Without more, the lock rests on the accessibility service, which brings the launcher back to the front and keeps
Android's bars from being touched. As *device owner* the launcher can have Android itself hold the lock: while
locked, Home, the overview, the notification shade and the power menu do nothing and no other app can be started,
also after a restart. Messages, alarms and timers still
show above the lock. Unlocked, everything is as usual.

Android lets an app become device owner only from a computer, and only while no account is set up on the tablet:

```sh
adb shell dpm set-device-owner io.github.oneandonlybaka.kiolauncher/.device.KioAdminReceiver
```

Settings → Device then shows "Device owner", and has the button that gives the rights back. Android does not let
the launcher be uninstalled while it is device owner: give the rights back first.

As device owner the launcher switches Android's own lock screen off, unless that asks for a PIN, pattern or password.
Giving the rights back switches it on again, also if you had it off before: choose "None" in Android's settings then.

This has been tried briefly on one tablet (Android 17), not in daily use. Make a backup of the settings
before you try it.

The lock keeps guests and children from using the tablet. It does not protect against somebody
with time, tools or a computer; see the [known security problems](security.md#the-pattern-lock-can-be-passed).

## Messages from Home Assistant

![Message card](img/message.png)

Home Assistant can show a card with a title, a text and up to four answer buttons. The card
appears over whatever is on the screen, also over other apps and over the lock, and can switch the
display on. Your answer goes back to Home Assistant, where an automation acts on it. A card
without an answer disappears after its time; cards that are still waiting survive a restart.

![Three cameras in one message, with a countdown and two answers](img/cameras.png)

A message can bring **pictures and live cameras** along. It then takes nearly the whole display: up to four pictures at once, the
question and its buttons below. If there are more, touch the arrows at the sides or swipe. Home Assistant decides what is shown and in which order, and can
bring a camera to the front that has just seen something move. Several such messages lie on top of each other, the newest in front, and cards that were there before wait beneath; × closes one.
All cameras are silent. How to send them: [Pictures and cameras in a message](homeassistant.md#pictures-and-cameras-in-a-message).

These pictures are shown over the lock as well: whoever stands in front of the panel sees them.

A card can also show **how far something is**: a bar with a percentage, a time that runs down, or a spinner for something that takes as long as it takes. See
[Progress and countdown in a message](homeassistant.md#progress-and-countdown-in-a-message). A countdown on a card makes no sound; for that there are
[timers](homeassistant.md#timers).

### The buttons on cards

Messages, calls, alarms and timers have the same large buttons, all of one height. On a low or small upright display they are a little lower, the pictures of a
message stand beside its text if the display is wider than high, and **Hang up** stands beside the microphone.

You need not scroll to reach a button: what does not fit becomes smaller as a whole, writing and buttons alike, until it does. Only if that would make it smaller than
60 percent of its size, as with a very long text, the card can be scrolled instead. Up to three messages are shown at once, fewer where they would become too small and one on a low display; a number such as **+2** beside the × of the first says how many wait behind. During a call and while an alarm or timer rings, messages wait beneath it, so that they cannot cover its buttons. On a very low one the message also covers the head line until it is answered or closed.

A touch in the first moment (0.4 seconds) after a card appears, or after its buttons change or move, does nothing: it was meant for what was there before.

## Alarms

![Alarms and timers](img/alarms.png)

The alarm clock is part of the launcher and rings without network or Home Assistant.

- Any number of alarms, each with a time, a name and its days: single weekdays, every day, or once
  on a date.
- **Skip the next one** leaves out one occurrence without switching the alarm off.
- On the night the clocks go forward, an alarm in the hour that is skipped rings at the jump (at 03:00 where the
  clock goes from 02:00 to 03:00). On the night they go back, an alarm in the hour that comes twice rings the first time only.
- **Vacation** (shown once there is an alarm that repeats) silences the alarms you choose from a first
  to a last day, both included. You can enter it ahead of time. The alarms stay switched on and ring
  again by themselves afterwards. An alarm you set later is not affected, unless you choose it on
  that page. Saving gives all chosen alarms the same days, also those Home Assistant had paused for
  others, and ends the pause of the rest. **End vacation** ends it early for all of them, **End pause** in an alarm just for that one.
  One-off alarms cannot be paused; they ring as set.
- **Sound:** an Android alarm tone, or **music** from Music Assistant: a radio station or a
  playlist, with its own volume and optional shuffle. If no music is audible fifteen seconds after
  the alarm went off, or if it stops later, the fallback tone rings instead. Home Assistant can
  choose tone, station or playlist too, see [Choosing the sound](homeassistant.md#choosing-the-sound).
- When an alarm rings, the display comes on dim and brightens slowly. A card offers **Snooze** and
  **Off**; it works over the lock and over other apps. While it snoozes, the head line shows a bell
  with "zz" and the time it comes back.
- **Nobody answers:** after ten minutes the alarm stops by itself. With **Oversleep protection** switched on in
  the alarm it does more: after three minutes the tone rings, instead of any music, and rises step by step to the full
  alarm volume, and the display goes to full brightness. If there is still no answer after ten minutes, it
  comes back after the snooze time, loud from the start, at most twice. Then it gives up, as perhaps nobody
  is at home. Your alarm volume is put back afterwards.
- **Another alarm becomes due while one rings:** the one that rings makes way for it as if its ten minutes were
  over, so one with oversleep protection comes back after its snooze time.

Home Assistant sees the next alarm and until when alarms are paused, gets an event when one rings, goes unanswered for three minutes, is snoozed or switched off, has
a switch and a choice of the sound per alarm, and can create and change alarms and enter a
vacation.

## Timers

![Timers in the head line](img/home-timers.png)

Several timers can run at once. Start one on the alarm page, with the quick choices or any number
of minutes, or from Home Assistant, by automation or by voice. Running timers show in the head
line and on the clock, also while locked (this can be switched off). When one is over, a card
offers **Stop** and **+1 minute**. Timers survive a restart and need no network once set.

## Sleep timer

For falling asleep to music or a film. Start it on the alarm page with 15 to 90 minutes, or from
Home Assistant with any number up to 240, also [by voice](homeassistant.md#sleep-timer). While it runs, that page offers **+15 min** and a way to cancel it,
and the head line shows what is left. When the time is up,

- everything that plays on the tablet is stopped, music and films alike,
- and if another app is in front, the launcher comes back with its start page: the dashboard on a
  wall display, the tiles on a desk display. A display that is dark stays dark; one that is on
  goes off after its usual time.

An alarm that is waking you with music at that moment plays on. What the timer reaches:

- **Other apps** pause when another app takes the sound, or when they are told to. The first works
  without any permission, but not with every app; the second needs notification access (Settings → Device).
- **Squeezelite** is stopped through Home Assistant, which needs address, token and the player
  entity. Without them the player app is closed, and has to be started again before the next music.
- An app that reacts to neither plays on behind the launcher, and a film in a small window may stay on the screen.
- What an app plays on a television or another speaker is left alone.

## Brightness and night mode

- **Quick panel:** swipe down from the top edge for the brightness slider and the night mode
  switch, and on the dashboard page also **Reload dashboard**. While something plays or is paused,
  it shows the title with buttons for previous, play or pause, and next (see [Music](#music)). Not
  available while the tablet is locked.
- **On the rest screen:** swipe up and down.
- **From Home Assistant:** the tablet's display is a dimmable light, with transition times.

Below five per cent the launcher darkens its own picture as well, so the panel gets darker than
its backlight allows; useful in a bedroom.

Automatic, each on its own switch:

- **Dim when idle** to a set level, bright again at a touch.
- **Night mode** by the clock or by a switch in Home Assistant: its own brightness, clock style
  and clock colour.
- **By the light in the room**, on tablets with a light sensor, between two limits. Some tablets have a
  sensor that reports nothing but 0 lx: until it has seen light once since the launcher started, the
  brightness is left alone, and the settings say so.
- **Wake at approach or movement**, on tablets with a proximity sensor or with motion detection
  by the front camera switched on.
- **Display timeout:** after how long without a touch the display switches off. A page shown by Home Assistant,
  a message or an announcement that is to wake the display, a call, an alarm and a timer that rings start that time anew.

## Voice assistant and announcements

With the address of Home Assistant and a long-lived access token entered (Settings →
Connection), the **Assistant** button starts Home Assistant's own Assist: it listens, shows what it
understood and speaks the answer. Home Assistant can start it too, from a physical button for
example.

A **wake word** is optional and off by default. The tablet listens for it itself: **Okay Nabu**,
**Hey Jarvis** or **Hey Mycroft**, spoken the English way. Until it was heard, nothing is sent to
Home Assistant. You can go on speaking without a pause, and if Home Assistant cannot be reached, the
panel says so. For a word of your own choose **In Home Assistant**: then the microphone is streamed
there all the time, and the pipeline needs a wake word engine. Either way the microphone stays on,
which uses power, and music from the tablet's own speaker makes the detection less reliable.

**Announcements:** Home Assistant can have the tablet speak a sentence or play a sound, at a
volume of its choice.

## Music

With the app **Squeezelite** from F-Droid installed, the tablet is a player for Music Assistant.
The launcher starts and stops the player (optionally together with itself), reports whether sound
is really playing, and can show the title below the clock. Music is turned down while the
assistant listens, while a timer rings and during calls. Home Assistant can set the tablet's
volumes for media, alarms and notifications.

![Quick panel with brightness, night mode and the music that plays](img/quick-panel.png)

The quick panel (swipe down from the top edge) shows what plays or is paused, with buttons for
previous, play or pause, and next. A button is grey when the player does not offer it. If several things play, one of them is shown.

- For **Squeezelite** this needs Home Assistant's address, the access token and the player entity.
- For **other apps** it needs notification access, as Android lets no app see media otherwise. Apps
  that do not announce their playback to Android do not appear.

**Films stop, music goes on:** when you return to the launcher from an app that is playing a film,
the film is paused, also if it would go on in a small window. The same happens when Home Assistant
puts a page in front. Going from one app straight to another pauses nothing until you are back in the
launcher. Start the film again in its small window and it is left alone until you have opened its app
again; without the accessibility service it is paused at every return. A film sent to a television
goes on. All this needs notification access; "Pause videos when leaving their app" under Settings →
Device switches it off.

Few apps tell Android whether they show films. Besides those that do, the launcher takes every app for
one that can shrink to a small window (picture in picture), unless it names an album or says that it
plays music or speech. That can be wrong: a video app without such a window plays on, and a music app with one
may be paused. Browsers are left alone. Tested with small test apps on an emulator, not with a
streaming service.

## Telephone and door intercom

| It rings | During the call |
|---|---|
| ![Incoming call](img/call-ringing.png) | ![Call with door buttons](img/call-active.png) |

The telephone is a second, optional app, **KioLauncher Phone**. Install it beside the launcher,
then enter one account at your telephone system (Asterisk, a FRITZ!Box, …) under
Settings → Telephone (SIP), an area that is there only while the phone app is installed, and touch the button that grants the phone app its microphone and
network permissions. Both apps must come from the same build or release; a phone app signed with another key counts as not installed. If you
remove the phone app, the account stays stored and is used again once the app is back. Changing the account later ends a running call.

Choose **TCP** or **TLS** as the way to sign in if your telephone system offers it. Over UDP, which is what is set
unless you choose, calls arrive at a port of the tablet that every device in your network can send to as well,
under any name; see [security](security.md#over-udp-the-telephone-takes-calls-from-anybody-in-the-network).

**TLS** also encrypts the sound of a call if the telephone system can do that; in Asterisk that is
`media_encryption=sdes` for the tablet's account. If it cannot, the call goes on without encryption. Without a port in the address, 5061 is
used. The telephone system has to show a certificate:

- One from an authority Android trusts is accepted by itself, if it names the address you entered. So is one from an
  authority of your own, once the authority's certificate is installed in Android's settings; switch the telephone off and
  on after installing or removing one.
- One the telephone system made itself is refused at first. The settings then show its SHA-256 fingerprint with a button to
  trust it. Compare it with the one at the telephone system before you touch it (`openssl x509 -in server.crt -noout
  -fingerprint -sha256`). The tablet then accepts only that certificate and those issued with its key, whatever name is in them, until you change the address, choose
  TCP or UDP, or touch **Forget**. If the telephone system shows another one later, the telephone does not sign in and the settings warn you.

- A call shows as a card with **Answer** and **Decline**, also over the lock and other apps, and
  switches the display on.
- **Door intercom:** enter the intercom's number and up to six buttons as `Name=Keys`, such as
  `Front door=#1`; which keys open a door is in the intercom's own settings. During a call with the intercom the buttons send those key tones. From **Call**
  in the head line they call the intercom just to send them and hang up. **Add a door intercom** adds up to five more, each with a name, buttons and a camera of
  its own. If a door is called at another number than the one it shows, enter that as well. Update both apps together: a phone app from before
  0.4.0 does not check who is on the line when a code is sent.
- **Numbers to call:** a list of up to eight `Name=Number`, shown under **Call**. A number, or a name the telephone system knows,
  is made of the letters a to z, the digits 0 to 9 and `+ * # - _ .`, up to 64 of them; the name before the `=` can be anything. A line that is no name and
  number, a ninth line, a door button without keys, or `@` and `:` where they do not belong mark the field red, and
  it keeps what was stored until it is right.
- During a call: **Microphone off**, **Hold**, **Hang up**, and **Ask somebody …** to call a second
  party while the first waits. While your microphone is off, its button is white and the card says so. A second caller knocks and can be taken; **Switch** changes between
  the two, and **Connect both** joins them and leaves.
- **Hand on …** gives the call to somebody from the list without asking there first. The telephone system does the rest: if nobody answers
  there, it decides what becomes of the caller, who may not come back to the tablet. Ask somebody first where that matters. Only a touch at
  the panel hands a call on. Tried with Asterisk; other telephone systems may not allow it, and the card then says that it did not work.
- **New numbers from Home Assistant:** a card shows which numbers would change. Accept them only if you or somebody in the house changed them there: they decide whom
  the tablet calls and who counts as the door.
- The call itself is sound only. A picture of who is at the door comes from a camera, see below.

### The camera at the door

Under Settings → Telephone (SIP) → **Camera at the door** you can enter a camera that is shown as soon as the door intercom rings, and during the
call. The tablet asks it directly, without Home Assistant.

- `rtsp://…` for a live stream (H.264, or what else the tablet can play), or `http://…` or `https://…` for a sequence of pictures (MJPEG) or a single one, which is fetched
  up to five times a second. The address is in the camera's manual, often under "RTSP" or "snapshot".
- User name and password go into their own fields. An address with `user:password@` in it is refused.
- **Check the picture** shows at once whether it works.
- If a number is entered for the first door, its camera is shown only for calls with it; without one, for every call that comes from no other door. The other doors need a number.

What Home Assistant [sends for the call](homeassistant.md#pictures-during-a-call) stands after it. Without a camera and
without such a message the call card looks as above.

On tablets whose built-in echo cancellation does not work, the phone lets only one side be heard
at a time while the other speaks.

## Intercom through Home Assistant

![A door rings: its picture, two buttons, answer and decline](img/intercom.png)

The door in the picture is made by a computer, the rest is the real card.

A doorbell in Home Assistant rings at the panel, and panels call each other, without a telephone system and without the phone app.
Home Assistant runs it, so it is set up there: see [Intercom](homeassistant.md#intercom). At the panel, switch on "Intercom through Home
Assistant" under Settings → Voice and sound and allow the microphone. It works only with [signed commands](homeassistant.md#signed-commands).

- **It rings:** the display comes on, also over the lock and other apps, with the name, the picture of the door and the buttons
  Home Assistant sent, such as "Open". The buttons work without answering. **Decline** stops the ringing at this panel.
- A conversation begins only when somebody touches **Answer** or calls; Home Assistant can do neither. **Microphone off**, **Hold** and **Hang up** do what they say; the microphone
  can be switched off while the sound is still being connected. A conversation ends
  after an hour at the latest.
- **Calling:** **Call** in the head line lists the other panels, "Everybody" among them. That works only while the panel is unlocked.
- **A second call** knocks and can be taken, the first waits. **Ask somebody …** calls another panel while the first waits. When one of the two ends, the one that waited goes on by itself, unless you had put it on hold yourself
  or the panel is locked and calls may not be taken there. **Switch** changes between the
  two, **Join together** lets all of them speak with each other, up to four with this panel.
- **A door listens to one panel only.** In a joint conversation the panel that brought it in speaks with it, the others see and hear it. The card says so.
- **"No sound from here."** Home Assistant offers no direct stream (WebRTC) for this camera: there is the picture and the buttons, but no conversation.
- **"You can hear, but not speak."** The camera or Home Assistant cannot take sound for the door, or the launcher may not use the microphone.
- **On a locked panel** calls can be answered and buttons pressed, unless "Take calls while the tablet is locked as well" is off under Settings → Lock. Then the card has the button
  **Unlock**, which asks for the pattern. The same goes for the telephone: without the pattern it can then only be put on hold, muted and hung up.

If a telephone call comes in during a conversation, it rings as well; answering it ends the conversation of the intercom.

## Other apps' notifications

If the launcher is given notification access, it shows how many notifications wait in each app:
as a number on the app's tile and as a line on the clock. Only the count is used, never the sender
or the text, so nothing private appears on a locked panel. This is how you notice a message in a
messenger; to read it, open the app. The same access lets the quick panel control what other apps
play, pauses films whose app you leave (see [Music](#music)) and lets the [sleep timer](#sleep-timer) stop them.

## Settings reference

![Settings](img/settings.png)

Touch the gear in the head line. With a pattern set, the pattern is asked first. The areas are
listed on the left, and a red dot marks one in which something is missing or failing.

There is no Save button. A switch or a choice applies at once; text is taken over a moment after
you stop typing, and when you leave the settings. A field that is not valid yet is marked and
keeps its stored value until it is.

| Area | What you set there |
|---|---|
| **Connection** | MQTT broker, port, TLS, user, password and topic prefix; the tablet's name in Home Assistant; whether Home Assistant may change settings (off by default); whether [unencrypted connections](security.md#unencrypted-connections-can-be-allowed) are allowed (off by default; a red dot stays at the area while there are any); [signed commands](homeassistant.md#signed-commands): making the key, the file for Home Assistant, the result of the last check, and "Only accept signed commands" (on in a new installation; once off, it can be switched on again after a check has succeeded; a red dot stays at the area while unsigned commands are accepted or Home Assistant has not shown the key yet); address and access token of Home Assistant (needed for the voice assistant, weather, music alarms, announcements, the playing title and the music buttons in the quick panel); setup by browser |
| **Home screen** | Wall or desk display; dashboard address; colour scheme, accent colour, icon pack; background image or colour, darkened and blurred; Android's status bar and the battery level |
| **Rest screen and clock** | Clock or read-only dashboard; clock style and colour, forest colour, where the photos come from, seconds per photo, place and date on the photos; idle time; lines below the clock; playing title; weather entity |
| **Display** | Brightness by the light in the room; wake at approach or movement; dimming when idle; display timeout; night mode with its own brightness, clock style and colour |
| **Lock** | Set, change or remove the pattern and the password for a forgotten pattern, and switch the lock on; whether locking leads to the start page (off by default); what stays allowed while locked: showing timers, using the assistant, answering calls (only while the phone app is installed or the intercom is on; on by default); whether Home Assistant may unlock (off by default) |
| **Voice and sound** | Voice assistant, wake word and who listens for it, echo cancellation; music player (Squeezelite) and the tablet's player entity; sound for timers; [intercom through Home Assistant](#intercom-through-home-assistant) (off by default) |
| **Telephone (SIP)** | Only while KioLauncher Phone is installed. Account and transport; with TLS, trusting a certificate the telephone system made itself; door intercom, its buttons and the [camera at the door](#the-camera-at-the-door); numbers to call; whether Home Assistant may start and answer calls (off by default, because both open the microphone) |
| **Device** | Which level of rights is active and what is missing, with links to the Android pages; other apps' notifications; pausing videos when leaving their app (on by default); which sensors are reported to Home Assistant; motion detection by camera; [backup](#backup-and-moving-to-another-tablet); version and licences; **Look for updates**, while [Obtainium](quickstart.md#with-obtainium) is installed |

Nearly all of these can also be set from Home Assistant, as single entities or as JSON for several
tablets at once. Passwords, the token, the pattern, the choice of the photos, the address of Home Assistant, the number and
buttons of the door intercom and everything about its camera, the switches that let Home Assistant unlock and start or answer calls, the switch of the intercom, and a
broker certificate you accepted cannot, nor can the wake word be moved to "In Home Assistant". The dashboard can be moved to another page from Home Assistant, to
another server only at the tablet or on the page of [Setup by browser](#setup-by-browser); links that lead out of that server are not followed. A value Home Assistant changes while the
settings are open on the tablet appears there at once, unless you are in the middle of typing.

## Backup and moving to another tablet

Settings → Device → **Backup** saves settings, tiles and alarms to a file and restores them from
one. Android's file picker asks where: on the tablet, on a USB stick, or wherever an installed app offers.

The file is encrypted with a password of at least 8 characters that you choose when saving and enter again when
restoring. **Without the password the file is lost**: nobody can open it, and it cannot be reset. Files made by version 0.1.0
and before have no password. They can still be restored; the launcher then says that somebody may have read or changed them.

The same works from a computer or phone: the page of [Setup by browser](#setup-by-browser) downloads the backup and takes
one back, with the same question before anything is replaced.

Not in the file are the passwords, the access token, the pattern and its password, the key for [signed commands](homeassistant.md#signed-commands) and its switch, the pictures and photos and the choice of the photos. It does hold
addresses (with a user name and password, if you wrote them into one), user names, phone numbers and door codes.

Restoring replaces **all** settings and alarms. Before that you are shown how many alarms the file holds and which servers in the file this tablet does
not know yet: restore only files of your own, as the passwords you enter afterwards go to these servers. With a file from
another tablet you choose whether this one **replaces the old one**. Then it takes over the name and the entities in Home
Assistant, which is only right if the old tablet is no longer in use. Otherwise it keeps its
own name and entities.

Afterwards:

- Accept the broker's certificate again, if it has one of its own.
- Enter the passwords and the token again. On the same tablet they stay, unless the file names another server or gives up the encryption.
- Sign in to Home Assistant on the dashboard page again, on another tablet or after the launcher was uninstalled.
- Set a pattern and switch the lock on, if there is none. The lock of the tablet stays as it is.
- Look at the switches that give Home Assistant power: changing settings, unlocking, calls, and at "Allow unencrypted connections". A
  file can switch these off, but not on. Nor can it have the wake word listened for in Home Assistant.
- Choose the photos for the clock again.
- Permissions, apps and icon packs are not in the file; tiles of apps that are missing show once these are installed.

## Setup by browser

Under Settings → Connection → Setup by browser the tablet offers a small web page in your network and shows
its address and a six-digit code. Open the address on a computer or phone, exactly as shown and with
`https://`, and enter the code. The page has the same areas as the settings on the tablet (the telephone only while its app is installed), one for the photos and one for its certificate.
Each area is saved by itself with its own button; what you do not save is lost when you open another one. If
something in an area is not accepted, nothing of it is stored, the fields concerned are marked, and passwords have
to be typed once more.

Also there:

- **Connection** shows whether the broker connection stands, and lets you trust or forget a broker certificate
  Android does not know. Under "Key for Home Assistant" it makes the key for [signed commands](homeassistant.md#signed-commands),
  downloads the file for Home Assistant and shows the line for a file that is there already.
- **Home screen** takes a picture from your computer or phone as the background (JPEG, PNG or WebP, up to 10 MB).
- **Lock** has the switch for the pattern lock once a pattern is set.
- **Photos** chooses an album from Home Assistant for the clock style [Photos](#photo-frame), and takes, lists and deletes uploaded photos.
- **Device** downloads a [backup](#backup-and-moving-to-another-tablet) or restores one.

Only at the tablet: setting, changing and removing the pattern and the password for a forgotten pattern, a photo folder on the tablet, tiles, alarms, Android's permissions and the
accessibility service. If something you switch on needs the microphone or the camera and Android has not
allowed it yet, the page says so; the tablet asks when its settings are open. Stored passwords and the token are
never shown; the page can replace them. If you enter another broker, Home Assistant or telephone server there, or switch the
encryption to it off, or accept another certificate of the broker or the telephone system, or allow unencrypted connections while a broker without TLS or an `http` address of Home Assistant is entered, the password or token stored for it is deleted; type it in the same step.

**Connect with Home Assistant**, on an empty home screen and under Settings → Connection, switches the same page on and shows the
address and a **pairing code** of twelve characters. Enter both in Home Assistant's KioLauncher integration; it fills everything in, checks it and switches the page off. A code is good for one pairing, and
only while the page is on. With a certificate of your own on the page, go back to the tablet's certificate first. If the tablet says that port 8765 is taken, another app uses it.

The page is off unless you switch it on at the tablet. It switches itself off with "Save and
switch the page off", after 10 minutes without use, after five wrong codes and whenever the
launcher restarts.

**The certificate.** The page is encrypted (HTTPS); a call with `http://` gets no answer.
The tablet makes the certificate itself, so the browser warns at the first visit. The tablet shows the
certificate's SHA-256 fingerprint: compare it with the one in the browser's certificate details before you
continue. The certificate lasts 825 days. It is made anew only when it has expired, the next time you switch
the page on. The browser also warns again when the tablet has got another address.

To avoid the warning, upload a certificate that your devices trust, under **Certificate of this page**: PEM
files, or PKCS#12 (`.p12`, `.pfx`) with its password. It must not have expired, must belong to the key and
needs an RSA key of 2048 bits or more, or a P-256 or P-384 key; otherwise nothing changes. It is used at once
and stays until you replace it, **also after it has expired**; the page and the tablet then say so. "Use the
tablet's certificate again", on the page and in the settings on the tablet, leads back. A certificate of your
own is not in the backup.

The page was checked with Firefox on Linux and with command line tools (curl, OpenSSL), with the launcher on an Android 11
emulator. Safari, Chrome and browsers on a phone have not been tried.

## Languages and time formats

The interface is available in English, German, French, Spanish, Italian, Dutch, Polish and
Portuguese and follows the tablet's language; with any other language it is shown in English.
Dates and weekdays follow the language of the texts. The 12 or 24 hour format and the first day
of the week follow Android's settings. Right-to-left languages are laid out correctly, with
English texts.

All translations except English and German are machine-made and have not been reviewed by native
speakers. Corrections are welcome.

## Limits you should know

- Developed and tested on **two tablets** (Android 17, landscape, 1280 × 800 and 1920 × 1200), most of it on the first only. It also runs on a small smart display
  with LineageOS 18.1 (Android 11, 960 × 480) as a bedside clock, where only parts have been tried; how cards fit such a low display
  has been tried in an emulator. Android 12 to 16 have not been tested, and of portrait only the cards and the items on the clocks, in an emulator.
- **Device owner mode** has been tried briefly on one tablet (Android 17: the lock, calls, a timer, an update, a
  restart, an alarm, a message card, the display switched off by Home Assistant, giving the rights back), not in daily use.
- The **telephone** has been tested against Asterisk only, not with a FRITZ!Box or a real door
  intercom. TLS with encrypted sound has been tried on a tablet with certificates the telephone system made itself; one from an authority installed in Android in an emulator only, and a publicly trusted one not at all.
- **Encrypted MQTT** has been tested with a broker that has a certificate of its own, accepted at the tablet; not with a publicly trusted certificate.
- **Signed commands** have been tried on one tablet and in an emulator, against Home Assistant in a container, not yet in daily use.
- The **sleep timer**, **backup** and the insisting alarm have been tried in an emulator, the sleep timer
  with Android's sample music player, not with a video app.
- The **items from Home Assistant on the clock** have been tried on all eight clocks: lying on one tablet (Android 17), upright in an emulator (Android 11) only.
  Together with a title that is playing they have been tried on that tablet, with a player made up in Home Assistant instead of real music.
- The clock style **Photos** has been tried in an emulator (Android 11) and on a Fire HD 10, albums with the media folder of Home Assistant only. With the picture upright, message cards cover the date in the newspaper.
- **Pictures and cameras** in messages and calls have been tried with cameras made for the test, not with a real one: on one tablet (Android 17) over WebRTC,
  four at once for a minute, and in an emulator (Android 11) over HLS and as single pictures, all through Home Assistant. The camera at the door was tried
  over RTSP on both, and over HTTP, single pictures and MJPEG, in the emulator only, with programs that stand in for a camera.
- The **intercom through Home Assistant** has been tried on one tablet (Android 17) and in an emulator (Android 11), with programs that stand in for the doorbell and
  for other panels, up to four in one conversation, and between a Fire HD 10 and two emulators with sound in both directions, also joined (the two emulators cannot reach each other, so not between those); not with a real doorbell, and not between two real tablets. How well one understands each other in a real room
  has not been judged by people. There is no picture between panels. It needs an ARM processor.
- There is **no video in the SIP call** itself, no call transfer, no conference. If the person you speak
  with tells the tablet to call somebody else (a SIP transfer), it does not; you stay with that person until they hang up.
  A telephone system that passes a call on by letting a new one take its place makes the tablet ring for the new one;
  while a second call is there already, the new one is told that the line is busy.
- **Squeezelite** up to version 0.10.1 only keeps running if it may show its notification; the
  launcher tells you when that permission is missing.
- **Motion detection** keeps the camera on, so Android shows its camera indicator, and it needs
  some light in the room. Meant for tablets on a charger.

## Troubleshooting

| Problem | What to check |
|---|---|
| "MQTT offline" in the head line | Settings → Connection shows the reason. On Android 17: is the permission for devices in the local network granted? |
| The tablet is missing in Home Assistant | Is discovery on in the MQTT integration? May the broker user write the [topics the launcher uses](homeassistant.md#topics)? The launcher says "Connected" even if not |
| The newspaper says "Photos cannot be reached" | Folder: is the memory card or USB stick in place, was it renamed, moved or deleted? Album: "Album from Home Assistant" under Settings → Rest screen and clock says what is wrong with address, token or folder |
| New photos of an album do not appear | Without a connection the tablet goes on with those it has and says nothing. Open "Album from Home Assistant" to see whether it gets there |
| A film plays on after its app was left, or music stops | Settings → Device: notification access must be given for films to be paused. Which app shows films is a guess, see [Music](#music); switch "Pause videos when leaving their app" off if it stops the wrong one |
| The sleep timer ran out and an app plays on | Settings → Device: notification access lets the launcher tell apps to pause. A few apps react to nothing, see [Sleep timer](#sleep-timer) |
| After the sleep timer no music plays through Music Assistant | The player app was closed because Home Assistant could not be asked. Start it again, and enter address, token and player entity |
| A picture or camera says "No picture. Trying again." | Does the camera show a picture in Home Assistant? Is it switched on? For the camera at the door: is the address right? |
| A picture says "No access to Home Assistant" or "The camera refuses user name and password." | The tablet does not go on trying, so that it is not shut out. Enter the token, or user name and password, again |
| A camera in a message is some seconds behind | It came over HLS. See [how a stream is shown](homeassistant.md#pictures-and-cameras-in-a-message) for what WebRTC needs |
| The display does not go off, the lock does not hold | Settings → Device: the accessibility service may have been switched off, which some systems do after an update |
| Android's own lock screen appears | Set the system's screen lock to "None" |
| Cards do not appear over other apps | "Display over other apps" is not allowed |
| "Look for updates" opens Obtainium, which does not find the app | The launcher has not been added there yet. Use the link in the [quickstart](quickstart.md#with-obtainium) |
| The download in Obtainium does not go on | Open Obtainium and stay there: Android halts it in the background |
| **Update** in Obtainium does nothing | Pull its list down to refresh it: the build it offers may be gone. Obtainium also needs Android's permission to install apps |
| After an update the tablet shows the home screen it came with | Press Home. The launcher comes back by itself if "Display over other apps" is allowed or the accessibility service is on |
| The dashboard is stuck or on the wrong page | On the dashboard page, swipe down from the top edge and tap **Reload dashboard**. It starts over at the address in the settings and stays signed in. The Reload dashboard button in Home Assistant does the same, but keeps to the page Home Assistant asked for last |
| Home Assistant shows a red error box, and names such as `media_browser` in its menu | The address has a user name and password in it (`https://user:word@…`), with which Home Assistant's page does not work. Enter it without them |
| The dashboard stays empty and its address has a port that is no number from 1 to 65535 or an IP address in an unusual form (`0x7f.1`) | Such an address names no server to the launcher: nothing is loaded from it, and Home Assistant cannot change the dashboard address. Enter the address in its usual form, with a port that exists |
| The dashboard shows an error | The launcher names it; a wrong address and a certificate Android does not trust are the usual reasons. For the latter install the certificate of your own authority in Android's settings (Security → Encryption & credentials → Install a certificate → CA certificate). An expired certificate and one for a different name are named as such |
| The dashboard says that Android's web view refuses the certificate | Usually the certificate of your own authority was put into Android's *system* store (`/system/etc/security/cacerts`, possible on rooted devices). The web view then takes it for a public authority, and those may not vouch for names that exist only at home, such as `homeassistant.internal`. Remove it from the system store, restart the device and install it as a user certificate instead. Many other apps do not accept user certificates |
| Voice assistant, weather or music alarms do not work | Settings → Connection → **Check access** tries the address and token of Home Assistant and names the problem |
| A server log shows a TLS connection from the tablet that failed with "certificate unknown" | The tablet refused that server's certificate. It makes up to three kinds of connection: to the broker, to the dashboard and to Home Assistant (address and token). The certificate accepted for the broker counts for the broker only; the other two need the authority's certificate in Android. Until you accept the broker's certificate, its log shows this as well. Other apps on the tablet connect on their own |
| Home Assistant sends something and nothing happens | Listen to [`command/error`](homeassistant.md#topics) while you try it |
| Nothing Home Assistant sends has any effect on a newly installed tablet, and its entities show an error about `kiolauncher.jinja` | The tablet accepts only signed commands, and Home Assistant does not have its key yet: put the file from Settings → Connection → "Signed commands" into Home Assistant, see [signed commands](homeassistant.md#signed-commands). Or switch "Only accept signed commands" off |
| Settings changed in Home Assistant do not arrive, `config/error` or `command/error` says remote settings are off | "Allow Home Assistant to change settings" is off, as it is by default: switch it on under Settings → Connection |
| `command/error` says `not signed` or `signature does not fit`, or "Check signature" ends with another key | "Only accept signed commands" is on and Home Assistant does not sign with this tablet's key. Put the tablet's current file, or its line, into `config/custom_templates/kiolauncher.jinja`, run `homeassistant.reload_custom_templates` and press **Check signature**; your own `mqtt.publish` automations have to use `kio_sign`. See [signed commands](homeassistant.md#signed-commands). The switch can always be switched off at the tablet |
| "Check signature" in Home Assistant shows an error, or the tablet goes on saying "Not checked yet" | The file is not in `config/custom_templates`, or the templates were not reloaded, so Home Assistant sent nothing |
| "The clocks of the tablet and Home Assistant are … seconds apart", or `signed … s ago` | A signed command counts for a minute. Set the time on both; a tablet without network time drifts |
| The display's light in Home Assistant does nothing after "Only accept signed commands" was switched | Home Assistant still has the other kind of light. Restart Home Assistant, or switch the switch off and on again while the tablet is connected |
| "Not connected: without encryption (TLS) …", or "Not used: this address is not encrypted" | The server is to be reached without encryption and nobody has allowed that. Use TLS and `https`, or switch on "Allow unencrypted connections" under Settings → Connection |
| "Connection refused" at the broker | Nothing answers at that address and port, so user and password were not even sent. Is it the broker's address? Does the broker offer TLS on that port (often 8883; 1883 is without)? Does a firewall between the networks let the tablet through? |
| No music can be chosen for an alarm | The tablet's player is not entered: Settings → Voice and sound → "Music player of this tablet in Home Assistant", or the entity "Music player entity" in Home Assistant |
| A music alarm rings the tone instead | Is Squeezelite running and known to Music Assistant? Are the token and the player entity set? |
| The assistant does not hear | Microphone permission; address, token and pipeline under Voice assistant. The address must be the one Home Assistant answers at: the assistant does not follow a redirect (from `http` to `https`, or to another port), though the dashboard does. While an alarm rings or the panel speaks, the wake word is not listened for |
| The assistant shows its answer but does not speak it | Does the pipeline have a voice? If it has: the sound is fetched from Home Assistant or from an `https` address it names. An `http` address is fetched only while Home Assistant itself is entered with `http` and unencrypted connections are allowed |
| The wake word does nothing | Does the **Assistant** button work? If so: speak the word the English way and from closer by, try another one, and switch echo cancellation the other way round. With **In Home Assistant** the pipeline needs a wake word engine. While locked, the assistant must be allowed in the lock settings |
| "Telephone (SIP)" is missing in the settings | Is KioLauncher Phone installed, and from the same build or release as the launcher? |
| The telephone does not sign in | Has KioLauncher Phone been given microphone and network? With TLS, "io error" often means the certificate: the settings then usually say below the transport what is wrong with it |
| Nothing rings at the panel | Is "Intercom through Home Assistant" on, and "Only accept signed commands" as well? The settings say which is missing. Does the tablet's line stand in `kiolauncher.jinja`? The automation's trace in Home Assistant shows whether it ran |
| "Call" does not list the other panels | The list comes when the panel connects or Home Assistant starts. Is every panel entered in the automation, with the topic from its settings? |
| A panel is called and the card says "No connection" | It rings nowhere or the two do not reach each other: is the other panel online, and does the network let devices talk to each other? Guest networks often do not |
| The door is heard but does not hear | Home Assistant 2026.11 with "Two-way audio" on under Settings → System → Labs, and a camera that takes sound, are needed. Is another panel speaking with it? |
| A door button does nothing | It counts for 15 seconds only: do the clocks of tablet and Home Assistant agree? |
| The wrong language | The launcher follows the system language, or the per-app language on Android 13 and later |

### Reporting a problem

If the table does not help, [open an issue](https://github.com/OneAndOnlyBaka/KioLauncher/issues/new/choose) and
name the device, its Android version and the launcher's version (Settings → Device). Issues are public: leave out passwords, tokens, door codes
and addresses, and look through screenshots first. Security problems are
[reported privately](security.md#reporting-a-problem).
