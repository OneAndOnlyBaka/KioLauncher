// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.settings

import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.alarm.Tone
import io.github.oneandonlybaka.kiolauncher.apps.IconPack
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.Plaintext
import io.github.oneandonlybaka.kiolauncher.device.ControlTier
import io.github.oneandonlybaka.kiolauncher.lock.LockController
import io.github.oneandonlybaka.kiolauncher.media.DoorCameraAddress
import io.github.oneandonlybaka.kiolauncher.mqtt.MqttStatus
import io.github.oneandonlybaka.kiolauncher.mqtt.SensorCaps
import io.github.oneandonlybaka.kiolauncher.sip.PhoneStatus
import io.github.oneandonlybaka.kiolauncher.ui.about.LicensesScreen
import io.github.oneandonlybaka.kiolauncher.ui.home.DeviceStatus
import io.github.oneandonlybaka.kiolauncher.ui.home.ScreenBackground
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

/** How long after the last key a text is taken over. */
private const val TYPING_PAUSE_MS = 1500L

/** From this width on there is room for the menu beside the section. */
private val TWO_PANE_MIN_WIDTH = 720.dp
private val MENU_WIDTH = 250.dp
private val PANE_MAX_WIDTH = 720.dp

/** The areas of the settings, in the order of the menu. */
internal enum class Section(@param:StringRes val title: Int) {
    Connection(R.string.settings_connection),
    Home(R.string.settings_home),
    Rest(R.string.rest_screen),
    Display(R.string.settings_display),
    Lock(R.string.settings_lock),
    Sound(R.string.settings_sound),
    Phone(R.string.phone),
    Device(R.string.settings_device),
}

/** The areas the menu offers. The telephone is an app of its own; without it there is nothing to set. */
internal fun sectionsShown(phoneInstalled: Boolean): List<Section> = Section.entries.filter { it != Section.Phone || phoneInstalled }

/**
 * @param hasMqttPassword whether a broker password is stored (it is never shown).
 * @param onSave new settings, and the new broker password or null to keep the stored one. Called
 *   by itself whenever something was changed; there is no Save button.
 */
@Composable
fun SettingsScreen(
    config: Config,
    hasMqttPassword: Boolean,
    hasHaToken: Boolean,
    mqttStatus: MqttStatus,
    onImportImage: (Uri, done: (Boolean) -> Unit) -> Unit,
    device: DeviceStatus,
    onRemoveDeviceOwner: () -> Unit,
    onSave: (Config, TypedSecrets, before: Config) -> Unit,
    onBack: () -> Unit,
    lock: LockController,
    tones: List<Tone>,
    sensors: List<Pair<String, String>>,
    hasFrontCamera: Boolean,
    iconPacks: List<IconPack> = emptyList(),
    caps: SensorCaps,
) {
    // The form holds its own copy of every value while it is open. When Home Assistant changes a
    // setting meanwhile, the form is built anew from what is stored; the area and how far it was
    // scrolled are kept out here so that nothing jumps.
    var generation by remember { mutableStateOf(0) }
    var rebuiltFor by remember { mutableStateOf<Config?>(null) }
    val section = rememberSaveable { mutableStateOf(Section.Connection) }
    val scrolls = remember { mutableMapOf<Section, ScrollState>() }
    val backupNotice = remember { BackupNotice() }
    val phoneInstalled by kioApp().phone.installed.collectAsStateWithLifecycle()
    val sections = sectionsShown(phoneInstalled)
    // The telephone app was removed while its area was open.
    LaunchedEffect(sections) { if (section.value !in sections) section.value = Section.Connection }
    key(generation) {
        SettingsForm(
            config, hasMqttPassword, hasHaToken, mqttStatus, onImportImage, device, onRemoveDeviceOwner, onSave, onBack,
            lock, tones, sensors, hasFrontCamera, iconPacks, caps, sections, section, backupNotice,
            scroll = scrolls.getOrPut(section.value) { ScrollState(0) },
            // Once for each stored state at most: a value the form cannot show as it is stored
            // would otherwise have it rebuilt over and over.
            onStale = {
                if (config != rebuiltFor) {
                    rebuiltFor = config
                    generation++
                }
            },
        )
    }
}

