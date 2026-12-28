// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.lock.LockController
import io.github.oneandonlybaka.kiolauncher.lock.PatternHash
import io.github.oneandonlybaka.kiolauncher.ui.lock.PatternPad

private const val SCRIM_ALPHA = 0.9f

/** The pattern lock, and what may be done without drawing the pattern. */
@Composable
internal fun LockSection(form: SettingsFormState, lock: LockController) {
    SectionTitle(stringResource(R.string.pattern_lock))
    Hint(stringResource(R.string.pattern_lock_hint))
    SwitchRow(
        stringResource(if (form.hasPattern) R.string.pattern_lock_use else R.string.pattern_lock_none),
        checked = form.lockEnabled && form.hasPattern,
        enabled = form.hasPattern,
    ) { form.lockEnabled = it }
    PatternButtons(form, lock)
    SwitchRow(stringResource(R.string.home_after_lock), form.homeAfterLock) { form.homeAfterLock = it }
    Hint(stringResource(R.string.home_after_lock_hint))

    SectionTitle(stringResource(R.string.lock_allowed))
    SwitchRow(stringResource(R.string.timers_on_lock), form.timersOnLock) { form.timersOnLock = it }
    if (form.assistEnabled) {
        SwitchRow(stringResource(R.string.assist_when_locked), form.assistWhenLocked) { form.assistWhenLocked = it }
    }
    if (form.sipEnabled) {
        SwitchRow(stringResource(R.string.phone_answer_locked), form.sipAnswerLocked) { form.sipAnswerLocked = it }
    }
    SwitchRow(stringResource(R.string.lock_remote_unlock), form.lockRemoteUnlock) { form.lockRemoteUnlock = it }
    Hint(stringResource(R.string.lock_remote_unlock_hint))
}

@Composable
private fun PatternButtons(form: SettingsFormState, lock: LockController) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = { form.showPatternSetup = true }) {
            Text(stringResource(if (form.hasPattern) R.string.pattern_change else R.string.pattern_set))
        }
        if (form.hasPattern) {
            OutlinedButton(onClick = {
                lock.setPattern(null)
                form.hasPattern = false
                form.lockEnabled = false
            }) { Text(stringResource(R.string.pattern_remove)) }
        }
    }
}

/** Lies over the settings while a new pattern is drawn, and switches the lock on once there is one. */
@Composable
internal fun PatternSetupOverlay(form: SettingsFormState, lock: LockController) {
    PatternSetup(
        onDone = {
            lock.setPattern(it)
            form.hasPattern = true
            form.lockEnabled = true
            form.showPatternSetup = false
        },
        onCancel = { form.showPatternSetup = false },
    )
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
            // swallow touches so the settings underneath cannot be operated meanwhile
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } },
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
