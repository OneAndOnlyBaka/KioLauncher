// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import android.content.Intent
import android.provider.Settings as AndroidSettings
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.device.ControlTier
import io.github.oneandonlybaka.kiolauncher.lock.LockController
import io.github.oneandonlybaka.kiolauncher.lock.PatternHash
import io.github.oneandonlybaka.kiolauncher.lock.RecoveryPassword
import io.github.oneandonlybaka.kiolauncher.ui.lock.PatternPad
import kotlinx.coroutines.launch

private const val SCRIM_ALPHA = 0.9f

/** The pattern lock, and what may be done without drawing the pattern. */
@Composable
internal fun LockSection(form: SettingsFormState, lock: LockController, tier: ControlTier, phoneInstalled: Boolean) {
    // The settings can lie open underneath the lock while the password removes the pattern.
    LaunchedEffect(lock) { lock.patternSet.collect { form.hasPattern = it } }
    LaunchedEffect(lock) { lock.recoverySet.collect { form.hasRecovery = it } }
    SectionTitle(stringResource(R.string.pattern_lock))
    Hint(stringResource(R.string.pattern_lock_hint))
    SwitchRow(
        stringResource(if (form.hasPattern) R.string.pattern_lock_use else R.string.pattern_lock_none),
        checked = form.lockEnabled && form.hasPattern,
        enabled = form.hasPattern,
    ) { form.lockEnabled = it }
    if (form.lockEnabled && form.hasPattern && tier == ControlTier.None) LauncherOnly()
    PatternButtons(form, lock)
    if (form.hasPattern && !form.hasRecovery) {
        Text(stringResource(R.string.recovery_missing), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    }
    SwitchRow(stringResource(R.string.home_after_lock), form.homeAfterLock) { form.homeAfterLock = it }
    Hint(stringResource(R.string.home_after_lock_hint))

    SectionTitle(stringResource(R.string.lock_allowed))
    SwitchRow(stringResource(R.string.timers_on_lock), form.timersOnLock) { form.timersOnLock = it }
    if (form.assistEnabled) {
        SwitchRow(stringResource(R.string.assist_when_locked), form.assistWhenLocked) { form.assistWhenLocked = it }
    }
    if (form.sipEnabled && phoneInstalled || form.intercomEnabled) {
        SwitchRow(stringResource(R.string.phone_answer_locked), form.sipAnswerLocked) { form.sipAnswerLocked = it }
    }
    SwitchRow(stringResource(R.string.lock_remote_unlock), form.lockRemoteUnlock) { form.lockRemoteUnlock = it }
    Hint(stringResource(R.string.lock_remote_unlock_hint))
}

/**
 * Said where the lock is switched on, and for as long as it is true: without the accessibility service and without
 * device owner rights nothing brings the launcher back, so the lock ends at its own window.
 */
@Composable
private fun LauncherOnly() {
    val context = LocalContext.current
    Text(stringResource(R.string.lock_launcher_only), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    OutlinedButton(onClick = { context.startActivity(Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
        Text(stringResource(R.string.open_accessibility))
    }
}

@Composable
private fun PatternButtons(form: SettingsFormState, lock: LockController) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = { form.showPatternSetup = true }) {
            Text(stringResource(if (form.hasPattern) R.string.pattern_change else R.string.pattern_set))
        }
        if (form.hasPattern) {
            OutlinedButton(onClick = { form.showRecoverySetup = true }) {
                Text(stringResource(if (form.hasRecovery) R.string.recovery_change else R.string.recovery_set))
            }
            OutlinedButton(onClick = {
                lock.setPattern(null)
                form.hasPattern = false
                form.hasRecovery = false
                form.lockEnabled = false
            }) { Text(stringResource(R.string.pattern_remove)) }
        }
    }
}

/**
 * Lies over the settings while a new pattern is drawn, and switches the lock on once there is one. A first pattern
 * is not stored before the password for the day it is forgotten has been typed as well; a later one keeps that password.
 */
@Composable
internal fun PatternSetupOverlay(form: SettingsFormState, lock: LockController) {
    val scope = rememberCoroutineScope()
    var drawn by remember { mutableStateOf<List<Int>?>(null) }
    var saving by remember { mutableStateOf(false) }
    val close = {
        form.showPatternSetup = false
        form.showRecoverySetup = false
    }
    val store = { pattern: List<Int>?, password: String? ->
        saving = true
        scope.launch {
            if (lock.store(pattern, password) && pattern != null) form.lockEnabled = true
            close()
        }
    }
    val pattern = drawn
    if (pattern != null || form.showRecoverySetup) {
        RecoverySetup(
            busy = saving,
            onDone = { password -> store(pattern, password) },
            onCancel = close,
        )
    } else {
        PatternSetup(
            onDone = {
                // A pattern that has its password keeps it.
                if (lock.hasPattern && lock.hasRecovery) {
                    store(it, null)
                } else {
                    drawn = it
                }
            },
            onCancel = close,
        )
    }
}

/** Asks twice for the password that removes a forgotten pattern. */
@Composable
private fun RecoverySetup(busy: Boolean, onDone: (String) -> Unit, onCancel: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = SCRIM_ALPHA))
            .pointerInput(Unit) {}
            .padding(24.dp),
        // At the top: Android's keyboard comes up over the lower half.
        contentAlignment = Alignment.TopCenter,
    ) {
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.widthIn(max = 760.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.recovery_title), style = MaterialTheme.typography.titleLarge)
                Hint(stringResource(R.string.recovery_hint, RecoveryPassword.MIN_LENGTH, RecoveryPassword.SIGNS.toList().joinToString(" ")))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SecretField(value = "", onChange = { password = it }, label = R.string.recovery_password, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
                    SecretField(value = "", onChange = { again = it }, label = R.string.backup_password_again, modifier = Modifier.weight(1f))
                }
                val problem = when {
                    password.isEmpty() -> null
                    !RecoveryPassword.isValid(password) -> R.string.recovery_invalid
                    again.isNotEmpty() && again != password -> R.string.recovery_mismatch
                    else -> null
                }
                if (problem != null) Text(stringResource(problem), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(enabled = !busy && RecoveryPassword.isValid(password) && again == password, onClick = { onDone(password) }) {
                        Text(stringResource(R.string.save))
                    }
                    TextButton(enabled = !busy, onClick = onCancel) { Text(stringResource(R.string.cancel)) }
                }
            }
        }
    }
}

/** Draw a new pattern twice; reports it once both drawings match. */
@Composable
private fun PatternSetup(onDone: (List<Int>) -> Unit, onCancel: () -> Unit) {
    var first by remember { mutableStateOf<List<Int>?>(null) }
    var message by remember { mutableStateOf(R.string.pattern_new) }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = SCRIM_ALPHA))
            // Takes the touches, so that the settings underneath cannot be operated meanwhile. It must not consume
            // them: a finger always moves a little, and a button whose moves were consumed here gives its tap up.
            .pointerInput(Unit) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(message), style = MaterialTheme.typography.titleLarge, color = Color.White)
            PatternPad(
                color = Color.White,
                enabled = true,
                description = stringResource(message),
                onPattern = { drawn ->
                    val previous = first
                    when {
                        !PatternHash.isValid(drawn) -> message = R.string.pattern_too_short
                        previous == null -> {
                            first = drawn
                            message = R.string.pattern_repeat
                        }
                        previous == drawn -> onDone(drawn)
                        else -> {
                            first = null
                            message = R.string.pattern_mismatch
                        }
                    }
                },
                modifier = Modifier.size(340.dp),
            )
            TextButton(onClick = onCancel) {
                Text(stringResource(R.string.cancel), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
