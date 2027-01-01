# Network and firewall

In an ordinary home network there is nothing to do here. This page is for tablets that stand in a network of their own (a
VLAN), for instance with the other smart-home devices, while Home Assistant stands elsewhere.

## Which connections there are

What a firewall between the two has to let through. Answers to a connection always have to come back.

| From | To | Port | For | When |
|---|---|---|---|---|
| Home Assistant | Tablet | TCP 8765 | The assistant of the [integration](https://github.com/OneAndOnlyBaka/ha-KioLauncher) | Only while a tablet is set up |
| Your computer | Tablet | TCP 8765 | The [setup page](user-guide.md#setup-by-browser) in a browser | Only while it is switched on at the tablet |
| Tablet | MQTT broker | TCP 8883 (1883 without encryption, as an exception) | Everything Home Assistant tells the tablet and hears from it | Always |
| Tablet | Home Assistant | TCP 8123; 80 with a Home Assistant OS set up since 2026.8; 443 behind a proxy. It is the port in the address you open in the browser | Dashboard, voice, pictures, announcements, photos | Always |
| Tablet | Home Assistant | TCP and UDP 18555 | Live cameras without delay, conversations with a door in Home Assistant | While they are on |
| Tablet | Tablet | UDP, ports that change | Conversations between tablets | During a conversation |
| Tablet | Camera at a door | what its address says, mostly TCP 554, 80 or 443 | The picture when the door calls by telephone | During the call |
| Tablet | Telephone system | TCP 5061 (TLS), or UDP/TCP 5060, and the ports for sound (RTP, UDP) your telephone system names | Telephone | Always, sound during a call |
| Telephone system | Tablet | UDP, ports that change | Sound, and with UDP incoming calls | During a call |
| Tablet | Music Assistant | TCP 3483 and 8098 | Music with Squeezelite | While that app runs |
| Tablet | DNS server | UDP and TCP 53 | Names | Always |
| Tablet | Time server | UDP 123 | The time. If a clock is more than a minute wrong, signed commands are refused | Always |

- The tablet calls Home Assistant and the broker, never the other way round, except while it is set up.
- The port of the setup page is always 8765. If another app on the tablet uses it, the tablet says so.
- **Finding the tablet by itself** (mDNS, UDP 5353) stays within one network. Across networks type in the address the tablet
  shows; nothing else is lost.
- **The names `homeassistant.local` and `core-mosquitto`** do not work across networks, the second one not even outside the
  computer Home Assistant runs on. Give Home Assistant, the broker and the tablets fixed addresses, or use a name your DNS
  server knows.
- **Music:** Squeezelite looks for its server within its own network only. Enter the address of Music Assistant in that app.

### How this was found out

The connections to the broker, to the setup page and to Music Assistant were seen in use in a test installation in one network, and the
ports of Home Assistant are those its container opens there. The telephone was tried with a telephone system on another port. The whole table has **not** been tried with tablets in a network that is really separated. If you
find something missing, please [say so](https://github.com/OneAndOnlyBaka/KioLauncher/issues).

## Home Assistant in a container

- Publish TCP 8123 and TCP and UDP 18555, or use the network of the host.
- Tablets are found by themselves only with the network of the host (`network_mode: host`). Otherwise type in the address.
- Publish the port of the broker, 8883 (1883 while it is not encrypted).
- If the live picture of a camera comes late or a door stays silent, Home Assistant probably offers an address that exists only
  among the containers. The network of the host solves that, or the address of the computer under `candidates` in
  [go2rtc](https://github.com/AlexxIT/go2rtc#module-webrtc).

## Example: UniFi

Tablets in the network **IoT**, Home Assistant and the broker in the network **Server**, and nothing else may get from IoT to Server.
This describes the zone-based firewall of UniFi Network 9 and later. In some versions the menus have other names.

First:

1. Put both networks into zones of their own, such as `IoT` and `Server`, under **Settings → Policy Engine → Zones**.
2. Give Home Assistant, the broker and the tablets a fixed IP address.
3. Under **Settings → Policy Engine → Objects** (or **Profiles**, as an IP group) make a list `Tablets` with their addresses.

Then create these policies, in this order, under **Settings → Policy Engine → Policy Table**:

| No. | Name | Source | Destination | Port | Action |
|---|---|---|---|---|---|
| 1 | Tablets to broker | IoT, `Tablets` | Server, `<address of the broker>` | TCP 8883 (1883 while it is not encrypted) | Allow |
| 2 | Tablets to Home Assistant | IoT, `Tablets` | Server, `<address of Home Assistant>` | TCP 8123 (or 80, see above) | Allow |
| 3 | Tablets to live pictures | IoT, `Tablets` | Server, `<address of Home Assistant>` | TCP and UDP 18555 | Allow |
| 4 | Assistant to tablets | Server, `<address of Home Assistant>` | IoT, `Tablets` | TCP 8765 | Allow; pause it after setting up |
| 5 | Telephone, door camera, music | IoT, `Tablets` | the device | see the table above | Allow, only what you use |
| 6 | IoT to the rest | IoT | Server | any | Block, connection state **New** and **Invalid** only |

- Switch on **Auto Allow Return Traffic** for 1 to 5. Without it the answers do not come back.
- The block has to stand **below** the others: the first policy that fits decides.
- If there is a block between the zones already, you only need 1 to 5 above it.
- The tablets need a DNS server and a time server. Usually the gateway answers for names; allow UDP 123 to the internet or to your
  own time server.
- **Conversations between tablets:** in the same network they need no policy, but **Client Device Isolation** of the Wi-Fi has to be
  off. In different networks allow UDP between the tablets as well.
- **Finding tablets by themselves**, if you want it: set the **mDNS proxy** to include both networks. Without it, type in the address.
- In the older interface, without zones, the same rules stand under **Firewall & Security → LAN In**, in the same order. A rule for
  *established and related* connections at the top stands in for the return traffic.

This example was written from the documentation and guides of others, and **not tried on a UniFi system**.

## When something does not get through

| What happens | Probably blocked |
|---|---|
| The assistant does not reach the tablet | Home Assistant → tablet, TCP 8765. Is the page still on? It goes off after ten minutes |
| "Connection refused" or no answer from the broker | Tablet → broker, TCP 8883 (or 1883) |
| The dashboard stays empty, the assistant is silent | Tablet → Home Assistant, TCP 8123 (or 80, see above) |
| Cameras come seconds late, "No sound from here" at a door | Tablet → Home Assistant, TCP and UDP 18555 |
| A call between tablets is connected, but nobody hears anything | UDP between the tablets, or Client Device Isolation |
| A telephone call is connected, but silent | The ports for sound of the telephone system, in both directions |
| "clocks differ" | Tablet → time server, UDP 123 |
| The name of Home Assistant is not found | Tablet → DNS server, or a name ending in `.local` |
