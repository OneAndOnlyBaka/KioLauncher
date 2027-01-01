# Privacy

What KioLauncher learns about the people around the tablet, where that goes, and what is a problem
today. It comes from reading the code and looking at a tablet; it is no legal advice and no
independent audit. How data is protected against attackers is in
[known security problems](security.md).

**In short:** the launcher has no account, no advertising, no analytics and no crash reports, and
the project receives nothing. It talks to the servers you enter: your MQTT broker, Home Assistant
and your telephone system. But a panel on the wall says a lot about daily life at home, and that ends
up in Home Assistant, where everybody with access can look at it.

## What is a problem

### The panel reports what people at home do

"Last touch", "Motion", "Page shown", "Dashboard view", "Foreground app", "Audio playing", alarm
times, the sleep timer and callers together show who is up when and what they are doing. All but "Motion" are
reported without being asked for once MQTT is set up. Home Assistant records the history, by
default for ten days.

**What to do:** tell the people who live with the panel. Switch off what you do not need under
Settings → Device → "Sensors for Home Assistant"; its values then stay on the tablet. Some things
go on being sent: the dashboard view, the list of alarms, and an event with the name when a timer or alarm
starts or ends, or when an alarm goes unanswered for three minutes, which suggests that somebody sleeps on or nobody is home.
With the events comes whether somebody answered an alarm, and with the list when each alarm was last changed and when the last 50 were deleted;
for an announcement with an `id` the tablet reports whether it was heard. Exclude those from Home Assistant's `recorder` if you do not want a history. If you
enter a vacation, its first and last day are in the list of alarms on the broker, which tells whoever
has a broker login when probably nobody is home; switching off the sensor "Alarms paused until" does
not take them out of that list, and "Next alarm" can hint at the end of it. The
list of sensors is a remote setting: whoever has a broker login can switch a sensor on again, unless
the remote settings are off.

### The microphone and the camera can be switched on from afar

The wake word keeps the microphone on, and motion detection the front camera. Normally the tablet
listens for the word itself, keeps the last seconds in memory only and sends nothing before the word
was heard. With the wake word set to "In Home Assistant" it streams the microphone there all the
time; that can be chosen at the tablet or on the setup page only. A word heard by mistake sends what is said after it. Both are off by default, but both are remote settings: once Android's permission
has been given, Home Assistant, or anybody with a broker login, can switch them on. The launcher
itself shows no sign of it while it waits for the wake word. Android has a microphone and camera
indicator; whether it can be seen while the launcher hides the status bar has not been checked.

Sound goes only to the Home Assistant address entered at the tablet or on the setup page. Camera pictures are compared in
memory and neither stored nor sent.

**What to do:** do not give the permission if you do not use the function, or switch the remote
settings off.

### The intercom tells who speaks with whom

