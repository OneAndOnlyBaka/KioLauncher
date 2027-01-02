// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.home

import io.github.oneandonlybaka.kiolauncher.sip.DoorStation
import android.app.Application
import android.app.KeyguardManager
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.oneandonlybaka.kiolauncher.KioApp
import io.github.oneandonlybaka.kiolauncher.LauncherEvent
import io.github.oneandonlybaka.kiolauncher.alarm.Ringer
import io.github.oneandonlybaka.kiolauncher.apps.AppEntry
import io.github.oneandonlybaka.kiolauncher.apps.BuiltIn
import io.github.oneandonlybaka.kiolauncher.apps.AppRepository
import io.github.oneandonlybaka.kiolauncher.apps.IconPacks
import io.github.oneandonlybaka.kiolauncher.apps.TileOrder
import io.github.oneandonlybaka.kiolauncher.data.Background
import io.github.oneandonlybaka.kiolauncher.backup.Forgotten
import io.github.oneandonlybaka.kiolauncher.backup.forget
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.device.ControlTier
import io.github.oneandonlybaka.kiolauncher.mqtt.SignatureSetup
import io.github.oneandonlybaka.kiolauncher.mqtt.MqttStatus
import io.github.oneandonlybaka.kiolauncher.mqtt.ShowPage
import io.github.oneandonlybaka.kiolauncher.ui.settings.TypedSecrets
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * What the launcher may currently do to the tablet, shown in the settings.
 * [systemLockSecure]: Android's own lock screen asks for a PIN, pattern or password.
 */
data class DeviceStatus(val tier: ControlTier, val canSetBrightness: Boolean, val systemLockSecure: Boolean = false)

enum class Screen { Home, AllApps, PickTiles, Settings, Clock }

