// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import io.github.oneandonlybaka.kiolauncher.LauncherEvent
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmCenter
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmSounds
import io.github.oneandonlybaka.kiolauncher.alarm.SoundWords
import io.github.oneandonlybaka.kiolauncher.alarm.Tone
import io.github.oneandonlybaka.kiolauncher.announce.Announcement
import io.github.oneandonlybaka.kiolauncher.data.ClockStyle
import io.github.oneandonlybaka.kiolauncher.board.ClockItemCommand
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.Settings
import io.github.oneandonlybaka.kiolauncher.device.LightCommand
import io.github.oneandonlybaka.kiolauncher.device.Volumes
import io.github.oneandonlybaka.kiolauncher.intercom.IntercomCommand
import io.github.oneandonlybaka.kiolauncher.notify.NotifyCommand
import io.github.oneandonlybaka.kiolauncher.sip.NumberProposal
import io.github.oneandonlybaka.kiolauncher.timer.TimerCommand
import java.io.File
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** What a message from the broker sets going, and above all what it does not. */
class HaCommandsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val t = Topics("test1")
    private val key = "ab".repeat(32)

    /** What reached the tablet, in words. */
    private val done = mutableListOf<String>()
    private val sent = mutableListOf<Pair<String, String>>()
    private val states = mutableMapOf<String, String>()
    private var locked = false
    private var assistListens = true
    private var displayObeys = true
    private var callAnswer: String? = null
    private var clockAnswer: String? = null
    private var topics: Topics? = t
    private var signatureKey = ""
    private var now = 1_800_000_000_000L
    private var uptime = 5_000_000L
    private var latest = Long.MIN_VALUE
    private var onAnswer = {}

    private val panel = object : Panel {
        override val closed get() = locked
        override fun notify(command: NotifyCommand) { done += "notify" }
        override fun clockItem(command: ClockItemCommand): String? = clockAnswer.also { done += "$command" }
        override fun announce(announcement: Announcement) { done += "announce" }
        override fun announceRefused(announcement: Announcement?, problem: String) { done += "announce refused: $problem" }
        override fun timer(command: TimerCommand) { done += "timer $command" }
        override fun call(payload: String): String? = callAnswer.also { done += "call $payload" }
        override fun intercom(command: IntercomCommand): String? { done += "intercom ${command::class.simpleName}"; return null }
        override fun propose(numbers: NumberProposal) { done += "numbers ${numbers.id}" }
        override fun assist() = assistListens.also { done += "assist" }
        override fun player(on: Boolean) { done += "player $on" }
        override fun sleepTimer(minutes: Int) { done += "sleep $minutes" }
        override fun display(command: LightCommand) = displayObeys.also { done += "display ${command.on} ${command.brightness}" }
        override fun night(on: Boolean) { done += "night $on" }
        override fun volume(kind: Volumes.Kind, percent: Int) { done += "${kind.key} $percent" }
        override fun lock() { done += "lock" }
        override fun unlock() { done += "unlock" }
        override fun tell(event: LauncherEvent) { done += "$event" }
    }

    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val settings = Settings(InMemory())
    private val alarms by lazy {
        AlarmCenter(File(folder.root, "alarms.json"), scope, { _, _, _ -> }, { type, alarm, _ -> done += "$type ${alarm.id}" }, {}, { now }, { ZoneOffset.UTC })
    }
    private val sounds = MutableStateFlow(AlarmSounds(listOf(Tone(title = "Bell", uri = "content://media/1")), emptyList(), SoundWords("Default", "File", "Radio", "Playlist")))

    private fun commands(config: Config = open) =
        unconfigured().also { runBlocking { settings.update { _ -> config } }; it.configure(config, signatureKey) }

    /** As it is before the stored settings have arrived. */
    private fun unconfigured() = HaCommands(
        panel, alarms, sounds, settings, { signatureKey }, { topics }, { topic, text, retain ->
            assertEquals("answers to commands are not kept by the broker", false, retain)
            sent += topic to text
        },
        { key, value -> states[key] = value; onAnswer() }, { done += "announce entities" },
        onSaidOffline = { done += "contradict" },
        onKeyFits = { done += "confirm" },
        object : LatestSigned {
            override fun read() = latest
            override fun write(time: Long) { latest = time }
        },
        scope, { now }, { uptime },
    )

    /** Everything a tablet can allow, but the unlocking. */
    private val open = Config(deviceId = "test1", signedOnly = false, remoteConfig = true, dashboardUrl = "http://ha.example:8123/home")
    private val stored get() = runBlocking { settings.config.first() }

    private fun HaCommands.set(key: String, value: String) = onMessage(t.command(key), value, retained = false)
    private fun signed(topic: String, text: String, at: Long = now, with: String = key) =
        """{"p":${kotlinx.serialization.json.JsonPrimitive(text)},"t":$at,"s":"${Signature.mac(with, topic, at, text)}"}"""

    /** The last thing said on `command/error`. */
    private val problem get() = sent.lastOrNull { it.first == t.commandError }?.second

    // Items for the clock

    @Test
    fun `an item for the clock needs no remote settings but a signature where that is asked for`() {
        val item = """{"id":"window","text":"Window open","tone":"alarm"}"""
        commands(open.copy(remoteConfig = false)).onMessage(t.clockItem, item, retained = false)
        assertEquals(1, done.size)
        done.clear()
        signatureKey = key
        val strict = commands(open.copy(signedOnly = true))
        strict.onMessage(t.clockItem, item, retained = false)
        assertEquals(emptyList<String>(), done)
        assertEquals("clock/item: not signed", problem)
        strict.onMessage(t.clockItem, signed(t.clockItem, item), retained = false)
        assertEquals(1, done.size)
    }

    @Test
    fun `what is wrong with an item for the clock is told`() {
        val commands = commands()
        commands.onMessage(t.clockItem, "washing", retained = false)
        assertEquals("clock/item: not understood", problem)
        clockAnswer = "no icon 'mdi:nothing', not used"
        commands.onMessage(t.clockItem, """{"id":"a","text":"A","icon":"mdi:nothing"}""", retained = false)
        assertEquals("clock/item: no icon 'mdi:nothing', not used", problem)
    }

    @Test
    fun `a flood of items for the clock is held up, and rubbish does not count`() {
        val commands = commands()
        repeat(100) { commands.onMessage(t.clockItem, "rubbish", retained = false) }
        repeat(70) { commands.onMessage(t.clockItem, """{"id":"a","text":"A","progress":$it}""", retained = false) }
        assertEquals(60, done.size)
        commands.onMessage(t.clockItem, """{"id":"w","text":"Water","tone":"alarm"}""", retained = false)
        commands.onMessage(t.clockItem, """{"id":"w","text":"Water","tone":"done"}""", retained = false)
        assertEquals("an alarm and its end still get through", 62, done.size)
        uptime += 60_000
        commands.onMessage(t.clockItem, """{"id":"a"}""", retained = false)
        assertEquals(63, done.size)
    }

    // The intercom

    private val ring = """{"command":"ring","id":"a","name":"Kitchen","panel":true}"""

    @Test
    fun `the intercom takes signed commands only and only where it is switched on`() {
        signatureKey = key
        val strict = open.copy(signedOnly = true, intercomEnabled = true)
        commands(strict).onMessage(t.intercomCommand, signed(t.intercomCommand, ring), retained = false)
        assertEquals(listOf("intercom Ring"), done)
        done.clear()
        commands(strict).onMessage(t.intercomCommand, ring, retained = false)
        assertEquals("intercom/command: not signed", problem)
        sent.clear()
        now += 1
        // Signed, but the tablet would take the same unsigned; and switched off, about which nothing is said.
        for (config in listOf(strict.copy(signedOnly = false), strict.copy(intercomEnabled = false))) {
            now += 1
            commands(config).onMessage(t.intercomCommand, signed(t.intercomCommand, ring), retained = false)
            commands(config).onMessage(t.intercomCommand, if (config.signedOnly) signed(t.intercomCommand, "rubbish", at = ++now) else ring, retained = false)
        }
        assertEquals(emptyList<String>(), done)
        assertEquals(emptyList<Any>(), sent)
    }

    @Test
    fun `numbers are proposed signed only, and only where signatures are asked for`() {
        signatureKey = key
        val text = """{"id":"n1","targets":["Office=20"]}"""
        val strict = open.copy(signedOnly = true)
        commands(strict).onMessage(t.numbersPropose, signed(t.numbersPropose, text), retained = false)
        assertEquals(listOf("numbers n1"), done)
        done.clear()
        commands(strict).onMessage(t.numbersPropose, text, retained = false)
        assertEquals("numbers/propose: not signed", problem)
        now += 1
        commands(open).onMessage(t.numbersPropose, signed(t.numbersPropose, text), retained = false)
        commands(open).onMessage(t.numbersPropose, text, retained = false)
        assertEquals("numbers/propose: taken only where the tablet asks for signatures", problem)
        now += 1
        // For another topic.
        commands(strict).onMessage(t.numbersPropose, signed(t.intercomCommand, text), retained = false)
        assertEquals("numbers/propose: signature does not fit", problem)
        assertEquals(emptyList<String>(), done)
    }

    @Test
    fun `a flood of rings is held up, but not the end of a call`() {
        signatureKey = key
        val commands = commands(open.copy(signedOnly = true, intercomEnabled = true))
        fun say(text: String) { now += 1; commands.onMessage(t.intercomCommand, signed(t.intercomCommand, text), retained = false) }
        repeat(5) { say("rubbish") }
        repeat(40) { say(ring) }
        assertEquals(30, done.size)
        assertEquals("intercom/command: too many within a minute", problem)
        say("""{"command":"end","id":"a"}""")
        assertEquals("intercom End", done.last())
        say("""{"command":"targets","targets":[]}""")
        assertEquals("intercom Targets", done.last())
        say("""{"command":"ring","id":"door","name":"Door"}""")
        assertEquals("panels do not keep a door away", "intercom Ring", done.last())
    }

    @Test
    fun `lists of whom to call do not keep a ring away`() {
        signatureKey = key
        val commands = commands(open.copy(signedOnly = true, intercomEnabled = true))
        fun say(text: String) { now += 1; commands.onMessage(t.intercomCommand, signed(t.intercomCommand, text), retained = false) }
        repeat(40) { say("""{"command":"targets","targets":[]}""") }
        assertEquals(30, done.size)
        say(ring)
        assertEquals(31, done.size)
    }

    // Which messages count

    @Test
    fun `before the settings are read nothing is taken`() {
        val fresh = unconfigured()
        fresh.onMessage(t.command(Keys.LOCK), "LOCK", retained = false)
        assertEquals(emptyList<String>(), done)
        assertEquals("set/lock: not signed", problem)
    }

    @Test
    fun `before the settings are read a good signature opens nothing either`() {
        signatureKey = key
        runBlocking { settings.update { _ -> open.copy(lockRemoteUnlock = true) } }
        val fresh = unconfigured()
        for ((topic, text) in listOf(
            t.command(Keys.LOCK) to "UNLOCK", t.configSet to """{"clock_style":"flip"}""", t.alarmSet to """{"id":"a","time":"06:30"}""",
        )) fresh.onMessage(topic, signed(topic, text), retained = false)
        val off = "remote configuration is switched off on the tablet"
        assertEquals(listOf(t.configError to off, t.alarmError to off), sent)
        assertEquals(emptyList<String>(), done)
        assertEquals(open.clockStyle, stored.clockStyle)
        assertEquals(0, alarms.alarms.value.size)
    }

    @Test
    fun `what the broker has kept is never carried out`() {
        signatureKey = key
        val commands = commands(open.copy(lockRemoteUnlock = true))
        for (topic in t.subscriptions - Topics.HA_STATUS - t.availability - t.commandFilter + t.command(Keys.LOCK) + t.command(Keys.CHECK_SIGNATURE)) {
            commands.onMessage(topic, "UNLOCK", retained = true)
        }
        assertEquals(emptyList<String>(), done)
        assertEquals(emptyList<Any>(), sent)
        assertNull("nor does it count as a check", commands.signatureCheck.value)
    }

    @Test
    fun `without a connection of its own nothing is taken`() {
        val commands = commands()
        topics = null
        commands.set(Keys.LOCK, "LOCK")
        assertEquals(emptyList<String>(), done)
    }

    @Test
    fun `the start of Home Assistant counts unsigned and kept, and only that`() {
        val commands = commands(open.copy(signedOnly = true))
        commands.onMessage(Topics.HA_STATUS, "offline", retained = false)
        assertEquals(emptyList<String>(), done)
        commands.onMessage(Topics.HA_STATUS, "online", retained = true)
        assertEquals(listOf("announce entities"), done)
    }

    @Test
    fun `somebody else saying that the tablet is gone is contradicted, its own words are not`() {
        val commands = commands(open.copy(signedOnly = true))
        commands.onMessage(t.availability, "online", retained = false)
        commands.onMessage(t.availability, "offline", retained = true)
        assertEquals(emptyList<String>(), done)
        commands.onMessage(t.availability, "offline", retained = false)
        assertEquals(listOf("contradict"), done)
        assertEquals("nothing to report", emptyList<Pair<String, String>>(), sent)
    }

    @Test
    fun `an unsigned command is refused on every topic while signatures are asked for`() {
        signatureKey = key
        val commands = commands(open.copy(signedOnly = true, lockRemoteUnlock = true, intercomEnabled = true))
        val messages = mapOf(
            t.notify to """{"message":"x"}""", t.announce to """{"text":"x"}""", t.configSet to """{"clock_style":"flip"}""",
            t.alarmSet to """{"id":"a","time":"06:30"}""", t.alarmVacation to "{}", t.alarmCommand to "dismiss", t.timerSet to """{"duration":60}""",
            t.timerCommand to """{"command":"cancel_all"}""", t.callCommand to "answer", t.clockItem to """{"id":"a","text":"A"}""",
            t.intercomCommand to ring, t.numbersPropose to """{"id":"a"}""", t.command(Keys.LOCK) to "UNLOCK",
        )
        // Nothing the tablet listens to is missing here.
        assertEquals((t.subscriptions - Topics.HA_STATUS - t.availability - t.commandFilter + t.command(Keys.LOCK)).toSet(), messages.keys)
        val before = stored
        for ((topic, text) in messages) {
            sent.clear()
            commands.onMessage(topic, text, retained = false)
            assertEquals(listOf(t.commandError to "${topic.removePrefix(t.base + "/")}: not signed"), sent)
        }
        assertEquals(emptyList<String>(), done)
        assertEquals(before, stored)
        assertEquals(0, alarms.alarms.value.size)
    }

    @Test
    fun `a signed command counts once, for its topic, with the tablet's key and on time`() {
        signatureKey = key
        val commands = commands(open.copy(signedOnly = true))
        val topic = t.command(Keys.LOCK)
        val good = signed(topic, "LOCK")
        commands.onMessage(topic, good, retained = false)
        assertEquals(listOf("lock"), done)
        assertEquals(now, latest)

        commands.onMessage(topic, good, retained = false)
        assertEquals("set/lock: sent before, or signed before the launcher started", problem)
        commands.onMessage(topic, signed(t.command(Keys.NIGHT), "LOCK"), retained = false)
        assertEquals("set/lock: signature does not fit", problem)
        commands.onMessage(topic, signed(topic, "LOCK", with = "cd".repeat(32)), retained = false)
        assertEquals("set/lock: signature does not fit", problem)
        commands.onMessage(topic, signed(topic, "LOCK", at = now - 3_600_000), retained = false)
        assertTrue(problem!!, problem!!.startsWith("set/lock: signed 3600 s ago"))
        assertEquals(listOf("lock"), done)
    }

    @Test
    fun `a wrong signature is refused also where none is asked for`() {
        signatureKey = key
        commands().onMessage(t.command(Keys.LOCK), signed(t.command(Keys.LOCK), "LOCK", with = "cd".repeat(32)), retained = false)
        assertEquals(emptyList<String>(), done)
    }

    @Test
    fun `a command from before a restart is not taken again, but a time from the future is not believed`() {
        signatureKey = key
        val topic = t.command(Keys.LOCK)
        val old = signed(topic, "LOCK", at = now + 10_000)
        latest = now + 10_000
        commands(open.copy(signedOnly = true)).onMessage(topic, old, retained = false)
        assertEquals(emptyList<String>(), done)
        latest = now + 400L * 86_400_000
        commands(open.copy(signedOnly = true)).onMessage(topic, signed(topic, "LOCK"), retained = false)
        assertEquals(listOf("lock"), done)
    }

    @Test
    fun `a command signed before the launcher started is not taken`() {
        signatureKey = key
        val topic = t.command(Keys.LOCK)
        val commands = commands(open.copy(signedOnly = true))
        commands.onMessage(topic, signed(topic, "LOCK", at = now - 5_000), retained = false)
        assertEquals("set/lock: sent before, or signed before the launcher started", problem)
        // Once it has run for a while, one that was on its way for as long is fine.
        now += 60_000
        uptime += 60_000
        commands.onMessage(topic, signed(topic, "LOCK", at = now - 5_000), retained = false)
        assertEquals(listOf("lock"), done)
    }

    @Test
    fun `one that overtook another does not turn back what is remembered`() {
        signatureKey = key
        val topic = t.command(Keys.LOCK)
        val commands = commands(open.copy(signedOnly = true))
        commands.onMessage(topic, signed(topic, "LOCK", at = now + 2_000), retained = false)
        commands.onMessage(topic, signed(topic, "LOCK", at = now + 1_000), retained = false)
        assertEquals(listOf("lock", "lock"), done)
        assertEquals(now + 2_000, latest)
    }

    // The switches at the tablet

    @Test
    fun `settings, alarms and their sounds stay as they are without remote configuration`() {
        val commands = commands(open.copy(remoteConfig = false))
        val off = "remote configuration is switched off on the tablet"
        commands.onMessage(t.configSet, """{"clock_style":"flip"}""", retained = false)
        assertEquals(t.configError to off, sent.last())
        commands.onMessage(t.alarmSet, """{"id":"a","time":"06:30"}""", retained = false)
        assertEquals(t.alarmError to off, sent.last())
        commands.onMessage(t.alarmVacation, "{}", retained = false)
        assertEquals(t.alarmError to off, sent.last())
        for ((key, value) in listOf(Keys.CLOCK_STYLE to "flip", Keys.DASHBOARD_URL to "http://ha.example:8123/x", Keys.wakeSound("a") to "Bell", "nonsense" to "x")) {
            commands.set(key, value)
            assertEquals("set/$key: $off", problem)
        }
        assertEquals(open.copy(remoteConfig = false), stored)
        assertEquals(0, alarms.alarms.value.size)
    }

    @Test
    fun `whether unlocking is allowed cannot be told from outside`() {
        for (allowed in listOf(false, true)) {
            val commands = commands(open.copy(lockRemoteUnlock = allowed))
            // With a problem on record, one that is cleared would tell that the command was carried out.
            commands.set(Keys.NIGHT, "maybe")
            sent.clear()
            commands.set(Keys.LOCK, "unlock")
            assertEquals(if (allowed) listOf("unlock") else emptyList(), done)
            assertEquals(emptyList<Any>(), sent)
        }
    }

    @Test
    fun `a call command that is not told about leaves no trace`() {
        callAnswer = HaCommands.UNTOLD
        val commands = commands()
        commands.onMessage(t.callCommand, "answer", retained = false)
        assertEquals(emptyList<Any>(), sent)
        callAnswer = "no such button"
        commands.onMessage(t.callCommand, "door", retained = false)
        assertEquals("call/command: no such button", problem)
    }

    @Test
    fun `the apps are not put in front of a locked panel, the other pages are`() {
        locked = true
        val commands = commands()
        commands.set(Keys.SHOW, "apps")
        assertEquals("set/show: the panel is locked", problem)
        assertEquals(emptyList<String>(), done)
        commands.set(Keys.SHOW, "clock")
        assertEquals(1, done.size)
        locked = false
        commands.set(Keys.SHOW, "apps")
        assertEquals(2, done.size)
    }

    // What the commands do

    @Test
    fun `each entity reaches its part of the tablet`() {
        val commands = commands()
        val expected = listOf(
            Triple(Keys.LOCK, " lock ", "lock"),
            Triple(Keys.NIGHT, "on", "night true"),
            Triple(Keys.NIGHT, "OFF", "night false"),
            Triple(Keys.DISPLAY, "OFF", "display false null"),
            Triple("volume_media", "40", "volume_media 40"),
            Triple(Keys.PLAYER_START, "", "player true"),
            Triple(Keys.PLAYER_STOP, "", "player false"),
            Triple(Keys.SLEEP_TIMER, "30", "sleep 30"),
            Triple(Keys.ASSIST, "", "assist"),
            Triple(Keys.RELOAD_DASHBOARD, "", "${LauncherEvent.ReloadDashboard}"),
            Triple(Keys.RELOAD_BACKGROUND, "", "${LauncherEvent.ReloadBackground}"),
            Triple(Keys.DASHBOARD_VIEW, "/lovelace/door", "${LauncherEvent.Show(ShowCommand(ShowPage.Dashboard, "/lovelace/door"))}"),
        )
        for ((key, value, what) in expected) {
            done.clear()
            commands.set(key, value)
            assertEquals(key, listOf(what), done)
        }
        assertNull(problem)
    }

    @Test
    fun `a value that is none is named and changes nothing`() {
        val commands = commands()
        val wrong = mapOf(
            Keys.LOCK to "OPEN", Keys.NIGHT to "maybe", Keys.DISPLAY to "bright", "volume_media" to "101", Keys.SLEEP_TIMER to "-1",
            Keys.SHOW to "kitchen", Keys.DASHBOARD_VIEW to "http://other.example/", Keys.alarm("none") to "ON", Keys.wakeSound("none") to "Bell",
            Keys.CLOCK_STYLE to "sundial", Keys.DASHBOARD_URL to "javascript:alert(1)", "sip_password" to "x",
        )
        for ((key, value) in wrong) {
            sent.clear()
            commands.set(key, value)
            assertEquals(key, 1, sent.size)
            assertTrue("$key: $problem", problem!!.startsWith("set/$key: "))
        }
        assertEquals(emptyList<String>(), done)
        assertEquals(open, stored)
        commands.set("k".repeat(500), "x")
        assertTrue(problem!!.startsWith("set/" + "k".repeat(60) + ": "))
    }

    @Test
    fun `the assistant that does not listen is reported`() {
        assistListens = false
        commands().set(Keys.ASSIST, "")
        assertTrue(problem!!.startsWith("set/assist: the voice assistant is switched off"))
    }

    @Test
    fun `says why the display does not do what it is told`() {
        val commands = commands()
        displayObeys = false
        commands.set(Keys.DISPLAY, "OFF")
        // The integration in Home Assistant looks for how this begins.
        assertEquals("set/display: the accessibility service of the launcher is off, without it the display cannot be switched off", problem)
        commands.set(Keys.DISPLAY, """{"brightness":40}""")
        assertEquals("set/display: the launcher is not allowed to change the brightness", problem)
        displayObeys = true
        commands.set(Keys.DISPLAY, "OFF")
        assertEquals("", problem)
    }

    @Test
    fun `a problem is cleared once by the next good command`() {
        val commands = commands()
        commands.set(Keys.NIGHT, "ON")
        assertEquals(emptyList<Any>(), sent)
        commands.set(Keys.NIGHT, "maybe")
        commands.set(Keys.NIGHT, "ON")
        commands.set(Keys.NIGHT, "ON")
        assertEquals(listOf("set/night_mode: expected ON or OFF", "").map { t.commandError to it }, sent)
    }

    @Test
    fun `settings are stored, and what is wrong with a message is said`() {
        val commands = commands()
        commands.onMessage(t.configSet, """{"clock_style":"flip","sip_targets":["Door=1"]}""", retained = false)
        assertEquals(ClockStyle.Flip, stored.clockStyle)
        assertEquals(emptyList<String>(), stored.sipTargets)
        assertEquals(t.configError to "'sip_targets' can only be set at the tablet or on its setup page", sent.last())
        commands.onMessage(t.configSet, """{"clock_style":"forest"}""", retained = false)
        assertEquals(t.configError to "", sent.last())
        commands.set(Keys.CLOCK_STYLE, "flip")
        assertEquals(ClockStyle.Flip, stored.clockStyle)
    }

    @Test
    fun `the dashboard moves on its server and not to another`() {
        val commands = commands()
        commands.set(Keys.DASHBOARD_URL, "http://ha.example:8123/garden")
        assertEquals("http://ha.example:8123/garden", stored.dashboardUrl)
        commands.set(Keys.DASHBOARD_URL, "http://other.example:8123/garden")
        assertEquals("http://ha.example:8123/garden", stored.dashboardUrl)
        assertTrue(sent.last().second.startsWith("'dashboard_url' can only be given another server"))
    }

    @Test
    fun `alarms are set, switched and given a sound`() {
        val commands = commands()
        commands.onMessage(t.alarmSet, """{"id":"a","time":"06:30","days":["mon"]}""", retained = false)
        assertEquals(t.alarmError to "", sent.last())
        commands.set(Keys.alarm("a"), "OFF")
        assertEquals(false, alarms.alarms.value.single().enabled)
        commands.set(Keys.wakeSound("a"), "Bell")
        assertEquals("content://media/1", alarms.alarms.value.single().tone)
        commands.set(Keys.wakeSound("a"), "Gong")
        assertEquals("set/${Keys.wakeSound("a")}: not one of the sounds on offer", problem)
        commands.onMessage(t.alarmVacation, """{"from":"2027-02-01","until":"2027-02-09"}""", retained = false)
        assertEquals(t.alarmError to "no repeating alarm is switched on", sent.last())
        commands.onMessage(t.alarmCommand, "sing", retained = false)
        assertEquals("alarm/command: expected snooze or dismiss", problem)
    }

    @Test
    fun `an alarm may be switched without remote configuration, but not given a sound`() {
        commands().onMessage(t.alarmSet, """{"id":"a","time":"06:30","days":["mon"]}""", retained = false)
        val commands = commands(open.copy(remoteConfig = false))
        commands.set(Keys.alarm("a"), "OFF")
        assertEquals(false, alarms.alarms.value.single().enabled)
        commands.set(Keys.wakeSound("a"), "Bell")
        assertEquals("", alarms.alarms.value.single().tone)
    }

    // Floods

    @Test
    fun `a flood of messages is cut off, and rubbish does not use up their room`() {
        val commands = commands()
        repeat(100) { commands.onMessage(t.notify, "rubbish", retained = false) }
        repeat(100) { commands.onMessage(t.notify, """{"message":"x"}""", retained = false) }
        assertEquals(30, done.count { it == "notify" })
        repeat(100) { commands.onMessage(t.timerSet, "rubbish", retained = false) }
        repeat(100) { commands.onMessage(t.timerSet, """{"duration":60}""", retained = false) }
        assertEquals(30, done.count { it.startsWith("timer") })
        repeat(100) { commands.onMessage(t.announce, "{}", retained = false) }
        repeat(100) { commands.onMessage(t.announce, """{"message":"x"}""", retained = false) }
        assertEquals(12, done.count { it == "announce" })
        assertEquals("announce refused: too many within a minute", done.last())
        assertEquals("what is reported has a limit as well", 30, sent.size)
        uptime += 60_000
        commands.onMessage(t.notify, """{"message":"x"}""", retained = false)
        assertEquals(31, done.count { it == "notify" })
    }

    @Test
    fun `cameras that change places do not use up the room of messages`() {
        val commands = commands()
        repeat(100) { commands.onMessage(t.notify, """{"id":"a","update":true,"media":[{"camera":"camera.a"}]}""", retained = false) }
        assertEquals(30, done.count { it == "notify" })
        commands.onMessage(t.notify, """{"message":"x"}""", retained = false)
        assertEquals(31, done.count { it == "notify" })
    }

    @Test
    fun `an announcement that says nothing is refused on its own topic`() {
        commands().onMessage(t.announce, """{"volume":5}""", retained = false)
        assertEquals(listOf("announce refused: not understood"), done)
        assertEquals(emptyList<Any>(), sent)
    }

    // "Check signature"

    private fun answer() = states[Keys.SIGNATURE]

    @Test
    fun `a good check is answered with the tablet's signature and remembered`() {
        signatureKey = key
        val commands = commands(open.copy(signedOnly = true))
        val topic = t.command(Keys.CHECK_SIGNATURE)
        commands.onMessage(topic, signed(topic, "PRESS"), retained = false)
        assertEquals(SignatureCheck.Fine(now), commands.signatureCheck.value)
        assertTrue(answer()!!.startsWith("""{"state":"OK""""))
        assertTrue(stored.signatureChecked)
        assertEquals("whoever checks waits for the signed lists", listOf("confirm"), done)
    }

    @Test
    fun `a check that fails says why, and is no longer listened to after a good one`() {
        signatureKey = key
        val topic = t.command(Keys.CHECK_SIGNATURE)
        val commands = commands()
        commands.onMessage(topic, "PRESS", retained = false)
        assertEquals(SignatureCheck.Unsigned, commands.signatureCheck.value)
        commands.onMessage(topic, signed(topic, "PRESS", with = "cd".repeat(32)), retained = false)
        assertEquals(SignatureCheck.WrongKey, commands.signatureCheck.value)
        commands.onMessage(topic, signed(topic, "PRESS", at = now - 7_200_000), retained = false)
        assertEquals(SignatureCheck.ClockOff(7200), commands.signatureCheck.value)
        assertEquals(false, stored.signatureChecked)
        assertEquals("nothing is told again for those", emptyList<String>(), done)

        commands.onMessage(topic, signed(topic, "PRESS"), retained = false)
        commands.onMessage(topic, "PRESS", retained = false)
        assertEquals(SignatureCheck.Fine(now), commands.signatureCheck.value)
        // Nor after a restart: that it was good is stored.
        val later = commands(open.copy(signatureChecked = true))
        later.onMessage(topic, "PRESS", retained = false)
        assertNull(later.signatureCheck.value)
    }

    @Test
    fun `a flood of failing checks is cut off and leaves room for a good one`() {
        signatureKey = key
        val topic = t.command(Keys.CHECK_SIGNATURE)
        val commands = commands()
        repeat(30) { commands.onMessage(topic, "PRESS", retained = false) }
        commands.onMessage(topic, signed(topic, "PRESS", with = "cd".repeat(32)), retained = false)
        assertEquals("the thirty-first is not looked at", SignatureCheck.Unsigned, commands.signatureCheck.value)
        commands.onMessage(topic, signed(topic, "PRESS"), retained = false)
        assertEquals(SignatureCheck.Fine(now), commands.signatureCheck.value)
    }

    @Test
    fun `a check that was good for a key replaced since then is not remembered`() {
        signatureKey = key
        val commands = commands()
        val topic = t.command(Keys.CHECK_SIGNATURE)
        val press = signed(topic, "PRESS")
        onAnswer = { signatureKey = "cd".repeat(32) }
        commands.onMessage(topic, press, retained = false)
        assertEquals(false, stored.signatureChecked)
    }

    @Test
    fun `without a key there is nothing to check`() {
        val commands = commands()
        commands.onMessage(t.command(Keys.CHECK_SIGNATURE), "PRESS", retained = false)
        assertNull(commands.signatureCheck.value)
        assertNull(answer())
    }

    @Test
    fun `another key takes back the answer to the last check`() {
        signatureKey = key
        val commands = commands()
        assertNull("the key it starts with is no news", answer())
        val topic = t.command(Keys.CHECK_SIGNATURE)
        commands.onMessage(topic, signed(topic, "PRESS"), retained = false)
        signatureKey = "cd".repeat(32)
        commands.configure(open, signatureKey)
        assertNull(commands.signatureCheck.value)
        assertTrue(answer()!!.startsWith("""{"state":"new key""""))
    }

    @Test
    fun `other topics take back the last check, and a failing one is told again`() {
        signatureKey = key
        val commands = commands()
        val topic = t.command(Keys.CHECK_SIGNATURE)
        commands.onMessage(topic, signed(topic, "PRESS"), retained = false)
        commands.configure(open, signatureKey)
        assertEquals("the same settings change nothing", SignatureCheck.Fine(now), commands.signatureCheck.value)

        val moved = open.copy(mqttTopic = "hall/panel")
        commands.configure(moved, signatureKey)
        assertNull(commands.signatureCheck.value)
        commands.onMessage(topic, signed(topic, "PRESS"), retained = false)
        assertNull("one for the old topics says nothing about the new ones", commands.signatureCheck.value)

        topics = Topics(moved.deviceId, moved.mqttTopic)
        val now = topics!!.command(Keys.CHECK_SIGNATURE)
        commands.onMessage(now, signed(now, "PRESS", with = "cd".repeat(32)), retained = false)
        assertEquals(SignatureCheck.WrongKey, commands.signatureCheck.value)
    }

    private class InMemory : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = transform(data.value).also { data.value = it }
    }
}