With the [intercom](homeassistant.md#intercom) on, the broker and Home Assistant learn which panel called which, when somebody answered and how long it
took, at which door it rang, and which button was pressed at which panel, for instance that the door was opened there; Home Assistant keeps all that in its history. The sound between panels goes from tablet to tablet, encrypted; Home Assistant does not hear it. The sound of
a door goes through Home Assistant or straight to its camera, as Home Assistant sets it up. Neither is recorded by the launcher. Somebody in a joint conversation can listen without saying so,
but everybody who takes part is named on the card.

**What to do:** exclude the intercom's sensor and event entity from the `recorder` if you want no history.

### Everybody in front of the panel can read along

Also while locked, the panel shows messages from Home Assistant, callers, running timers, the lines and items Home Assistant puts on the clock, such as your appointments if you chose calendars in the integration, and, if
chosen, the read-only dashboard or the photos of the clock style "Photos", with the town and day they were taken and the file name of one that cannot be read. If the dashboard was open when the panel locked, that view stays
readable. It shows the pictures and cameras Home Assistant sends with a message too, and during a call the camera at the door. Of other apps it shows only how many notifications wait, never
from whom or what about.

**What to do:** send nothing private as a message or to the clock, and no camera whose picture is not for everybody in the room. "Show running timers while locked" and
"Show other apps' notifications" can be switched off; choose the clock instead of the dashboard for the locked panel, choose photos that everybody may see, switch "Write place and date on the photos" off if these are nobody's business, and
switch on "Go to the start page when locking" so that the view last open does not stay in sight.

### Data stays behind when the tablet goes

Uninstalling deletes everything on the tablet, but not the retained messages on the broker (settings,
alarms, last states) nor the history in Home Assistant. The same goes for the old broker when you
enter another one.

**What to do:** delete the device in Home Assistant and clear its topics, for example with
`mosquitto_sub -h <broker> -t 'kiolauncher/<id>/#' --retained-only --remove-retained -W 5`.

### An old backup file can be read by whoever has it

Backups are locked with a password you choose. Files made by version 0.1.0 and before are not. They hold no
passwords, unless one was written into an address, but the addresses of your servers, user names, phone numbers, door codes, alarms and vacations.
They may lie in the cloud storage of an app Android's file picker offered, or in the download folder of the
computer or phone that opened the page of "Setup by browser".

**What to do:** make a new backup and delete the old files.

## Where data goes

| To | What | When |
|---|---|---|
| MQTT broker, and from there Home Assistant | Sensor values and states, settings without secrets (including dashboard addresses, with a user name and password if one was written into them, numbers to call and the door codes), alarms, names of the radio stations and playlists in Music Assistant (as choices for an alarm), timers, callers, answers to messages, what happens at the intercom | Once a broker is entered |
| Home Assistant | Speech for the assistant, sentences to be spoken, requests for weather, music, the photos of a chosen album, and the pictures and cameras named in a message | When the function is used; the list of stations and playlists also at the start and every six hours, while Home Assistant may change settings; speech after the wake word, or all the time if Home Assistant listens for it |
| Other panels | With the intercom: the sound of a conversation, straight from tablet to tablet; before that, by way of the broker, the addresses of the tablet in your network | During a conversation |
| Home Assistant, and the camera of a door | With the intercom: the sound from the panel's microphone. If a relay (TURN) is set up in Home Assistant, it may go through that | While somebody speaks with a door |
| Telephone system | Calls and their sound, no video | With the telephone set up |
| The camera at the door | Requests for its picture, with its user name and password if it asks | During calls with the door intercom, and when you check the picture in the settings |
| The place you choose for a backup | Settings, tiles and alarms, locked with a password; without passwords (except one written into an address), token, pattern, pictures and the choice of the photos | When you save a backup |
| The place you choose for the file `kiolauncher.jinja`, and Home Assistant once it is there | The key for [signed commands](homeassistant.md#signed-commands) and the beginning of the tablet's topics | When you save the file at the tablet or download it from the setup page |
| The browser signed in to the setup page | All settings, numbers to call and door codes included, never stored passwords; the key for signed commands, as one line on the page and in the file if it is downloaded; the names of uploaded photos and of the folders among the media of Home Assistant; the backup if it is downloaded | While the page is on |
| A program that has paired with the setup page, such as the integration in Home Assistant | The same as the browser, except the names of photos and folders; and model, Android version, language and the state of the connections | While the page is on, for half an hour at most |
| Every device in your network | That a tablet with KioLauncher is there, and its id (mDNS) | While the setup page is on |
| Any address named in a message, background or announcement | A request that reveals the network's address | When Home Assistant sends such an address |

What the KioLauncher integration itself keeps in Home Assistant, and that it asks GitHub for a new version of the launcher unless you
switch that off, is in [its own notes on security and privacy](https://github.com/OneAndOnlyBaka/ha-KioLauncher/blob/main/docs/security.md).

**Beyond your network** data goes where these servers send it. If the assistant in Home Assistant
uses a cloud service for speech, that service gets the recordings; the panel does not say so. The
dashboard may load pictures or maps from the internet, as in any browser.

The dashboard runs in the tablet's own WebView. Where that is Google's, it may send Google usage
data and check addresses; the launcher does not opt out of this. The test tablet has the WebView
of the Android open source project.

On that tablet, a look at the open connections of both apps showed addresses in the home network
only. That was one moment, not a recording of all traffic.

## What stays on the tablet

Settings, alarms, timers, unanswered messages, items on the clock until their time is over, the names of the panels the intercom can call, the background picture, uploaded photos, up to 500 photos of an album in Home Assistant, which photos were chosen and which was shown last, the list of radio stations
and playlists (their names also go to the broker, see above), and the dashboard's login and cache. All of it is private
to the apps, passwords, the token and the key for signed commands are encrypted in addition (of the pattern and the password for a forgotten pattern only hashes are kept), and Android backups are off. Of signed commands the tablet keeps only the time of the last one it took. Messages
are deleted once answered, closed or timed out.

The phone app keeps neither calls nor the account. Versions before 26 December 2026 kept a list of
calls; updating deletes it. Both apps note in Android's own log when a call rings, is answered and ends, without number
or name. Android overwrites that log as it fills; reading it takes a computer connected by ADB, or a bug report.

The launcher does not ask for location, contacts or for access to all files. For the clock style "Photos" you can give it one folder to read
in Android's file picker. The launcher sends no photos anywhere, and their names only to the browser signed in to the setup page, never over MQTT. A folder that
another app offers from the internet would be loaded by that app.

Photos in an **album of Home Assistant** can be seen there by everybody who may use it. The tablet keeps scaled-down copies. One you delete
there disappears from the tablet the next time it reads the album, which it does while the clock is in sight. If the whole album is
deleted or the token withdrawn, the tablet cannot tell that from a lost connection and goes on showing its copies, until you choose
"Remove" or other photos. **Uploaded** photos are on the tablet only, until you delete them there or on the setup page.

The copies kept of album and uploaded photos hold the day of the shot and the place to about a kilometre, if the camera noted them, also while
these are not shown; the exact place, the time and everything else the camera noted are left out. The name of the place comes
from a list inside the launcher. No map service is asked, and place and date are not sent over MQTT.

Notification access and the
accessibility service are optional; what they are used for is in the
[software architecture](architecture.md#protections).
