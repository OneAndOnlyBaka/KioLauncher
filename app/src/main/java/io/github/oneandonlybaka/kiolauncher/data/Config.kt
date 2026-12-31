// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.data

import io.github.oneandonlybaka.kiolauncher.assist.wake.WakeWord
import io.github.oneandonlybaka.kiolauncher.sip.DoorStation

/** Which page is the start page. */
enum class Mode(val id: String) {
    /** Wall display: the dashboard comes first, tiles are one swipe away. */
    Wall("wall"),

    /** Desk display: the tiles come first, the dashboard is one swipe away. */
    Desk("desk");

    companion object {
        fun fromId(id: String?): Mode = entries.firstOrNull { it.id == id } ?: Desk
    }
}

/** What covers the launcher while it rests or is locked. */
enum class RestDisplay(val id: String) {
    Clock("clock"),

    /** A dashboard that updates live but takes no input. */
    Dashboard("dashboard"),
}

enum class ClockStyle(val id: String) {
    Digital("digital"),

    /** Seven-segment display like a bedside radio alarm clock. */
    Radio("radio"),
    Flip("flip"),
    Analog("analog"),

    /** The time above ridges of firs in the wind, with animals of the Black Forest passing. */
    Forest("forest"),

    /** A bedside alarm clock of the seventies: coloured case, black dial, white baton hands. */
    Seventies("seventies"),

    /** Prints from a folder of the tablet lying on a table, with a newspaper and a pocket watch. */
    Photos("photos"),

    /** Hours and minutes only, very dark. */
    Minimal("minimal"),
}

enum class ClockColor(val id: String, val rgb: Long) {
    White("white", 0xFFE8ECF2),
    Red("red", 0xFFFF3B30),
    Amber("amber", 0xFFFFB000),
    Green("green", 0xFF34E07A),
    Blue("blue", 0xFF4DA3FF),
}

/** The dark colour scheme of the launcher's own pages. */
enum class ColorTheme(val id: String) {
    Ocean("ocean"),
    Amber("amber"),
    Forest("forest"),
    Rose("rose"),
    Violet("violet"),
    Graphite("graphite"),
    Black("black"),
}

