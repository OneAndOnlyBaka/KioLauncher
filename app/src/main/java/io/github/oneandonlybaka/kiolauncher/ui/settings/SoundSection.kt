// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.KioApp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.alarm.Tone
import io.github.oneandonlybaka.kiolauncher.assist.wake.WakeWord
import io.github.oneandonlybaka.kiolauncher.player.Squeezelite
import io.github.oneandonlybaka.kiolauncher.ui.clock.TonePicker
import io.github.oneandonlybaka.kiolauncher.ui.clock.toneTitle

/** The voice assistant, the music player and the sound of the timers. */
@Composable
internal fun SoundSection(form: SettingsFormState, tones: List<Tone>, app: KioApp) {
    SectionTitle(stringResource(R.string.assist))
    Hint(stringResource(R.string.assist_hint))
    Assist(form)

    SectionTitle(stringResource(R.string.intercom))
    Hint(stringResource(R.string.intercom_hint))
    Intercom(form, app)

    SectionTitle(stringResource(R.string.player))
    Player(autostart = form.playerAutostart, onAutostart = { form.playerAutostart = it })
    OutlinedTextField(
        value = form.playerEntity,
        onValueChange = { form.playerEntity = it },
        singleLine = true,
        isError = !form.playerEntityValid,
        label = { Text(stringResource(R.string.assist_player_entity)) },
        supportingText = { Text(stringResource(R.string.assist_player_entity_hint)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth(),
    )

    SectionTitle(stringResource(R.string.timers))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            stringResource(R.string.timer_tone),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        OutlinedButton(onClick = { form.showTimerTonePicker = true }) { Text(toneTitle(form.timerTone, tones)) }
    }
}

@Composable
private fun Assist(form: SettingsFormState) {
    SwitchRow(stringResource(R.string.assist_enable), form.assistEnabled) { form.assistEnabled = it }
    if (form.assistEnabled) {
        SwitchRow(stringResource(R.string.assist_wake_word), form.assistWakeWord) { form.assistWakeWord = it }
        if (form.assistWakeWord) WakeWordChoice(form)
        SwitchRow(stringResource(R.string.assist_echo_cancel), form.assistEchoCancel) { form.assistEchoCancel = it }
        Hint(stringResource(R.string.assist_echo_cancel_hint))
    }
}

@Composable
private fun Intercom(form: SettingsFormState, app: KioApp) {
    val possible = remember { app.line.available }
    // What is on can always be switched off.
    SwitchRow(stringResource(R.string.intercom_enabled), form.intercomEnabled, enabled = possible || form.intercomEnabled) { form.intercomEnabled = it }
    val problem = when {
        !possible -> R.string.intercom_unavailable
        !form.intercomEnabled -> return
        !form.signedOnly -> R.string.intercom_needs_signature
        !app.assist.hasMicrophone -> R.string.intercom_no_microphone
        else -> return
    }
    Text(stringResource(problem), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
}

@Composable
private fun WakeWordChoice(form: SettingsFormState) {
    Choice(WakeWord.entries, form.assistWakeWordModel, { form.assistWakeWordModel = it }, rows = 2) {
        it.phrase ?: stringResource(R.string.assist_wake_word_remote)
    }
    Hint(
        stringResource(
            if (form.assistWakeWordModel.onDevice) R.string.assist_wake_word_hint else R.string.assist_wake_word_remote_hint,
        ),
    )
}

/** The optional Squeezelite app: install it, open it, start and stop its player. */
@Composable
private fun Player(autostart: Boolean, onAutostart: (Boolean) -> Unit) {
    val context = LocalContext.current
    // Checked again on every pass, so it is right after coming back from the store.
    val installed = Squeezelite.isInstalled(context)
    Hint(stringResource(if (installed) R.string.player_hint_installed else R.string.player_hint_missing))
    if (!installed) {
        OutlinedButton(onClick = { Squeezelite.openStore(context) }) { Text(stringResource(R.string.player_install)) }
        return
    }
    if (!Squeezelite.notificationsAllowed(context)) Hint(stringResource(R.string.player_hint_notifications))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = { Squeezelite.open(context) }) { Text(stringResource(R.string.player_open)) }
        OutlinedButton(onClick = { Squeezelite.start(context) }) { Text(stringResource(R.string.player_start)) }
        OutlinedButton(onClick = { Squeezelite.stop(context) }) { Text(stringResource(R.string.player_stop)) }
    }
    SwitchRow(stringResource(R.string.player_autostart), autostart, onChange = onAutostart)
}

/** Lies over the settings while the sound of the timers is chosen. */
@Composable
internal fun TimerTonePickerOverlay(form: SettingsFormState, tones: List<Tone>) {
    TonePicker(
        current = form.timerTone,
        tones = tones,
        onPick = {
            form.timerTone = it
            form.showTimerTonePicker = false
        },
        onCancel = { form.showTimerTonePicker = false },
    )
}
