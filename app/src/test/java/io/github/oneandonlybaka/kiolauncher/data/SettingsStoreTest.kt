// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.oneandonlybaka.kiolauncher.assist.wake.WakeWord
import java.io.File
import java.lang.reflect.Modifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The settings as they are kept in a file, without a tablet: what is written comes back, and what older versions left is read as meant. */
class SettingsStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private var job = Job()

    private fun open(): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { File(folder.root, "settings.preferences_pb") }

    /** The file as a launcher that was started anew finds it. */
    private fun reopened(): DataStore<Preferences> {
        runBlocking { job.cancelAndJoin() }
        job = Job()
        return open()
    }

    @After
    fun close() = runBlocking { job.cancelAndJoin() }

    private fun stored(write: (MutablePreferences) -> Unit): Settings {
        val store = open()
        runBlocking { store.edit(write) }
        return Settings(store)
    }

    private fun Settings.now(): Config = runBlocking { config.first() }

    private val text = ::stringPreferencesKey
    private val switch = ::booleanPreferencesKey
    private val number = ::intPreferencesKey

    /** If this fails for a new setting, give it another value in [everythingChanged]: only then is it known to be stored. */
    @Test
    fun theConfigurationForTheseTestsChangesEverySetting() {
        for (field in Config::class.java.declaredFields.filter { !Modifier.isStatic(it.modifiers) }) {
            field.isAccessible = true
            assertNotEquals(field.name, field.get(Config()), field.get(everythingChanged))
        }
    }

    @Test
    fun everySettingComesBackAsItWasStored() {
        // In two steps: new topics take back that Home Assistant has shown its key.
        runBlocking { Settings(open()).run { update { everythingChanged }; update { everythingChanged } } }
        assertEquals(everythingChanged, Settings(reopened()).now())
        // And back to what a new installation has, the display timeout that is Android's own included.
        val settings = Settings(reopened())
        runBlocking { settings.update { Config() } }
        assertEquals(Config(), Settings(reopened()).now())
    }

    @Test
    fun aNewInstallationHasTheDefaultsAndAsksForSignedCommands() {
        val fresh = Settings(open()).now()
        assertEquals(Config(), fresh)
        assertTrue(fresh.signedOnly)
        assertFalse(fresh.allowPlain || fresh.remoteConfig || fresh.lockRemoteUnlock || fresh.sipRemoteCalls || fresh.intercomEnabled)
        assertNull(fresh.screenTimeoutSeconds)
        assertEquals(ClockStyle.Minimal to ClockColor.Red, fresh.nightClockStyle to fresh.nightClockColor)
    }

    @Test
    fun anInstallationFromBeforeSignaturesGoesOnWithoutUntilSomebodySwitchesThemOn() {
        val old = stored { it[text("device_id")] = "abcd1234" }
        assertFalse(old.now().signedOnly)
        // Any change writes the switch down as it was read.
        runBlocking { old.update { it.copy(idleSeconds = 60) } }
        assertFalse(Settings(reopened()).now().signedOnly)
        val settings = Settings(reopened())
        runBlocking { settings.update { it.copy(signedOnly = true) } }
        assertTrue(Settings(reopened()).now().signedOnly)
    }

    @Test
    fun anInstallationFromBeforeTheSwitchForUnencryptedConnectionsKeepsThoseItUses() {
        val old = stored {
            it[text("device_id")] = "abcd1234"
            it[text("mqtt_host")] = "broker.example"
            it[switch("mqtt_tls")] = false
            it[number("mqtt_port")] = 1883
        }
        assertTrue(old.now().allowPlain)
        runBlocking { old.update { it.copy(idleSeconds = 60) } }
        val later = Settings(reopened()).now()
        assertTrue(later.allowPlain)
        assertEquals(1883 to false, later.mqttPort to later.mqttTls)
    }

    /** The first change writes "not allowed" down, so an address that arrives after it finds the switch off. */
    @Test
    fun whatArrivesLaterIsNotAllowedByHavingArrived() {
        val old = stored {
            it[text("device_id")] = "abcd1234"
            it[text("dashboard_url")] = "https://ha.example/lovelace/0"
        }
        assertFalse(old.now().allowPlain)
        runBlocking { old.update { it.copy(dashboardUrl = "http://ha.example/lovelace/0", haUrl = "http://ha.example", mqttHost = "broker.example", mqttTls = false) } }
        val later = Settings(reopened()).now()
        assertFalse(later.allowPlain)
        assertEquals(Plaintext.entries.toSet(), Plaintext.wanted(later))
    }

    @Test
    fun aBrokerPortWithoutABrokerIsTodaysDefault() {
        val old = stored {
            it[number("mqtt_port")] = 1883
            it[switch("mqtt_tls")] = false
        }
        assertEquals(Config(), old.now())
    }

    @Test
    fun theAddressOfHomeAssistantIsTakenFromTheDashboardOnceAndNeverAgain() {
        val old = stored { it[text("dashboard_url")] = "https://ha.example:8123/lovelace/0" }
        runBlocking { old.pinHomeAssistantOnce() }
        assertEquals("https://ha.example:8123", old.now().haUrl)
        // Emptied at the tablet, and the dashboard moved: a later start does not take the new server.
        runBlocking {
            old.update { it.copy(haUrl = "", dashboardUrl = "https://other.example/x") }
            old.pinHomeAssistantOnce()
        }
        assertEquals("", old.now().haUrl)
        val restarted = Settings(reopened())
        runBlocking { restarted.pinHomeAssistantOnce() }
        assertEquals("", restarted.now().haUrl)
    }

    @Test
    fun anAddressOfHomeAssistantThatIsStoredIsKept() {
        val old = stored {
            it[text("dashboard_url")] = "https://other.example/x"
            it[text("ha_url")] = "https://ha.example"
        }
        runBlocking { old.pinHomeAssistantOnce() }
        assertEquals("https://ha.example", old.now().haUrl)
    }

    /** Otherwise it would count as one from before there were signatures, and take unsigned commands. */
    @Test
    fun aNewInstallationStillAsksForSignedCommandsAfterTheAddressWasLookedFor() {
        val fresh = Settings(open())
        runBlocking { fresh.pinHomeAssistantOnce() }
        assertEquals(Config(), fresh.now())
        assertTrue(Settings(reopened()).now().signedOnly)
    }

    @Test
    fun whatIsStoredButNoLongerKnownBecomesTheDefault() {
        val old = stored {
            it[text("mode")] = "ceiling"
            it[text("rest_display")] = "plasma"
            it[text("clock_style")] = "sundial"
            it[text("clock_color")] = "pink"
            it[text("forest_color")] = ""
            it[text("color_theme")] = "OCEAN"
            it[text("assist_wake_word_model")] = "hey_computer"
        }
        assertEquals(Config(), old.now())
    }

    @Test
    fun theClockAtNightIsAStyleOrTheOneOfTheDay() {
        val same = stored {
            it[text("night_clock_style")] = "same"
            it[text("night_clock_color")] = "same"
        }
        assertEquals(null to null, same.now().run { nightClockStyle to nightClockColor })
        runBlocking { same.update { it.copy(nightClockStyle = ClockStyle.Flip, nightClockColor = ClockColor.Blue) } }
        assertEquals(ClockStyle.Flip to ClockColor.Blue, Settings(reopened()).now().run { nightClockStyle to nightClockColor })
    }

    @Test
    fun listsKeepTheirOrderAndTheirEmptyLines() {
        val settings = Settings(open())
        val lists = Config(
            tiles = listOf("b.b", "a.a", "c.c"), clockLines = listOf("", "two", "", "four"), sipDoorButtons = listOf("Front door=#1", "Back=*2"),
            sipTargets = listOf("Office=**611"), hiddenEntities = setOf("battery", "ip_address"),
        )
        runBlocking { settings.update { lists } }
        assertEquals(lists, Settings(reopened()).now())
        val emptied = Settings(reopened())
        runBlocking { emptied.update { it.copy(tiles = emptyList(), clockLines = emptyList(), sipDoorButtons = emptyList(), sipTargets = emptyList(), hiddenEntities = emptySet()) } }
        assertEquals(Config(), Settings(reopened()).now())
    }

    @Test
    fun tilesAreReadWithoutSpaceEmptyLinesAndRepeats() {
        val old = stored { it[text("tiles")] = " a.a \n\nb.b\na.a\n" }
        assertEquals(listOf("a.a", "b.b"), old.now().tiles)
    }

    @Test
    fun theDisplayTimeoutIsANumberOrAndroidsOwn() {
        val settings = Settings(open())
        runBlocking { settings.update { it.copy(screenTimeoutSeconds = 0) } }
        assertEquals(0, Settings(reopened()).now().screenTimeoutSeconds)
        val again = Settings(reopened())
        runBlocking { again.update { it.copy(screenTimeoutSeconds = null) } }
        assertNull(Settings(reopened()).now().screenTimeoutSeconds)
    }

    /** A change is made to what is stored at that moment, so two that arrive together do not undo each other. */
    @Test
    fun changesThatArriveTogetherAllCount() {
        val settings = Settings(open())
        runBlocking(Dispatchers.Default) {
            (1..40).map { number ->
                async { settings.update { it.copy(idleSeconds = it.idleSeconds + 1, tiles = it.tiles + "app.n$number") } }
            }.awaitAll()
        }
        val result = Settings(reopened()).now()
        assertEquals(40, result.idleSeconds)
        assertEquals((1..40).map { "app.n$it" }.toSet(), result.tiles.toSet())
    }

    @Test
    fun aChangeThatChangesNothingIsNotANewConfiguration() {
        val settings = Settings(open())
        runBlocking { settings.update { it.copy(assistWakeWordModel = WakeWord.HeyJarvis) } }
        val before = settings.now()
        runBlocking { settings.update { it } }
        assertEquals(before, settings.now())
    }
}