class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = app as KioApp
    private val repo = AppRepository(app)
    private val settings = graph.settings

    private var languages = app.resources.configuration.locales.toLanguageTags()

    val mqttStatus: StateFlow<MqttStatus> = graph.bridge.status
    val hasMqttPassword: StateFlow<Boolean> =
        graph.secrets.mqttPassword.map { it.isNotEmpty() }
            .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val hasHaToken: StateFlow<Boolean> =
        graph.secrets.haToken.map { it.isNotEmpty() }
            .stateIn(viewModelScope, SharingStarted.Eagerly, graph.secrets.haToken.value.isNotEmpty())
    val events: SharedFlow<LauncherEvent> = graph.events
    val background: StateFlow<Background> = graph.background.current
    val showRequest get() = graph.showRequest

    val notifications = graph.notifications
    val lock = graph.lock
    val display = graph.display
    val dimmer = graph.dimmer
    val alarms = graph.alarms
    val music = graph.music
    val timers = graph.timers
    val sleepTimer = graph.sleepTimer
    val assist = graph.assist
    val motion = graph.motion
    val nowPlaying = graph.nowPlaying
    val clockItems = graph.clockItems
    val playback get() = graph.playback
    val weather = graph.weather
    val photoFrame = graph.photoFrame
    val sensorCatalog get() = graph.bridge.sensorCatalog()
    val sensorCaps get() = graph.bridge.sensorCaps

    /** The tablet's alarm sounds, for the pickers. */
    val tones by lazy { Ringer.tones(app) }

    val apps: StateFlow<List<AppEntry>> = repo.apps
    val iconPacks get() = IconPacks(getApplication()).installed()

    init {
        viewModelScope.launch { settings.config.map { it.iconPack }.distinctUntilChanged().collect(repo::setIconPack) }
    }

    /** Null until the stored settings have been read. */
    val config: StateFlow<Config?> =
        settings.config.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The icon pack's icons for the launcher's own tiles. */
    val functionIcons get() = repo.functionIcons

    /** Tiles in their stored order; tiles whose app is not installed are left out. */
    val tiles: StateFlow<List<HomeTile>> =
        combine(repo.apps, repo.functionIcons, settings.config) { apps, icons, config ->
            val byPackage = apps.associateBy { it.packageName }
            config.tiles.mapNotNull { key -> BuiltIn.of(key)?.let { FunctionTile(it, icons[it]) } ?: byPackage[key]?.let(::AppHomeTile) }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    var screen by mutableStateOf(Screen.Home)
        private set
    var editing by mutableStateOf(false)
        private set

    /** Incremented whenever the launcher should return to its start page. */
    var homeSignal by mutableIntStateOf(0)
        private set

    /** A page Home Assistant asked for; the pager turns to it and clears this. */
    var pageRequest by mutableStateOf<ShowPage?>(null)

    /** The page the pager is on. */
    var currentPage by mutableStateOf(ShowPage.Apps)

    /** The names of apps and entities are in the language they were read in: read them again when that has changed. */
    fun languagesAre(now: String) {
        if (now == languages) return
        languages = now
        repo.refresh()
        graph.languageChanged()
    }

    /** Any touch on the launcher. */
    fun touched() {
        lock.touched()
        dimmer.touched()
        graph.bridge.touched()
    }

    fun setInFront(inFront: Boolean) {
        graph.setLauncherInFront(inFront)
    }

    fun show(target: Screen) {
        screen = target
    }

    fun setEditMode(on: Boolean) {
        editing = on
    }

    /** Home button: return to the start page and leave edit mode. */
    fun goHome() {
        screen = Screen.Home
        editing = false
        homeSignal++
    }

    fun launch(entry: AppEntry) {
        repo.launch(entry)
    }

    fun toggleTile(key: String) = updateTiles { TileOrder.toggle(it, key) }

    fun removeTile(key: String) = updateTiles { TileOrder.remove(it, key) }

    /** [visible] are the tiles on the page: those that are stored but not shown are stepped over. */
    fun moveTile(key: String, delta: Int, visible: Set<String>) = updateTiles { TileOrder.move(it, visible, key, delta) }

    /**
     * Saves the settings form; a secret that is null stays as it is. Tiles are edited elsewhere and are left as they are.
     *
     * What was typed is stored only after the addresses, and what it replaces goes before them: neither may
     * reach the other's server for a moment. Not to be broken off in between, or the secret would be gone.
     *
     * @param before what the form took to be stored. If another server was entered elsewhere in the meantime, the form
     * puts its own back, and what was stored for the other one goes.
     */
    fun saveSettings(form: Config, typed: TypedSecrets, before: Config) = viewModelScope.launch {
        withContext(NonCancellable) { graph.secrets.together.withLock {
            val secrets = graph.secrets
            if (typed.mqttPassword != null) secrets.setMqttPassword("")
            if (typed.haToken != null) secrets.setHaToken("")
            if (typed.sipPassword != null) secrets.setSipPassword("")
            for (slot in typed.doorCameraPasswords.keys) secrets.setDoorCameraPassword(slot, "")
            settings.update {
                secrets.forget(Forgotten.byForm(before, it, form))
                // What the form does not decide stays, and it cannot ask for signatures before Home Assistant has shown one.
                form.copy(
                    tiles = it.tiles,
                    deviceId = it.deviceId,
                    signatureChecked = it.signatureChecked,
                    signedOnly = SignatureSetup.required(it, form.signedOnly),
                )
            }
            typed.mqttPassword?.let(secrets::setMqttPassword)
            typed.haToken?.let { secrets.setHaToken(it.trim()) }
            typed.sipPassword?.let(secrets::setSipPassword)
            typed.doorCameraPasswords.forEach(secrets::setDoorCameraPassword)
        } }
    }

    fun deviceStatus() = DeviceStatus(
        graph.display.tier,
        graph.display.canSetBrightness,
        getApplication<Application>().getSystemService(KeyguardManager::class.java).isKeyguardSecure,
    )

    fun removeDeviceOwner() = display.giveUpDeviceOwner()

    /** Copies a picked gallery image into the app; [done] gets false if it is not a usable image. */
    fun importBackground(uri: Uri, done: (Boolean) -> Unit) = viewModelScope.launch {
        done(graph.background.importLocal(uri))
    }

    private fun updateTiles(transform: (List<String>) -> List<String>) = viewModelScope.launch {
        settings.update { it.copy(tiles = transform(it.tiles)) }
    }

    override fun onCleared() {
        repo.close()
    }
}
