// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmCenter
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmMusic
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmSounds
import io.github.oneandonlybaka.kiolauncher.alarm.AndroidWakeups
import io.github.oneandonlybaka.kiolauncher.alarm.FullVolume
import io.github.oneandonlybaka.kiolauncher.alarm.MusicAlarm
import io.github.oneandonlybaka.kiolauncher.alarm.Ringer
import io.github.oneandonlybaka.kiolauncher.alarm.SoundWords
import io.github.oneandonlybaka.kiolauncher.announce.Announcer
import io.github.oneandonlybaka.kiolauncher.apps.IconPacks
import io.github.oneandonlybaka.kiolauncher.assist.AssistController
import io.github.oneandonlybaka.kiolauncher.backup.BackupFiles
import io.github.oneandonlybaka.kiolauncher.board.ClockItemCenter
import io.github.oneandonlybaka.kiolauncher.board.IconBook
import io.github.oneandonlybaka.kiolauncher.data.BackgroundStore
import io.github.oneandonlybaka.kiolauncher.data.ColorTheme
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.Mode
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.data.Settings
import io.github.oneandonlybaka.kiolauncher.device.Dimmer
import io.github.oneandonlybaka.kiolauncher.device.DisplayControl
import io.github.oneandonlybaka.kiolauncher.device.HomeReturn
import io.github.oneandonlybaka.kiolauncher.device.KioAccessibilityService
import io.github.oneandonlybaka.kiolauncher.device.LockGuard
import io.github.oneandonlybaka.kiolauncher.device.ScreenTimeout
import io.github.oneandonlybaka.kiolauncher.device.UnlockActivity
import io.github.oneandonlybaka.kiolauncher.intercom.IntercomCall
import io.github.oneandonlybaka.kiolauncher.intercom.IntercomCenter
import io.github.oneandonlybaka.kiolauncher.intercom.IntercomPhase
import io.github.oneandonlybaka.kiolauncher.intercom.RingSound
import io.github.oneandonlybaka.kiolauncher.intercom.WebRtcLine
import io.github.oneandonlybaka.kiolauncher.lock.LockController
import io.github.oneandonlybaka.kiolauncher.media.HaMedia
import io.github.oneandonlybaka.kiolauncher.mqtt.HaBridge
import io.github.oneandonlybaka.kiolauncher.mqtt.Keys
import io.github.oneandonlybaka.kiolauncher.mqtt.MqttStatus
import io.github.oneandonlybaka.kiolauncher.mqtt.ShowCommand
import io.github.oneandonlybaka.kiolauncher.mqtt.ShowPage
import io.github.oneandonlybaka.kiolauncher.mqtt.ShownInside
import io.github.oneandonlybaka.kiolauncher.mqtt.SignatureSetup
import io.github.oneandonlybaka.kiolauncher.mqtt.Topics
import io.github.oneandonlybaka.kiolauncher.music.MusicLibrary
import io.github.oneandonlybaka.kiolauncher.music.NowPlaying
import io.github.oneandonlybaka.kiolauncher.music.PlaybackControl
import io.github.oneandonlybaka.kiolauncher.music.VideoPause
import io.github.oneandonlybaka.kiolauncher.notify.Gallery
import io.github.oneandonlybaka.kiolauncher.notify.NotificationCenter
import io.github.oneandonlybaka.kiolauncher.photos.PhotoAlbum
import io.github.oneandonlybaka.kiolauncher.photos.PhotoBookmark
import io.github.oneandonlybaka.kiolauncher.photos.PhotoFolder
import io.github.oneandonlybaka.kiolauncher.photos.PhotoFrame
import io.github.oneandonlybaka.kiolauncher.photos.PhotoPlaces
import io.github.oneandonlybaka.kiolauncher.photos.PhotoUploads
import io.github.oneandonlybaka.kiolauncher.player.Squeezelite
import io.github.oneandonlybaka.kiolauncher.sensors.MotionWatch
import io.github.oneandonlybaka.kiolauncher.setup.SetupOffer
import io.github.oneandonlybaka.kiolauncher.setup.SetupServer
import io.github.oneandonlybaka.kiolauncher.sip.CallCommand
import io.github.oneandonlybaka.kiolauncher.sip.CallPhase
import io.github.oneandonlybaka.kiolauncher.sip.CallQuiet
import io.github.oneandonlybaka.kiolauncher.sip.DoorButton
import io.github.oneandonlybaka.kiolauncher.sip.PhoneLink
import io.github.oneandonlybaka.kiolauncher.sleep.Silence
import io.github.oneandonlybaka.kiolauncher.sleep.SleepTimer
import io.github.oneandonlybaka.kiolauncher.timer.TimerCenter
import io.github.oneandonlybaka.kiolauncher.ui.assist.AssistCard
import io.github.oneandonlybaka.kiolauncher.ui.call.WiredCallCard
import io.github.oneandonlybaka.kiolauncher.ui.call.WiredIntercomCard
import io.github.oneandonlybaka.kiolauncher.ui.call.besideTelephone
import io.github.oneandonlybaka.kiolauncher.ui.call.callTiles
import io.github.oneandonlybaka.kiolauncher.ui.call.intercomTiles
import io.github.oneandonlybaka.kiolauncher.ui.clock.TimeFormat
import io.github.oneandonlybaka.kiolauncher.ui.media.CallScene
import io.github.oneandonlybaka.kiolauncher.ui.media.MediaMessage
import io.github.oneandonlybaka.kiolauncher.ui.media.Question
import io.github.oneandonlybaka.kiolauncher.ui.FittingColumn
import io.github.oneandonlybaka.kiolauncher.ui.cardMargin
import io.github.oneandonlybaka.kiolauncher.ui.notify.NotifyCards
import io.github.oneandonlybaka.kiolauncher.ui.notify.OverlayHost
import io.github.oneandonlybaka.kiolauncher.ui.ring.RingCards
import io.github.oneandonlybaka.kiolauncher.ui.theme.KioTheme
import io.github.oneandonlybaka.kiolauncher.weather.Weather
import java.io.File
import java.security.SecureRandom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Process-wide objects shared by the activity and the background service. */
class KioApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val events = MutableSharedFlow<LauncherEvent>(extraBufferCapacity = 16)
    /** What Home Assistant asked to see; the launcher takes it from here once it is in front. */
    val showRequest = MutableStateFlow<ShowCommand?>(null)
    /** What the launcher shows, as long as it is in front. */
    val shownInside = MutableStateFlow(ShownInside())
    val settings by lazy { Settings(this) }
    val secrets by lazy { Secrets(this) }
    val display by lazy { DisplayControl(this, scope) }
    val notifications by lazy {
        NotificationCenter(
            scope = scope,
            onWake = { display.screenOn() },
            onResult = { type, id, action -> bridge.publishNotifyResult(type, id, action) },
            file = File(filesDir, "notifications.json"),
            inCall = { phone.call.value != null },
        )
    }
    val icons by lazy { IconBook { assets.open(IconBook.FILE) } }

    /** What Home Assistant wants to be seen on the clock. */
    val clockItems by lazy { ClockItemCenter(scope, File(filesDir, "clock_items.json"), hasIcon = { icons.outline(it) != null }) }

    /** Pictures and streams that a message names. */
    val media by lazy { HaMedia(settings, secrets) }
    val lock by lazy { LockController(settings, secrets, display, scope, getSharedPreferences("lock_tries", MODE_PRIVATE), inUse = { !behindAnotherApp }) }
    val dimmer by lazy {
        val store = getSharedPreferences("dimmer", MODE_PRIVATE)
        Dimmer(
            settings, display, launcherInFront, scope,
            paused = { alarms.ringing.value != null },
            lux = { bridge.lux },
            remember = { value -> store.edit().apply { if (value == null) remove("before") else putInt("before", value) }.apply() },
            remembered = { store.getInt("before", -1).takeIf { it >= 0 } },
        )
    }
    private val wakeups by lazy { AndroidWakeups(this) }
    private val ringer by lazy { Ringer(this, scope) }
    private val musicAlarm by lazy { MusicAlarm(this, settings, secrets, scope) }
    val music by lazy { MusicLibrary(this, settings, secrets) }
    val alarms: AlarmCenter by lazy {
        AlarmCenter(
            file = File(filesDir, "alarms.json"),
            scope = scope,
            wakeups = wakeups,
            onEvent = { type, alarm -> bridge.publishAlarmEvent(type, alarm) },
            onRing = { wakeForAlarm() },
        )
    }
    /** What alarms can wake with, for Home Assistant to choose from. */
    private val alarmSounds = MutableStateFlow(AlarmSounds(emptyList(), emptyList(), SoundWords("", "", "", "")))
    val timers: TimerCenter by lazy {
        TimerCenter(
            file = File(filesDir, "timers.json"),
            scope = scope,
            wakeups = wakeups,
            onEvent = { type, timer -> bridge.publishTimerEvent(type, timer) },
            onRing = { display.screenOn() },
        )
    }
    private val fullVolume by lazy { FullVolume(this, scope) }
    val sleepTimer: SleepTimer by lazy { SleepTimer(this, scope, wakeups, onEnd = ::fallAsleep) }
    val backup by lazy { BackupFiles(this, settings, secrets, alarms, scope) }
    val nowPlaying by lazy { NowPlaying(settings, secrets, lock.resting, scope) }
    val playback by lazy { PlaybackControl(this, settings, secrets, scope) }
    private val videoPause by lazy { VideoPause(this, settings, launcherInFront, scope) }
    val weather by lazy { Weather(settings, secrets, lock.resting, scope) }
    val photoFolder by lazy { PhotoFolder(this) }
    val photoAlbum by lazy { PhotoAlbum(this, settings, secrets) }
    val photoUploads by lazy { PhotoUploads(this) }
    val photoFrame by lazy { PhotoFrame(PhotoPlaces(photoFolder, photoAlbum, photoUploads), settings.config, PhotoBookmark(this)) }
    val motion by lazy { MotionWatch(this, settings, scope) }
    val assist: AssistController by lazy { AssistController(this, scope, settings, secrets, lock.closed, ownSound, ::soundsNow) }
    val announcer: Announcer by lazy {
        Announcer(
            this, settings, secrets, scope,
            onWake = { display.screenOn() },
            assistantListens = { assist.state.value.visible },
            intercomBusy = { intercomBusy(intercom.call.value) },
            onResult = { item, problem -> bridge.publishAnnounceResult(item, problem) },
        )
    }

    /** Read at the moment of asking: [ownSound] hears of a beginning sound a moment late. */
    private fun soundsNow() = announcer.playing.value || ringer.playing.value || musicAlarm.playing.value || intercomBusy(intercom.call.value)

    private fun intercomBusy(call: IntercomCall?) = call != null && call.phase != IntercomPhase.Over

    /** An announcement, an alarm or its music is sounding, or somebody speaks over the intercom, or was a moment ago: the room still carries it. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val ownSound: StateFlow<Boolean> by lazy {
        combine(announcer.playing, ringer.playing, musicAlarm.playing, intercom.call.map(::intercomBusy)) { sounding -> sounding.any { it } }
            .distinctUntilChanged()
            .transformLatest { sounding ->
                if (!sounding) delay(OWN_SOUND_FADES_MS)
                emit(sounding)
            }
            .stateIn(scope, SharingStarted.Eagerly, false)
    }
    val bridge: HaBridge by lazy {
        HaBridge(this, settings, secrets, events, display, { notifications }, clockItems, lock, alarms, alarmSounds, timers, sleepTimer, assist, dimmer, motion, announcer, scope)
    }

    val phone by lazy { PhoneLink(this, settings, secrets, scope, onRing = { display.screenOn() }) }

    /** Carries the sound of the intercom. */
    val line by lazy { WebRtcLine(this, media) }

    /** The intercom that Home Assistant runs; the telephone is another matter. */
    val intercom: IntercomCenter by lazy {
        IntercomCenter(
            scope = scope,
            line = line,
            file = File(filesDir, "intercom.json"),
            mayAnswer = { answerLocked || !lock.closed.value },
            mayCall = { !lock.closed.value },
            phoneBusy = { phone.call.value != null },
            onRing = { display.screenOn() },
            onEvent = { bridge.publishIntercomEvent(it) },
            onSignal = { partner, description -> bridge.publishIntercomSignal(partner, description) },
            uptime = SystemClock::elapsedRealtime,
        )
    }

    /** Whether calls may be taken while the panel is locked; no until the stored setting is read. */
    @Volatile private var answerLocked = false

    /** Whether calls may be started and answered over MQTT; no until the stored setting is read. */
    @Volatile private var remoteCalls = false

    /** What Home Assistant or a button asks of the telephone. */
    fun call(command: CallCommand) {
        when (command) {
            CallCommand.Answer -> phone.answer()
            CallCommand.HangUp -> phone.hangUp()
            CallCommand.Decline -> phone.decline()
            CallCommand.Hold -> phone.hold(true)
            CallCommand.Resume -> phone.hold(false)
            CallCommand.Swap -> phone.swap()
            is CallCommand.Door -> openDoor(command.button)
            is CallCommand.Dial -> phone.dial(command.number)
            is CallCommand.Keys -> phone.keys(command.keys)
        }
    }

    /** Sends the key tones of the door button called [wanted], or of the first one if no name is given. */
    private fun openDoor(wanted: String?) = scope.launch {
        val config = settings.config.first()
        val buttons = DoorButton.parse(config.sipDoorButtons)
        val button = if (wanted == null) buttons.firstOrNull() else buttons.firstOrNull { it.name.equals(wanted, ignoreCase = true) }
        if (button != null) phone.door(button.keys, config.sipDoorNumber)
    }

    val signature by lazy { SignatureSetup(this, settings, secrets) }

    val setupServer by lazy {
        SetupServer(
            this, settings, secrets, backup, background, photoAlbum, photoUploads, { bridge.status.value }, { phone.status.value },
            { phone.installed.value }, signature, { bridge.signatureCheck.value }, ::setupOffer,
        )
    }

    private fun setupOffer() = SetupOffer(
        tones = Ringer.tones(this).map { it.uri to it.title },
        iconPacks = IconPacks(this).installed().map { it.packageName to it.label },
        sensors = bridge.sensorCatalog(),
        hasLight = bridge.sensorCaps.light,
        hasProximity = bridge.sensorCaps.proximity,
        hasCamera = motion.available,
        hasPattern = lock.hasPattern,
        hasPhone = phone.installed.value,
        hasIntercom = line.available,
        brokerCertificate = (bridge.status.value as? MqttStatus.Failed)?.certificate,
        phoneCertificate = phone.certificate.value,
        hasMicrophonePermission = assist.hasMicrophone,
        hasCameraPermission = motion.hasPermission,
    )

    /** True while the launcher itself is in front; then it shows messages itself instead of in an overlay. */
    val launcherInFront = MutableStateFlow(false)

    /** Something else was opened over the launcher; not so while only the display is dark. */
    @Volatile private var behindAnotherApp = true

    fun setLauncherInFront(inFront: Boolean) {
        // Going dark takes the launcher from the front as well, but by then the tablet is no longer awake.
        if (inFront) behindAnotherApp = false
        else if (getSystemService(PowerManager::class.java).isInteractive) behindAnotherApp = true
        launcherInFront.value = inFront
        homeReturn.note(!behindAnotherApp)
    }
    private lateinit var homeReturn: HomeReturn
    private val overlay by lazy { OverlayHost(this) }
    val background by lazy { BackgroundStore(this, settings, events, scope) }

    override fun onCreate() {
        super.onCreate()
        homeReturn = HomeReturn(this)
        scope.launch {
            settings.pinHomeAssistantOnce()
            ensureDeviceIdentity()
            display.start()
            watchTimeFormat()
            ScreenTimeout(this@KioApp, settings, scope).start()
            lock.start()
            dimmer.start()
            alarms.start()
            watchAlarmSounds()
            timers.start()
            sleepTimer.check()
            watchRinging()
            wakeByAllMeans()
            if (settings.config.first().playerAutostart) Squeezelite.start(this@KioApp)
            watchAlarmBrightness()
            watchClockChanges()
            assist.start()
            announcer.start()
            bridge.start()
            KioAccessibilityService.onForeground = ::onForegroundApp
            guardAndroidWhileLocked()
            comeToFrontWhenLocking()
            launch(Dispatchers.Main) { homeReturn.comeBack() }
            background.start()
            watchOverlay()
            motion.start()
            dismissKeyguardWhenDisplayComesOn()
            phone.start()
            takeCallCommands()
            runIntercom()
            keepDisplayOnDuringCalls()
            quietenOtherSoundDuringCalls()
            endMessagesWithTheCall()
            publishCallStates()
            nowPlaying.start()
            videoPause.start()
            weather.start()
            tidyPhotos()
            bringRequestedPagesToFront()
            reportShownPage()
            wakeOnProximity()
            wakeOnMotion()
        }
    }

    /** Of photos that are not shown any more nothing stays behind: neither those kept from an album nor the access to a folder. */
    private fun tidyPhotos() = scope.launch {
        photoUploads.tidy()
        settings.config.map { it.photoFolder }.distinctUntilChanged().collect { folder ->
            photoAlbum.keepOnly(folder)
            photoFolder.keepOnly(folder)
        }
    }

    /** Read before the first alarm is announced, or its sound would for a moment be one that is not on offer. */
    private suspend fun watchAlarmSounds() {
        alarmSounds.value = readAlarmSounds(music.offered.first())
        scope.launch { music.offered.collect { alarmSounds.value = readAlarmSounds(it) } }
        scope.launch { music.keepCurrent() }
    }

    /** Home Assistant shows names in the tablet's language, those of the alarm sounds too. */
    fun languageChanged() {
        scope.launch {
            alarmSounds.value = readAlarmSounds(music.offered.first())
            bridge.languageChanged()
        }
    }

    private suspend fun readAlarmSounds(music: List<AlarmMusic>): AlarmSounds = withContext(Dispatchers.IO) {
        val words = SoundWords(
            defaultTone = getString(R.string.tone_default),
            ownFile = getString(R.string.tone_file),
            radio = getString(R.string.music_radio),
            playlist = getString(R.string.music_playlist),
        )
        AlarmSounds(Ringer.tones(this@KioApp), music, words)
    }

    /** The tablet needs an id for its topics and a name for Home Assistant before anything is announced. */
    private suspend fun ensureDeviceIdentity() {
        settings.update { config ->
            config.copy(
                deviceId = config.deviceId.takeIf(Topics::isValidDeviceId) ?: newDeviceId(),
                deviceName = config.deviceName.ifBlank { Build.MODEL },
            )
        }
        // Signatures are asked for from the first start, so the key has to be there for the file Home Assistant needs.
        if (settings.config.first().signedOnly && !signature.hasKey) signature.newKey()
    }

    private fun newDeviceId(): String {
        val random = SecureRandom()
        return String(CharArray(DEVICE_ID_LENGTH) { DEVICE_ID_ALPHABET[random.nextInt(DEVICE_ID_ALPHABET.length)] })
    }

    /** 12 or 24 hours: read now, and again whenever it is changed in Android's settings. */
    private fun watchTimeFormat() {
        TimeFormat.refresh(this)
        contentResolver.registerContentObserver(
            AndroidSettings.System.getUriFor(AndroidSettings.System.TIME_12_24), false,
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) = TimeFormat.refresh(this@KioApp)
            },
        )
    }

    /** The clock was set or the time zone changed: work out again what is due when. */
    private fun watchClockChanges() {
        val timeChanged = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
        }
        registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                alarms.check()
                timers.check()
                if (intent.action == Intent.ACTION_TIME_CHANGED) {
                    clockItems.followClock()
                    bridge.clockChanged()
                }
            }
        }, timeChanged)
    }

    /**
     * The launcher comes to the front when it locks behind another app: after the idle time, or when it starts anew
     * after an update. As device owner it pins itself while locked, which Android allows only to what is in front;
     * without, the lock guard would otherwise lie over the other app and drop every touch, with no way back to the
     * pattern. A device owner and an accessibility service may start an activity from the background.
     */
    private fun comeToFrontWhenLocking() = scope.launch(Dispatchers.Main) {
        lock.locked.collect { locked ->
            if (locked && !launcherInFront.value) bringLauncherToFront()
        }
    }

    /** Locked without device owner rights: nothing of Android's own may be touched meanwhile. */
    private fun guardAndroidWhileLocked() = scope.launch(Dispatchers.Main) {
        combine(lock.locked, KioAccessibilityService.connected) { locked, service -> locked && service }
            .distinctUntilChanged()
            .collect { up ->
                LockGuard.set(up)
                // The service may connect after the lock, when the first try to come to the front was still refused.
                if (up && !launcherInFront.value) bringLauncherToFront()
            }
    }

    /** The display came on while another app is in front: Android's lock screen without a PIN goes away by itself. */
    private fun dismissKeyguardWhenDisplayComesOn() = scope.launch(Dispatchers.Main) {
        var wasOn = display.state.value.on
        display.state.collect { state ->
            if (state.on && !wasOn && !launcherInFront.value && UnlockActivity.needed(this@KioApp)) UnlockActivity.start(this@KioApp)
            wasOn = state.on
        }
    }

    /** Hands what Home Assistant asks of the telephone to [call], unless the tablet does not allow it. */
    private fun takeCallCommands() {
        scope.launch { settings.config.collect { remoteCalls = it.sipRemoteCalls } }
        bridge.onCallCommand = { payload ->
            val command = CallCommand.parse(payload)
            // Decided here and now, so that commands keep the order they arrived in.
            when {
                command == null -> "not a command for the telephone"
                else -> {
                    if (CallCommand.allowedOverMqtt(command, remoteCalls)) call(command)
                    // Whether the switch is on is not told: where it decides, there is no answer at all.
                    if (CallCommand.allowedOverMqtt(command, callsAllowed = false)) null else HaBridge.UNTOLD
                }
            }
        }
    }

    private fun runIntercom() {
        val sound = RingSound(this, scope)
        scope.launch {
            settings.config.collect {
                answerLocked = it.sipAnswerLocked
                // Without signatures anybody at the broker could ring under any name.
                intercom.configure(it.intercomEnabled && it.signedOnly && line.available)
            }
        }
        bridge.onIntercomCommand = intercom::handle
        scope.launch {
            var before: IntercomCall? = null
            intercom.call.collect {
                if (it?.phase == IntercomPhase.Active && it.id == before?.id && it.partners.size > before!!.partners.size) sound.joined()
                before = it
                sound.ring(it?.phase == IntercomPhase.Ringing)
                sound.knock(it?.phase == IntercomPhase.Active && it.other?.phase == IntercomPhase.Ringing)
                bridge.setState(Keys.INTERCOM, (it?.phase ?: IntercomPhase.Over).id)
                if (it != null) dimmer.touched()
            }
        }
        // One microphone and one loudspeaker: whoever takes or makes a telephone call has left the intercom.
        scope.launch {
            phone.call.collect {
                if (it != null && it.phase != CallPhase.Ringing) {
                    intercom.stop()
                }
            }
        }
    }

    /** Whether there is a call, over the telephone or the intercom. */
    private val calling by lazy { combine(phone.call, intercom.call) { call, other -> call != null || intercomBusy(other) }.distinctUntilChanged() }

    /**
     * While a call rings or goes on the display stays on, also above another app, where
     * Android would otherwise switch it off after its own time.
     */
    private fun keepDisplayOnDuringCalls() = scope.launch(Dispatchers.Main) {
        @Suppress("DEPRECATION")
        val awake = getSystemService(PowerManager::class.java).newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
            "kiolauncher:call",
        ).apply { setReferenceCounted(false) }
        calling.collect { if (it) awake.acquire(CALL_AWAKE_LIMIT_MS) else if (awake.isHeld) awake.release() }
    }

    /** Messages that were meant for the call only go with it. */
    private fun endMessagesWithTheCall() = scope.launch {
        var calling = false
        phone.call.collect {
            if (calling && it == null) notifications.callEnded()
            calling = it != null
        }
    }

    /** Other sound gives way for as long as there is a call, from the first ring on. */
    private fun quietenOtherSoundDuringCalls() = scope.launch {
        val quiet = CallQuiet(this@KioApp, settings, secrets)
        var quietened = false
        calling.collect {
            if (it != quietened) {
                quietened = it
                if (it) quiet.begin() else quiet.end()
            }
        }
    }

    /** Tells Home Assistant what the telephone is doing. */
    private fun publishCallStates() {
        scope.launch {
            phone.call.collect {
                bridge.setState(Keys.CALL, if (it?.held == true) "held" else it?.phase?.id ?: "idle")
                // Who knocks or waits on hold behind the call, as "waiting: Name" or "held: Name".
                val other = it?.other?.let { other ->
                    (if (other.phase == CallPhase.Ringing) "waiting: " else "held: ") + other.name.ifBlank { "?" }
                }
                bridge.setState(Keys.CALL_OTHER, other ?: "none")
                bridge.setState(Keys.CALLER, it?.name.orEmpty())
                // Speaking needs a bright panel, whatever the dimmer was doing.
                if (it != null) dimmer.touched()
            }
        }
        scope.launch { phone.status.collect { bridge.setState(Keys.PHONE, it.id) } }
    }

    /** Home Assistant wants a page in front: display on, launcher forward, the activity does the rest. */
    private fun bringRequestedPagesToFront() = scope.launch {
        events.collect { event ->
            if (event is LauncherEvent.Show) {
                showRequest.value = event.command
                // Going back must not push the launcher in front of an app somebody opened meanwhile.
                if (event.command.page != ShowPage.Back) display.bringToFront()
            }
        }
    }

    private fun reportShownPage() = scope.launch {
        combine(shownInside, launcherInFront, display.state) { inside, inFront, display ->
            inside.seen(display.on, inFront) to inside.view
        }.distinctUntilChanged().collectLatest { (page, view) ->
            // One change passes through several states, e.g. behind another app on the way to dark.
            delay(SHOWN_SETTLE_MS)
            bridge.setState(Keys.PAGE, page.id)
            bridge.setState(Keys.DASHBOARD_VIEW, view)
        }
    }

    private fun wakeOnProximity() = scope.launch {
        bridge.near.collect { if (settings.config.first().proximityWake) wakeDisplay() }
    }

    /** Someone moves in front of the panel: display on, and bright again if it was dimmed. */
    private fun wakeOnMotion() = scope.launch {
        motion.moves.collect { if (settings.config.first().motionWake) wakeDisplay() }
    }

    private fun wakeDisplay() {
        if (!display.state.value.on) display.screenOn()
        dimmer.touched()
    }

    /** True while an alarm or a timer is ringing. */
    private val ringingNow by lazy {
        combine(alarms.ringing, timers.timers) { alarm, list -> alarm != null || list.any { it.ringing } }
    }

    /** Plays the sound for as long as something rings: the alarm's own sound, or the one chosen for timers. */
    private fun watchRinging() = scope.launch {
        // An alarm with music: Music Assistant plays, the tone stays silent unless the music does not come.
        launch {
            combine(alarms.ringing, alarms.insisting, ::Pair).collect { (alarm, insisting) ->
                if (alarm?.music != null && !insisting) musicAlarm.start(alarm) else musicAlarm.stop()
            }
        }
        combine(alarms.ringing, timers.timers, settings.config, musicAlarm.failed, alarms.insisting) { alarm, list, config, musicFailed, insisting ->
            when {
                alarm != null && alarm.music != null && !musicFailed && !insisting -> if (list.any { it.ringing }) config.timerTone to 0 else null
                alarm != null -> alarm.tone to ALARM_RAMP_SECONDS
                list.any { it.ringing } -> config.timerTone to 0
                else -> null
            }
        }.distinctUntilChanged().collect { sound ->
            if (sound == null) ringer.stop() else ringer.start(sound.first, sound.second)
        }
    }

    /** Nobody answered the alarm: its volume all the way up and the display bright, until somebody does. */
    private fun wakeByAllMeans() = scope.launch {
        alarms.insisting.collect { insisting ->
            if (insisting) {
                fullVolume.begin()
                if (brightnessBeforeAlarm == null) brightnessBeforeAlarm = display.state.value.brightness
                display.screenOn()
                display.setBrightness(FULL_BRIGHTNESS, INSIST_FADE_SECONDS)
            } else {
                fullVolume.end()
            }
        }
    }

    /**
     * The sleep timer has run out: silence, and away from the app that was playing. An app that is
     * in front keeps the display on, the launcher lets it go dark.
     */
    private fun fallAsleep() {
        scope.launch {
            silence.fall(player = alarms.ringing.value?.music == null)
            if (!behindAnotherApp || launcherInFront.value) return@launch
            val start = if (settings.config.first().mode == Mode.Wall) ShowPage.Dashboard else ShowPage.Apps
            showRequest.value = ShowCommand(start)
            // Without lighting a display that is dark already.
            bringLauncherToFront()
        }
    }

    private val silence by lazy { Silence(this, settings, secrets) }

    /** An alarm goes off: display on, or kept on; if it was off, start dark and brighten slowly. */
    private fun wakeForAlarm() {
        val before = display.state.value
        if (!before.on) {
            if (brightnessBeforeAlarm == null) brightnessBeforeAlarm = before.brightness
            display.setBrightness(WAKE_START_PERCENT)
            display.screenOn()
            val target = if (alarms.insisting.value) FULL_BRIGHTNESS else before.brightness.coerceAtLeast(WAKE_MIN_PERCENT)
            display.setBrightness(target, WAKE_FADE_SECONDS)
        } else {
            display.screenOn()
        }
    }

    /** The brightness the display had before an alarm brightened it; put back once the alarm is answered. */
    @Volatile private var brightnessBeforeAlarm: Int? = null

    private fun watchAlarmBrightness() = scope.launch {
        alarms.ringing.collect { alarm ->
            if (alarm == null) brightnessBeforeAlarm?.let {
                brightnessBeforeAlarm = null
                display.setBrightness(it)
            }
        }
    }

    /** Shows waiting messages and whatever rings above other apps whenever the launcher is not in front. */
    private fun watchOverlay() = scope.launch(Dispatchers.Main) {
        combine(notifications.messages, ringingNow, launcherInFront, assist.state, combine(phone.call, intercom.call, KioAccessibilityService.connected, ::Triple)) { messages, ringing, inFront, assistant, (telephone, talk, service) ->
            // [service] is not read below, but the cards have to be opened anew when it comes or goes.
            listOf(Gallery.outsideCall(messages).isNotEmpty() || assistant.visible || telephone != null || talk != null, ringing, inFront, service)
        }.distinctUntilChanged().collect { (hasMessages, ringing, inFront) ->
            if (inFront || !(hasMessages || ringing)) {
                overlay.hide()
                return@collect
            }
            val shown = overlay.show { OverlayCards() }
            // No way to draw over other apps: whatever rings must still be reachable.
            if (!shown && ringing) bringLauncherToFront()
        }
    }

    /** The call, the assistant, whatever rings and the waiting messages, as they are shown above another app. */
    @Composable
    private fun OverlayCards() {
        val look by settings.config.collectAsState(initial = null)
        KioTheme(look?.colorTheme ?: ColorTheme.Ocean, look?.accentColor.orEmpty()) {
            val messages by notifications.messages.collectAsState()
            val alarm by alarms.ringing.collectAsState()
            val timerList by timers.timers.collectAsState()
            val assistant by assist.state.collectAsState()
            val calling by phone.call.collectAsState()
            // Not while it is still open whether the launcher is locked: [LockController.closed].
            val closed by lock.closed.collectAsState()
            val canAnswer = look?.sipAnswerLocked == true || !closed
            // The pattern is drawn in the launcher itself.
            val onUnlock = ::bringLauncherToFront.takeIf { closed }
            val active = display.state.collectAsState().value.on
            val speaking by intercom.call.collectAsState()
            val door = besideTelephone(speaking, telephone = calling != null)
            val tiles = callTiles(this@KioApp, look, calling, messages) + intercomTiles(this@KioApp, door.takeIf { calling == null })
            val front = Gallery.front(messages, inCall = calling != null)
            val question = if (calling != null) Gallery.question(messages) else null
            val alarmCards: @Composable () -> Unit = {
                RingCards(
                    alarm = alarm,
                    timers = timerList.filter { it.ringing },
                    onSnooze = alarms::snooze,
                    onDismiss = alarms::dismiss,
                    onTimerStop = timers::stop,
                    onTimerPlus = { timers.add(it, TIMER_EXTRA_MS) },
                )
            }
            val whole = tiles.isNotEmpty() || front != null
            SideEffect { overlay.cover(whole) }
            if (tiles.isNotEmpty()) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = CALL_SCRIM_ALPHA)).pointerInput(Unit) {}) {
                    CallScene(this@KioApp, tiles, question, active) {
                        WiredCallCard(this@KioApp, look, calling, canAnswer, canCall = !closed, onUnlock)
                        WiredIntercomCard(this@KioApp, door, canAnswer, canCall = !closed, onUnlock.takeIf { calling == null })
                        // In the same column, so that it cannot cover the button that hangs up.
                        alarmCards()
                    }
                }
            } else if (front != null) {
                MediaMessage(this@KioApp, front, active)
            }
            // Where the window covers everything the cards keep to their corner, as they do without pictures.
            Box(if (whole) Modifier.fillMaxSize() else Modifier, contentAlignment = Alignment.TopEnd) {
                // The window that is only as large as its cards has no height of its own, without which nothing can scroll.
                val height = LocalConfiguration.current.screenHeightDp.dp
                FittingColumn(Modifier.heightIn(max = height).padding(cardMargin()), 16.dp, Alignment.Start) {
                    if (tiles.isEmpty()) {
                        WiredCallCard(this@KioApp, look, calling, canAnswer, canCall = !closed, onUnlock)
                        WiredIntercomCard(this@KioApp, door, canAnswer, canCall = !closed, onUnlock.takeIf { calling == null })
                        question?.let { Question(this@KioApp, it) }
                    }
                    AssistCard(assistant, onCancel = assist::cancel)
                    if (tiles.isEmpty()) alarmCards()
                    // During a call they wait, as they do in the launcher: they would take the room of its buttons.
                    if (calling == null && door == null) NotifyCards(
                        messages = Gallery.cards(messages, inCall = false),
                        onAnswer = notifications::answer,
                        onDismiss = notifications::dismiss,
                    )
                }
            }
        }
    }

    private fun bringLauncherToFront() {
        runCatching {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun onForegroundApp(pkg: String) {
        if (pkg in TRANSIENT_PACKAGES) return
        bridge.setState(Keys.FOREGROUND_APP, pkg)
        videoPause.cameToFront(pkg)
        // An app may open over the launcher in the dark, for instance with the camera key. The launcher hears nothing of
        // it then, as it has left the front already. A keyboard is no such app: the launcher stays in front beneath it.
        val awake = getSystemService(PowerManager::class.java).isInteractive
        if (awake && pkg != packageName && !launcherInFront.value) {
            behindAnotherApp = true
            homeReturn.note(false)
        }
        // Without device owner rights this is what keeps the lock in place:
        // whatever else comes to the front while locked, the launcher goes back on top.
        if (lock.locked.value && pkg != packageName) bringLauncherToFront()
    }

    private companion object {
        const val CALL_SCRIM_ALPHA = 0.7f
        /** System surfaces that pop up over the current app without replacing it. */
        const val OWN_SOUND_FADES_MS = 1_500L

        val TRANSIENT_PACKAGES = setOf("com.android.systemui", "android")
        const val ALARM_RAMP_SECONDS = 20
        const val SHOWN_SETTLE_MS = 300L
        const val WAKE_START_PERCENT = 5
        const val WAKE_MIN_PERCENT = 40
        const val WAKE_FADE_SECONDS = 30.0
        const val FULL_BRIGHTNESS = 100
        const val INSIST_FADE_SECONDS = 10.0
        const val DEVICE_ID_ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789"
        const val DEVICE_ID_LENGTH = 8

        /** Longest time the display is held on for one call, should its end never be reported. */
        const val CALL_AWAKE_LIMIT_MS = 60 * 60 * 1000L

        /** What the "plus" button on a ringing timer adds. */
        const val TIMER_EXTRA_MS = 60_000L
    }
}
