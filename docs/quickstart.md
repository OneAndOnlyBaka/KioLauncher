# Quickstart

From a tablet in its box to a panel that Home Assistant can switch, dim and send messages to.
Allow about fifteen minutes. Everything here is explained at length in the
[user guide](user-guide.md).

![Home screen with tiles](img/home.png)

## What you need

- A tablet with Android 11 or newer. Google services are not needed.
- Home Assistant with the **MQTT integration** and a broker (for example the app "Mosquitto broker").
- Access to the users of the broker: the tablet gets a login of its own.
- Optional, but it saves typing: a computer with `adb`.

## 1. Get the app

Download `KioLauncher-v….apk` from the [Releases](https://github.com/OneAndOnlyBaka/KioLauncher/releases) page.
`KioLauncher-Phone-v….apk` is the optional telephone; take both from the same release.

### With Obtainium

[Obtainium](https://github.com/ImranR98/Obtainium) installs apps straight from their release page and tells you
about updates. Installing both apps this way has been tried on one tablet (Android 17), the launcher alone also on a
device with Android 11, and an update of both apps on two tablets.

1. Install Obtainium on the tablet, from its GitHub page or from F-Droid.
2. Open this page on the tablet and touch [Add the launcher to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.oneandonlybaka.kiolauncher%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FOneAndOnlyBaka%2FKioLauncher%22%2C%22author%22%3A%22OneAndOnlyBaka%22%2C%22name%22%3A%22KioLauncher%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22KioLauncher-v%5C%22%2C%5C%22allowedSigningCertHashes%5C%22%3A%5C%22A67DF63BB00EB67E43684E0828CE52F4A6A9B42F383500CB62A7C8DA31C041DD%5C%22%7D%22%7D). Obtainium asks whether to import the app: touch **Continue**.
3. Open the new entry and touch **Install**. The first time, Android asks whether Obtainium may install apps: allow it, go back, and
   confirm the installation. Stay in Obtainium until Android has asked; if the question gets lost behind another app, the
   installation waits for ever. Then stop Obtainium in Android's app settings, open it again and touch **Install** once more.
   Then go on with "Without a computer" below.
4. Only if you want the telephone: do the same with [Add the phone app to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.oneandonlybaka.kiolauncher.phone%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FOneAndOnlyBaka%2FKioLauncher%22%2C%22author%22%3A%22OneAndOnlyBaka%22%2C%22name%22%3A%22KioLauncher%20Phone%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22KioLauncher-Phone%5C%22%2C%5C%22allowedSigningCertHashes%5C%22%3A%5C%22A67DF63BB00EB67E43684E0828CE52F4A6A9B42F383500CB62A7C8DA31C041DD%5C%22%7D%22%7D).

The links lead over a page of the
Obtainium project, which has statistics and advertising of its own. To do without them, add the app by hand:

1. Touch **Add app** and enter `https://github.com/OneAndOnlyBaka/KioLauncher` as the app source URL.
2. A release holds two apps. Scroll down to **Filter links by regex** and enter `KioLauncher-v` for the launcher or
   `KioLauncher-Phone` for the phone app.
3. Scroll up again and touch the plus sign beside the address. Obtainium downloads the app once to recognise it, which takes a moment.

**Updates.** Obtainium tells you when there is one. Or touch **Look for updates** under Settings → Device in the launcher, which is there
while Obtainium is installed and opens the launcher's page in it. Then touch **Update** and confirm. Once Obtainium has installed an update of the app, Android may
not ask again: on a tablet with Android 17 the touch on **Update** was enough from then on. Stay in Obtainium until the download is through;
in the background Android soon halts it, and it goes on when you come back. Obtainium can update many apps
by itself in the background, but hardly this one: on Android 11 it needs a touch for every app, and on Android 14 and later Obtainium
1.7.6 waits until an app is not in use, which a launcher nearly always is. That is what its source says; it has not been tried.

If **Update** does nothing and says nothing, pull Obtainium's list down to refresh it. It may still offer a build to try out that is
gone: each new one takes the place of the one before.

The links above tell Obtainium which key the apps are signed with, so that it refuses a file signed with another one, at the first installation
too. Tried with Obtainium 1.7.5 on one tablet: with a wrong fingerprint it refused the update, with the right one it went on to Android's question.
If you added the apps by hand or with an older link, open the link again and confirm, which replaces what you set for the app there, or enter the
[fingerprint](#is-it-the-real-one) in Obtainium under **Expected signing certificate hashes**.

Update both apps together: the launcher works only with a phone app signed with the same key. An app you built
yourself has another key than the release, so Android refuses the update. Save a
[backup](user-guide.md#backup-and-moving-to-another-tablet), uninstall your build, and set the permissions and passwords anew.

#### Builds to try out

Between releases there can be builds to try a change before it is released: **feature builds** (`v0.3.0-feature.1`)
with something new, and **bug builds** (`v0.2.4-bug.1`) with a fix. GitHub lists them as pre-releases. They are signed
with the same key as the releases, so they install over a release and the next release installs over them, and they
are tried less than a release.

- **Releases only**, which is what the links above set up: nothing to do. "Include prereleases" is off, and
  Obtainium does not see the builds at all.
- **Every build:** open the app in Obtainium, touch the pencil (the gear opens Android's page
  about the app), switch on **Include prereleases** and go back with the arrow, which saves it. Leave "Fallback to older releases" on. Obtainium then offers whatever was published last, build or release.
  New: [launcher with every build](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.oneandonlybaka.kiolauncher%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FOneAndOnlyBaka%2FKioLauncher%22%2C%22author%22%3A%22OneAndOnlyBaka%22%2C%22name%22%3A%22KioLauncher%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22KioLauncher-v%5C%22%2C%5C%22allowedSigningCertHashes%5C%22%3A%5C%22A67DF63BB00EB67E43684E0828CE52F4A6A9B42F383500CB62A7C8DA31C041DD%5C%22%2C%5C%22includePrereleases%5C%22%3Atrue%7D%22%7D),
  [phone app with every build](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.oneandonlybaka.kiolauncher.phone%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FOneAndOnlyBaka%2FKioLauncher%22%2C%22author%22%3A%22OneAndOnlyBaka%22%2C%22name%22%3A%22KioLauncher%20Phone%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22KioLauncher-Phone%5C%22%2C%5C%22allowedSigningCertHashes%5C%22%3A%5C%22A67DF63BB00EB67E43684E0828CE52F4A6A9B42F383500CB62A7C8DA31C041DD%5C%22%2C%5C%22includePrereleases%5C%22%3Atrue%7D%22%7D).
- **Bug builds, but no feature builds:** switch on **Include prereleases** and enter
  `^KioLauncher v\d+\.\d+\.\d+(-bug\.\d+)?$` under **Filter release titles by regex**. The expression lets
  the releases and the bug builds through; with `feature` in place of `bug` it is the other way round.
  New: [launcher with bug builds](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.oneandonlybaka.kiolauncher%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FOneAndOnlyBaka%2FKioLauncher%22%2C%22author%22%3A%22OneAndOnlyBaka%22%2C%22name%22%3A%22KioLauncher%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22KioLauncher-v%5C%22%2C%5C%22allowedSigningCertHashes%5C%22%3A%5C%22A67DF63BB00EB67E43684E0828CE52F4A6A9B42F383500CB62A7C8DA31C041DD%5C%22%2C%5C%22includePrereleases%5C%22%3Atrue%2C%5C%22filterReleaseTitlesByRegEx%5C%22%3A%5C%22%5EKioLauncher%20v%5C%5C%5C%5Cd%2B%5C%5C%5C%5C.%5C%5C%5C%5Cd%2B%5C%5C%5C%5C.%5C%5C%5C%5Cd%2B%28-bug%5C%5C%5C%5C.%5C%5C%5C%5Cd%2B%29%3F%24%5C%22%7D%22%7D),
  [phone app with bug builds](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.oneandonlybaka.kiolauncher.phone%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FOneAndOnlyBaka%2FKioLauncher%22%2C%22author%22%3A%22OneAndOnlyBaka%22%2C%22name%22%3A%22KioLauncher%20Phone%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22KioLauncher-Phone%5C%22%2C%5C%22allowedSigningCertHashes%5C%22%3A%5C%22A67DF63BB00EB67E43684E0828CE52F4A6A9B42F383500CB62A7C8DA31C041DD%5C%22%2C%5C%22includePrereleases%5C%22%3Atrue%2C%5C%22filterReleaseTitlesByRegEx%5C%22%3A%5C%22%5EKioLauncher%20v%5C%5C%5C%5Cd%2B%5C%5C%5C%5C.%5C%5C%5C%5Cd%2B%5C%5C%5C%5C.%5C%5C%5C%5Cd%2B%28-bug%5C%5C%5C%5C.%5C%5C%5C%5Cd%2B%29%3F%24%5C%22%7D%22%7D).

Set the launcher and the phone app the same way, and update both together.

Obtainium goes by what was published last, not by the higher number: after a release, a build of the version before
it is not offered. Going back to an older version is not possible without uninstalling, which Android demands: save a
[backup](user-guide.md#backup-and-moving-to-another-tablet) first.

This has been tried on one tablet with Obtainium 1.7.5, with links that did not name the key yet: the launcher's links for releases, every build and bug builds each offered the right version,
and the links for bug builds updated both apps from one build to the next. The expression with
`feature`, entered by hand, updated both apps on another tablet from one feature build to the next, and settings,
permissions and the telephone's account were kept. On a third occasion both apps went from 0.3.0 to 0.4.0-feature.2 on one tablet, with entries that
did not name the key: the launcher was connected again about two seconds later, with its settings. Without the accessibility service, tried there by
installing the same build once more, it was connected again after about three seconds. Where it had been in front it came back there by itself, and where Obtainium was in front that stayed, with the launcher behind it. The phone app's other links have not been tried.

#### Is it the real one?

Releases and builds are signed with one key. Its certificate has the SHA-256 fingerprint

    A6:7D:F6:3B:B0:0E:B6:7E:43:68:4E:08:28:CE:52:F4:A6:A9:B4:2F:38:35:00:CB:62:A7:C8:DA:31:C0:41:DD

which `apksigner verify --print-certs KioLauncher-v….apk` shows for a downloaded file. Android itself refuses an
update that is signed with another key.

### Building it yourself

On a computer with JDK 21 and the Android SDK:

```sh
git clone https://github.com/OneAndOnlyBaka/KioLauncher.git
cd KioLauncher
./gradlew assembleDebug
```

The APK is then at `app/build/outputs/apk/debug/app-debug.apk`.

## 2. Install it and give it its rights

Pick one of the two ways.

**With a computer (ADB).** Switch on USB debugging on the tablet, connect it, and run the script
from this repository with the APK you downloaded or built:

```sh
scripts/provision.sh KioLauncher-v….apk
```

This installs the launcher, makes it the home app and grants the permissions for brightness,
overlays, notifications and the home network. Then switch on the launcher's accessibility service
on the tablet: Android settings → Accessibility → KioLauncher.

**Without a computer.** Copy the APK to the tablet and install it. Then:

1. Press the home button and choose **KioLauncher** as the home app, "Always".
2. Android settings → Accessibility → **KioLauncher** → on.
3. Open the launcher's settings (the gear in the head line, top right) → **Device**. It lists what is
   still missing and takes you to each Android page: "Modify system settings" and "Display over
   other apps".
4. Android settings → Security → Screen lock → **None**, so the tablet wakes straight into the
   launcher.

What the accessibility service is used for, and what it cannot do, is described in the
[software architecture](architecture.md#protections).

## 3. Connect it to Home Assistant

### With the integration (recommended)

The [KioLauncher integration](https://github.com/OneAndOnlyBaka/ha-KioLauncher) does the typing for you. It needs Home Assistant 2026.11 or newer and KioLauncher 0.4.0 or newer.

1. **In Home Assistant**, [add the integration from the Marketplace](https://my.home-assistant.io/redirect/marketplace_repository/?owner=OneAndOnlyBaka&repository=ha-KioLauncher&category=integration), install it and start Home Assistant again.
2. **At the tablet**, touch **Connect with Home Assistant**. It is on the first screen, later under **Settings → Connection**.
   The tablet shows an address and a code of twelve characters. On Android 17 and later it asks once whether the launcher may reach devices in the local
   network: allow it, without it every connection times out.
3. **In Home Assistant**, open **Settings → Devices & services**. In the same network the tablet is usually waiting there already; otherwise, and with Home Assistant in
   a container without the network of the host, choose
   **Add integration → KioLauncher** and type in the address. Enter the code and follow the questions.

The assistant enters the broker and the addresses at the tablet, gives it a user of its own, sets up encryption and signed commands, tries
everything and switches the setup page off again. If your broker does not encrypt yet, it makes the certificate and shows you the
lines to add; once the code is entered, there is half an hour for that. From the second tablet on, most of it is filled in already.

If a firewall stands between the tablet and Home Assistant, see [Network and firewall](network.md).

After that go on with [the next step](#4-try-it).

### By hand, over MQTT only

Open **Settings** → **Connection** and enter the broker's address, port, user name and password.
There is no Save button: what you enter is taken over by itself.

The connection is encrypted unless you decide otherwise. If your broker does not offer TLS, switch "Encrypted connection (TLS)" off, which also
changes the port from 8883 to 1883, and switch on **Allow unencrypted connections** further down. The same switch is needed
if the address of Home Assistant or of the dashboard begins with `http://`. Passwords and the access token can then be read by anybody in
your network, so set up encryption when you can: see [Securing the connection](homeassistant.md#securing-the-connection).

**Home Assistant cannot command the tablet yet.** The tablet shows up there and reports its states, but it carries
out only [signed commands](homeassistant.md#signed-commands), so that a login at the broker alone is not enough to
control it. Press **Save file for Home Assistant** under Settings → Connection → "Signed commands" (or download the
file on the setup page), put it into Home Assistant as `config/custom_templates/kiolauncher.jinja`, run the action
`homeassistant.reload_custom_templates` and press **Check signature** on the tablet's device page. That takes a few
minutes; [the steps in detail](homeassistant.md#signed-commands). If you would rather do without, switch "Only accept
signed commands" off at the tablet: whoever may publish at your broker can then control the tablet.

Home Assistant also changes no settings and creates or changes no alarms of the tablet until you switch on "Allow Home
Assistant to change settings" in the same place; switching an alarm on or off, snoozing and dismissing work without.

Typing on a tablet is tedious, so there is a second way: **Settings → Connection → Setup by browser** shows an
address and a six-digit code. Open the address on your computer, exactly as shown and with `https://`. The browser warns, because the tablet made its
certificate itself: compare the fingerprint with the one on the tablet and continue. Enter the code and
fill in **Connection** there; the other settings have pages of their own. Switch the page off when you are done.

On Android 17 and later the launcher asks once for permission to reach devices in the local
network. Allow it; without it every connection times out.

The settings show "Connected." below the fields once the broker has accepted the tablet. Then
look in Home Assistant under **Settings → Devices & services → MQTT**: the tablet is there as a
device, named after its model.

## 4. Try it

In Home Assistant, open the tablet's device page.

- Switch the **Display** light off and on, and change its brightness.
- Send a message with answer buttons. **With the integration**, under **Developer tools → Actions**, choose
  **KioLauncher: Send message**, the tablet, a text and two buttons, and press **Perform action**.
- **Without the integration**, choose `mqtt.publish` there
  and enter (replace `abcd1234`, both times, with the tablet's id, which is part of every topic of the device):

  ```yaml
  topic: kiolauncher/abcd1234/notify
  payload: >-
    {% from 'kiolauncher.jinja' import kio_sign %}
    {{ kio_sign('kiolauncher/abcd1234/notify',
                {"id": "door", "title": "Front door", "message": "Somebody rang the bell.",
                 "actions": [{"id": "open", "label": "Open"}, {"id": "ignore", "label": "Ignore"}],
                 "wake": true}) }}
  ```

  `kio_sign` comes from the file of step 3 and signs the message; without it the tablet refuses. Only if you switched
  "Only accept signed commands" off, the part in braces from `{"id"` to `true}` is enough as the payload.

  ![Message card with two answers](img/message.png)

  With the integration, an automation uses the trigger **KioLauncher: Message answered**. Without it, touching an answer publishes it on `kiolauncher/abcd1234/notify/response` and triggers the
  tablet's event entity; an automation can react to either.

## 5. Make it yours

- **Tiles:** touch the pencil in the head line (or hold a tile) to add, remove and move tiles.
- **Dashboard:** Settings → Home screen → the address of a Home Assistant dashboard. It becomes a
  page beside the tiles; in **Wall display** mode it is the start page.
- **Clock:** Settings → Rest screen and clock → choose a style and after how long it appears.

## Where next

- [User guide](user-guide.md): every function, with pictures.
- [Home Assistant guide](homeassistant.md): all entities and topics, example automations.
- [Known security problems](security.md): read them before the tablet goes on a
  network you share with others.

## If it does not work

| What you see | Likely reason |
|---|---|
| "Not connected: …" in the settings | Wrong address or port; broker user not allowed; on Android 17 the local-network permission was refused |
| The tablet does not appear in Home Assistant | MQTT discovery is off in Home Assistant's MQTT integration, or the broker user may not write [the topics the launcher uses](homeassistant.md#topics) |
| The display does not switch off from Home Assistant | The accessibility service is off (some systems switch it off after an app update) |
| Android's lock screen appears after waking | The system's screen lock is not set to "None" |
| Brightness does not change | "Modify system settings" has not been allowed |