@Composable
private fun SettingsForm(
    config: Config,
    hasMqttPassword: Boolean,
    hasHaToken: Boolean,
    mqttStatus: MqttStatus,
    onImportImage: (Uri, done: (Boolean) -> Unit) -> Unit,
    device: DeviceStatus,
    onRemoveDeviceOwner: () -> Unit,
    onSave: (Config, TypedSecrets, before: Config) -> Unit,
    onBack: () -> Unit,
    lock: LockController,
    tones: List<Tone>,
    sensors: List<Pair<String, String>>,
    hasFrontCamera: Boolean,
    iconPacks: List<IconPack>,
    caps: SensorCaps,
    sections: List<Section>,
    sectionState: MutableState<Section>,
    backupNotice: BackupNotice,
    scroll: ScrollState,
    onStale: () -> Unit,
) {
    val form = rememberSettingsFormState(config, lock)
    val app = kioApp()
    var editing by remember { mutableStateOf(false) }
    AutoSave(form, config, editing, onSave, onStale)

    var section by sectionState
    val phoneStatus by app.phone.status.collectAsStateWithLifecycle()
    val phoneNeedsSetup by app.phone.needsSetup.collectAsStateWithLifecycle()
    // Commands that need no signature, or a key Home Assistant has not shown yet, are open ends like an unencrypted connection.
    val unsigned = config.mqttHost.isNotBlank() && !(config.signedOnly && config.signatureChecked)
    val attention = sectionsNeedingAttention(mqttStatus, Plaintext.wanted(config).isNotEmpty() || unsigned, device, form.sipEnabled, phoneStatus, phoneNeedsSetup,
        lockInUse = form.lockEnabled && form.hasPattern,
    )

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .background(ScreenBackground)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .padding(horizontal = 32.dp),
        ) {
            Header(onBack)
            MenuAndPane(sections, section, attention, onSelect = { section = it }) { paneModifier ->
                SectionPane(section, scroll, onEditing = { editing = it }, paneModifier) {
                    when (section) {
                        Section.Connection -> ConnectionSection(form, mqttStatus, hasMqttPassword, hasHaToken, config.deviceId)
                        Section.Home -> HomeSection(form, iconPacks, onImportImage)
                        Section.Rest -> RestSection(form)
                        Section.Display -> DisplaySection(form, caps, hasFrontCamera)
                        Section.Lock -> LockSection(form, lock, device.tier, phoneInstalled = Section.Phone in sections)
                        Section.Sound -> SoundSection(form, tones, app)
                        Section.Phone -> PhoneSection(form, config, app.phone, app.secrets)
                        Section.Device -> DeviceSection(form, device, sensors, hasFrontCamera, onRemoveDeviceOwner) { BackupPart(config, backupNotice) }
                    }
                }
            }
        }
        if (form.showLicenses) LicensesScreen(onBack = { form.showLicenses = false })
        if (form.showTimerTonePicker) TimerTonePickerOverlay(form, tones)
        if (form.showPatternSetup || form.showRecoverySetup) PatternSetupOverlay(form, lock)
    }
}

/**
 * Takes over what the form says. There is no Save button: a change is taken over at once, text a
 * moment after the last key.
 *
 * @param editing whether a field of the form has the focus.
 * @param onStale the stored settings changed from outside and the form shows something else.
 */
@Composable
private fun AutoSave(
    form: SettingsFormState,
    config: Config,
    editing: Boolean,
    onSave: (Config, TypedSecrets, before: Config) -> Unit,
    onStale: () -> Unit,
) {
    // Measured against the stored settings this form knows, not against the latest: what a restored
    // backup or Home Assistant changes is not something entered here, and must not be answered by
    // writing the whole form back over it.
    var known by remember { mutableStateOf(config) }
    val draft = form.draft(known)
    var sent by remember { mutableStateOf(draft) }
    var sentPassword by remember { mutableStateOf<String?>(null) }
    var sentToken by remember { mutableStateOf<String?>(null) }
    var sentSipPassword by remember { mutableStateOf("") }
    var sentCameraPasswords by remember { mutableStateOf(emptyMap<Int, String>()) }
    val newPassword = form.mqttPassword.takeIf { form.mqttPasswordEdited && it != sentPassword }
    val newToken = form.haToken.takeIf { form.haTokenEdited && it != sentToken }
    val newSipPassword = form.sipPassword.takeIf { it.isNotEmpty() && it != sentSipPassword }
    // With another server the stored one is dropped, see HomeViewModel.saveSettings; what still stands in the field is meant for the new one.
    // Beside an address that is not finished it waits, or it would be stored for the camera before.
    val newCameraPasswords = form.doorPasswords.filter { (slot, password) ->
        val otherCamera = !DoorCameraAddress.sameServer(sent.door(slot).camera, draft.door(slot).camera)
        form.doors.any { it.slot == slot && it.cameraValid } && (password != sentCameraPasswords[slot] || otherCamera)
    }
    val typed = TypedSecrets(newPassword, newToken, newSipPassword, newCameraPasswords)
    val pending = draft != sent || typed != TypedSecrets()
    val commit by rememberUpdatedState {
        if (pending) {
            if (newSipPassword != null) sentSipPassword = newSipPassword
            sentCameraPasswords = sentCameraPasswords + newCameraPasswords
            if (newPassword != null) sentPassword = newPassword
            if (newToken != null) sentToken = newToken
            val before = sent
            sent = draft
            onSave(form.draft(config), typed, before)
        }
    }
    LaunchedEffect(draft, form.mqttPassword, form.haToken, form.sipPassword, form.doorPasswords, editing, form.mqttTopicTyping) {
        if (editing) delay(TYPING_PAUSE_MS)
        // Half a prefix would announce the tablet in Home Assistant under that name.
        if (form.mqttTopicTyping) awaitCancellation()
        commit()
    }
    // Leaving the settings in the middle of typing keeps what was typed.
    DisposableEffect(Unit) { onDispose { commit() } }
    // The stored settings changed and it was not this form that changed them: show what is stored.
    // Not while something typed here is still waiting to be saved; that would throw it away.
    LaunchedEffect(config) {
        if (config != known) {
            known = config
            if (!pending) {
                sent = form.draft(config)
                if (config != sent) onStale()
            }
        }
    }
}