/** Snapshot of all non-secret settings. */
data class Config(
    /** Ordered package names shown as tiles on the home screen. */
    val tiles: List<String> = emptyList(),
    val mode: Mode = Mode.Desk,
    /** Normalised dashboard URL, or empty if none is set. */
    val dashboardUrl: String = "",
    /** Stable random id of this tablet; part of all MQTT topics. Generated on first start. */
    val deviceId: String = "",
    /** Name shown in Home Assistant. */
    val deviceName: String = "",
    /** Broker host; MQTT is off while this is empty. */
    val mqttHost: String = "",
    val mqttPort: Int = DEFAULT_MQTT_PORT,
    val mqttTls: Boolean = true,
    /**
     * Whether the broker, Home Assistant and the dashboard may be reached without encryption, see [Plaintext].
     * Off by default and never set over MQTT, nor switched on by a backup.
     */
    val allowPlain: Boolean = false,
    /**
     * Whether only commands signed with the key in [Secrets.signatureKey] are carried out. On in a new installation,
     * which makes its key at the first start: until Home Assistant has the file, it commands nothing. Set at the
     * tablet or on the setup page only, and switched on again only after [signatureChecked]: never over MQTT, not in the backup.
     */
    val signedOnly: Boolean = true,
    /** Home Assistant has shown once that it signs with the current key. Kept by the launcher itself, nobody sets it. */
    val signatureChecked: Boolean = false,
    val mqttUser: String = "",
    /** First level of all topics instead of `kiolauncher/<deviceId>`; empty = that. Never set over MQTT. */
    val mqttTopic: String = "",
    /** Background of the tile page, see [BackgroundSpec]. */
    val background: String = "",
    /** How much the background is darkened, 0..100 percent. */
    val backgroundDim: Int = 40,
    /** Blur radius of a background image, 0..[MAX_BLUR]. */
    val backgroundBlur: Int = 0,
    /** Whether Home Assistant may change settings. Off until somebody switches it on, at the tablet or on the setup page. */
    val remoteConfig: Boolean = false,
    /** Whether the pattern lock is in use (a pattern must also be set). Only switchable on the tablet. */
    val lockEnabled: Boolean = false,
    /** What the rest/lock screen shows. */
    val restDisplay: RestDisplay = RestDisplay.Clock,
    /** Dashboard shown read-only on the rest screen; empty = the normal dashboard. */
    val restDashboardUrl: String = "",
    val clockStyle: ClockStyle = ClockStyle.Digital,
    val clockColor: ClockColor = ClockColor.White,
    /** The colour of the woods behind the Black Forest clock; the clock itself has [clockColor]. */
    val forestColor: ClockColor = ClockColor.Green,
    /**
     * Whose pictures [ClockStyle.Photos] shows: a folder as Android's folder picker named it, one among
     * Home Assistant's media, or those uploaded on the setup page (see `PhotoKind`); empty for none.
     * Chosen at the tablet or on the setup page, never over MQTT, and not kept in a backup.
     */
    val photoFolder: String = "",
    /** Seconds until the next print falls onto the table. */
    val photoSeconds: Int = 30,
    /** Place and day of the shot on the photos of the clock, as far as the files tell. */
    val photoCaptions: Boolean = true,
    val colorTheme: ColorTheme = ColorTheme.Ocean,
    /** `#RRGGBB` to replace the accent colour of the scheme; empty for the scheme's own. */
    val accentColor: String = "",
    /** Package name of the installed icon pack that draws the tiles; empty for the apps' own icons. */
    val iconPack: String = "",
    /** Seconds without a touch until the rest screen appears; 0 = never. */
    val idleSeconds: Int = 0,
    /** Up to three free lines below the big clock, e.g. the temperature outside, set from Home Assistant. */
    val clockLines: List<String> = emptyList(),
    /** Keys of sensors that are not offered to Home Assistant. */
    val hiddenEntities: Set<String> = emptySet(),
    /** Seconds without a touch until the display is dimmed to [idleDimBrightness]; 0 = never. */
    val idleDimSeconds: Int = 0,
    val idleDimBrightness: Int = 5,
    /**
     * Seconds without a touch until the display switches off: the launcher sets Android's own
     * display timeout to it. 0 = never; null = Android's setting is left as it is.
     */
    val screenTimeoutSeconds: Int? = null,
    /** Night mode by the clock, from [nightStart] to [nightEnd] (HH:MM). */
    val nightSchedule: Boolean = false,
    val nightStart: String = "22:00",
    val nightEnd: String = "06:30",
    /** Brightness in night mode, percent; below five the launcher darkens its picture as well. */
    val nightBrightness: Int = 3,
    /** Clock style and colour in night mode; null leaves the normal one. */
    val nightClockStyle: ClockStyle? = ClockStyle.Minimal,
    val nightClockColor: ClockColor? = ClockColor.Red,
    /** URI of the sound for timers that have run out; empty is the default alarm sound. */
    val timerTone: String = "",
    /** Whether running timers are shown while the launcher is locked. */
    val timersOnLock: Boolean = true,
    /** Go to the start page when the display goes off or the launcher locks, instead of staying where it was. */
    val homeAfterLock: Boolean = false,
    /** Show how many notifications other apps have waiting: on their tiles and on the clock. */
    val appNotifications: Boolean = true,
    /** Pause a film when its app is left for the launcher; music goes on. */
    val pauseVideoOnLeave: Boolean = true,
    /** Start the Squeezelite app's player service together with the launcher. */
    val playerAutostart: Boolean = false,
    /** Voice assistant of Home Assistant. */
    val assistEnabled: Boolean = false,
    /** The built-in telephone: signed in at a SIP telephone system. The password is in [Secrets]. */
    val sipEnabled: Boolean = false,
    /** Host of the telephone system, with ":port" if it is not 5060, or 5061 with TLS. */
    val sipServer: String = "",
    val sipUser: String = "",
    /** udp, tcp or tls. */
    val sipTransport: String = "udp",
    /**
     * The telephone system's own certificate (the whole of it, Base64) that somebody accepted at the tablet or on the
     * setup page; empty for none. Never set over MQTT: it decides who may be the telephone system.
     */
    val sipCert: String = "",
    /** The number of the door intercom at the telephone system; empty if there is none. */
    val sipDoorNumber: String = "",
    /** What the door is called, and where to call it if not at [sipDoorNumber]; empty for neither. */
    val sipDoorName: String = "",
    val sipDoorCall: String = "",
    /**
     * Address of the camera at the door, asked directly: rtsp or http(s); empty for none. Neither readable nor settable
     * over MQTT, as some cameras want their key in it. Its password is in [Secrets].
     */
    val doorCamera: String = "",
    val doorCameraUser: String = "",
    /** Buttons that send key tones to the intercom, one `Name=Keys` each, e.g. `Front door=#1`. */
    val sipDoorButtons: List<String> = emptyList(),
    /** The door intercoms beside the first one, which has the settings above. All of them: [doors]. */
    val moreDoors: List<DoorStation> = emptyList(),
    /** Whom the panel can call, one `Name=Number` each. */
    val sipTargets: List<String> = emptyList(),
    /** Whether a call can be taken while the launcher is locked. */
    val sipAnswerLocked: Boolean = true,
    /** Whether Home Assistant may start and answer calls. Off by default and never set over MQTT: either opens the microphone. */
    val sipRemoteCalls: Boolean = false,
    /**
     * Whether Home Assistant may let doors and other panels ring here. Off by default and never set over MQTT; works only
     * with [signedOnly]. Even then the microphone opens by a touch only.
     */
    val intercomEnabled: Boolean = false,
    /** Whether Home Assistant may lift the pattern lock. Off by default and never set over MQTT: messages are not signed. */
    val lockRemoteUnlock: Boolean = false,
    /**
     * Fingerprint of a broker certificate that Android does not know and somebody at the tablet
     * or on the setup page has accepted; empty for none. Never set over MQTT: it decides whom the password goes to.
     */
    val mqttCertPin: String = "",
    /**
     * Address of Home Assistant, where the access token goes. Set at the tablet and on the setup
     * page only; left empty there, the server of the dashboard at that moment is stored.
     */
    val haUrl: String = "",
    /** Id of the Assist pipeline to use; empty: the preferred one. */
    val assistPipeline: String = "",

    /** What Home Assistant calls this tablet in its list of devices; its integration sets it. Empty if nobody has. */
    val assistDevice: String = "",
    /** Keep the microphone on and listen for the wake word. */
    val assistWakeWord: Boolean = false,
    /** Which word that is, and whether the tablet or Home Assistant listens for it. */
    val assistWakeWordModel: WakeWord = WakeWord.OkayNabu,
    /** Whether the assistant may be used while the launcher is locked. */
    val assistWhenLocked: Boolean = false,
    /** Record through the echo canceller of the device, so its own speaker is taken out of the microphone signal. */
    val assistEchoCancel: Boolean = false,
    /** The `media_player` of this tablet in Home Assistant; its volume is turned down while the assistant is in use. */
    val playerEntity: String = "",
    /** Watch the front camera for movement in front of the panel. Pictures stay on the tablet. */
    val motionEnabled: Boolean = false,
    /** 1 = only clear movement, 3 = small movement as well. */
    val motionSensitivity: Int = 2,
    /** Movement switches the display on and makes a dimmed display bright again. */
    val motionWake: Boolean = true,
    /** The brightness follows the light sensor, between [autoBrightnessMin] and [autoBrightnessMax] percent. */
    val autoBrightness: Boolean = false,
    val autoBrightnessMin: Int = 5,
    val autoBrightnessMax: Int = 100,
    /** Something close to the proximity sensor switches the display on. */
    val proximityWake: Boolean = false,
    /** Show what the tablet's player is playing below the big clock. */
    val clockShowTitle: Boolean = false,
    /** A weather entity of Home Assistant whose weather shows below the clock; empty for none. */
    val weatherEntity: String = "",
    /** Hide Android's status bar while the launcher is in front; a swipe from the top edge shows it briefly. */
    val hideStatusBar: Boolean = true,
    /** Show the battery level in the launcher's head line. A nearly empty battery is shown regardless. */
    val showBattery: Boolean = false,
) {
    /** Every door intercom that is set up, the first one first. */
    val doors: List<DoorStation>
        get() = listOf(DoorStation(1, sipDoorName, sipDoorNumber, sipDoorCall, sipDoorButtons, doorCamera, doorCameraUser)).filterNot { it.isEmpty } + moreDoors

    /** This with [door] in its place; an empty one takes away what was there. */
    fun withDoor(door: DoorStation): Config =
        if (door.slot == 1) {
            copy(
                sipDoorName = door.name, sipDoorNumber = door.number, sipDoorCall = door.call, sipDoorButtons = door.buttons,
                doorCamera = door.camera, doorCameraUser = door.cameraUser,
            )
        } else copy(moreDoors = (moreDoors.filter { it.slot != door.slot } + door).filterNot { it.isEmpty }.sortedBy { it.slot })

    /** The door in place [slot], empty if there is none. */
    fun door(slot: Int): DoorStation = doors.firstOrNull { it.slot == slot } ?: DoorStation(slot)

    companion object {
        const val DEFAULT_MQTT_PORT = 8883

        /** The usual port of a broker without encryption. */
        const val PLAIN_MQTT_PORT = 1883
        const val MAX_BLUR = 25
        const val MAX_IDLE_SECONDS = 24 * 3600
        val PHOTO_SECONDS = 10..3600

        /** Shorter than this, the display would be off before a hand has reached it again. */
        const val MIN_SCREEN_TIMEOUT_SECONDS = 10

        /** A display timeout that can be set: never (0), or a time one can still work with. */
        fun screenTimeoutValid(seconds: Int) = seconds == 0 || seconds in MIN_SCREEN_TIMEOUT_SECONDS..MAX_IDLE_SECONDS
        const val MAX_CLOCK_LINE = 60
    }
}
