// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.lock

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How often the prompt asks how long input is still blocked after wrong patterns. */
private const val BLOCKED_POLL_MS = 500L

/** Without input for this long the pad is put away again, counted from the end of a pause. */
private const val IDLE_CLOSE_MS = 20_000L

/** Dimmed layer with the pattern pad; used on the lock screen and before opening the settings. */
@Composable
fun PatternPrompt(
    color: Color,
    blockedSeconds: () -> Int,
    /** Checks the pattern; may take seconds, the pad waits for it without holding up the display. */
    onPattern: suspend (List<Int>) -> Boolean,
    onCancel: () -> Unit,
    /** Takes the password that removes a forgotten pattern; null where none has been set. */
    onForgotten: (suspend (String) -> Boolean)? = null,
    /** Whether the pad goes on being shown during a pause after wrong patterns, so that everybody sees why it does not open. */
    staysWhilePaused: Boolean = true,
) {
    var typing by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var blocked by remember { mutableIntStateOf(blockedSeconds()) }
    LaunchedEffect(Unit) {
        while (true) {
            blocked = blockedSeconds()
            delay(BLOCKED_POLL_MS)
        }
    }
    // No input for a while: put the pad away again.
    var attempts by remember { mutableIntStateOf(0) }
    // Not during a pause after wrong patterns: whoever looks at the panel then sees why it does not open.
    val paused = blocked > 0
    LaunchedEffect(attempts, paused) {
        if (paused && staysWhilePaused) return@LaunchedEffect
        delay(IDLE_CLOSE_MS)
        onCancel()
    }
    // When the pause is over the pad asks afresh, not with the complaint about the pattern before it.
    LaunchedEffect(paused) { if (!paused) wrong = false }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.82f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                promptText(blocked = blocked, checking = checking, wrong = wrong, typing = typing),
                style = MaterialTheme.typography.titleLarge,
                color = if (wrong || blocked > 0) MaterialTheme.colorScheme.error else color,
            )
            if (typing && onForgotten != null) {
                RecoveryEntry(
                    typed = typed,
                    color = color,
                    enabled = blocked == 0 && !checking,
                    onTyped = {
                        attempts++
                        wrong = false
                        typed = it
                    },
                    onDone = {
                        attempts++
                        checking = true
                        val password = typed
                        typed = ""
                        scope.launch {
                            try {
                                wrong = !onForgotten(password)
                            } finally {
                                checking = false
                                blocked = blockedSeconds()
                            }
                        }
                    },
                    onBack = {
                        attempts++
                        wrong = false
                        typed = ""
                        typing = false
                    },
                )
                return@Column
            }
            PatternPad(
                color = color,
                enabled = blocked == 0 && !checking,
                description = stringResource(R.string.pattern_draw),
                onPattern = { drawn ->
                    attempts++
                    wrong = false
                    checking = true
                    scope.launch {
                        try {
                            wrong = !onPattern(drawn)
                        } finally {
                            checking = false
                            blocked = blockedSeconds()
                        }
                    }
                },
                modifier = Modifier
                    .size(340.dp)
                    .clip(RoundedCornerShape(24.dp)),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = onCancel) {
                    Text(stringResource(R.string.cancel), style = MaterialTheme.typography.titleMedium)
                }
                if (onForgotten != null) {
                    TextButton(onClick = {
                        attempts++
                        wrong = false
                        typing = true
                    }) { Text(stringResource(R.string.pattern_forgotten), style = MaterialTheme.typography.titleMedium) }
                }
            }
        }
    }
}

/** What the prompt says above the pad. */
@Composable
private fun promptText(blocked: Int, checking: Boolean, wrong: Boolean, typing: Boolean): String = when {
    blocked > 0 -> stringResource(R.string.pattern_blocked, blocked)
    checking -> stringResource(R.string.pattern_checking)
    wrong -> stringResource(if (typing) R.string.recovery_wrong else R.string.pattern_wrong)
    typing -> stringResource(R.string.recovery_enter)
    else -> stringResource(R.string.pattern_draw)
}