/** Passwords and token typed anew; null for what stays as it is stored. */
data class TypedSecrets(
    val mqttPassword: String? = null,
    val haToken: String? = null,
    val sipPassword: String? = null,
    /** By the place of the door; without an entry the stored one stays. */
    val doorCameraPasswords: Map<Int, String> = emptyMap(),
) {
    /** Not the secrets themselves, wherever this ends up in a message. */
    override fun toString() = "TypedSecrets"
}

/** The sections in which something is missing or failing; they get a dot in the menu. */
internal fun sectionsNeedingAttention(
    mqttStatus: MqttStatus,
    plaintext: Boolean,
    device: DeviceStatus,
    phoneEnabled: Boolean,
    phoneStatus: PhoneStatus,
    phoneNeedsSetup: Boolean,
    lockInUse: Boolean = false,
): Set<Section> = buildSet {
    // Unencrypted connections stay marked while they are allowed too: it is a state to get out of.
    if (mqttStatus is MqttStatus.Failed || plaintext) add(Section.Connection)
    if (device.tier == ControlTier.None || !device.canSetBrightness || device.systemLockSecure) add(Section.Device)
    // Some systems switch the accessibility service off after an update: the lock then holds the launcher only.
    if (lockInUse && device.tier == ControlTier.None) add(Section.Lock)
    val phoneTroubled = phoneNeedsSetup || phoneStatus is PhoneStatus.Failed
    if (phoneEnabled && phoneTroubled) add(Section.Phone)
}

@Composable
private fun Header(onBack: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 20.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onBack) {
            Text("‹  " + stringResource(R.string.back), style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.width(16.dp))
        Text(
            stringResource(R.string.settings),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
    }
}

/** @param pane the chosen section, to be laid out with the modifier it is given. */
@Composable
private fun MenuAndPane(
    sections: List<Section>,
    selected: Section,
    attention: Set<Section>,
    onSelect: (Section) -> Unit,
    pane: @Composable (Modifier) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Room for two columns on a tablet in landscape; in portrait the menu lies across the top.
        if (maxWidth >= TWO_PANE_MIN_WIDTH) {
            Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                Column(
                    Modifier
                        .width(MENU_WIDTH)
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    MenuEntries(sections, selected, attention, Modifier.fillMaxWidth(), onSelect)
                }
                pane(Modifier.weight(1f))
            }
        } else {
            Column {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    MenuEntries(sections, selected, attention, Modifier, onSelect)
                }
                pane(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MenuEntries(
    sections: List<Section>,
    selected: Section,
    attention: Set<Section>,
    entryModifier: Modifier,
    onSelect: (Section) -> Unit,
) {
    for (entry in sections) {
        MenuEntry(stringResource(entry.title), entry == selected, entry in attention, entryModifier) { onSelect(entry) }
    }
}

@Composable
private fun MenuEntry(text: String, selected: Boolean, attention: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
        )
        if (attention) {
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.error, CircleShape))
        }
    }
}

/**
 * The scrolling column a section stands in.
 *
 * @param onEditing whether a field in it has the focus; a text is not taken over while it is typed.
 */
@Composable
private fun SectionPane(
    section: Section,
    scroll: ScrollState,
    onEditing: (Boolean) -> Unit,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    key(section) {
        Column(
            modifier
                .widthIn(max = PANE_MAX_WIDTH)
                .onFocusChanged { onEditing(it.hasFocus) }
                .focusGroup()
                .verticalScroll(scroll)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            content()
            Spacer(Modifier.padding(12.dp))
        }
    }
}
