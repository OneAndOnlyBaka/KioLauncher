// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.assist

import androidx.annotation.StringRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.assist.AssistPhase
import io.github.oneandonlybaka.kiolauncher.assist.AssistProblem
import io.github.oneandonlybaka.kiolauncher.assist.AssistState

/** What the voice assistant is doing: listening, what it understood, and its answer. Nothing while it is idle. */
@Composable
fun AssistCard(state: AssistState, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    if (!state.visible) return
    val listening = state.phase == AssistPhase.Listening
    val pulse by rememberInfiniteTransition(label = "assist").animateFloat(
        initialValue = 0.7f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "pulse",
    )
    val accent = when (state.phase) {
        AssistPhase.Error -> MaterialTheme.colorScheme.error
        AssistPhase.Listening -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.secondary
    }
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        shadowElevation = 12.dp,
        modifier = modifier.width(460.dp),
    ) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                PhaseDot(color = accent, scale = if (listening) pulse else 1f)
                Text(
                    stringResource(phaseText(state.phase)),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onCancel) { Text(stringResource(R.string.assist_close), style = MaterialTheme.typography.titleMedium) }
            }
            if (state.heard.isNotBlank()) {
                Text(
                    stringResource(R.string.assist_heard, state.heard.trim()),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.answer.isNotBlank()) {
                Text(state.answer, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            }
            if (state.phase == AssistPhase.Error) Problem(state)
        }
    }
}

/** A dot in the colour of what is going on; it beats while the assistant listens. */
@Composable
private fun PhaseDot(color: Color, scale: Float) {
    Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(20.dp)
                .scale(scale)
                .clip(CircleShape)
                .background(color),
        )
    }
}

@StringRes
private fun phaseText(phase: AssistPhase): Int = when (phase) {
    AssistPhase.Listening -> R.string.assist_listening
    AssistPhase.Processing -> R.string.assist_processing
    AssistPhase.Responding -> R.string.assist_responding
    else -> R.string.assist_error
}

@StringRes
private fun problemText(problem: AssistProblem): Int = when (problem) {
    AssistProblem.NoMicrophone -> R.string.assist_problem_microphone
    AssistProblem.NoAddress -> R.string.assist_problem_address
    AssistProblem.Plain -> R.string.assist_problem_plain
    AssistProblem.NoToken -> R.string.assist_problem_token
    AssistProblem.BadToken -> R.string.assist_problem_bad_token
    AssistProblem.BadCertificate -> R.string.certificate_unknown
    AssistProblem.Unreachable -> R.string.assist_problem_unreachable
    AssistProblem.NotUnderstood -> R.string.assist_problem_not_understood
    else -> R.string.assist_problem_pipeline
}

/** What went wrong, and for a failure inside Home Assistant what it said about it. */
@Composable
private fun Problem(state: AssistState) {
    // Only the certificate's text has a place for a name.
    Text(stringResource(problemText(state.problem), "Home Assistant"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
    if (state.problem == AssistProblem.Pipeline && state.detail.isNotBlank()) {
        Text(state.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
