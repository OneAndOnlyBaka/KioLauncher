// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.notify

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.notify.NotifyAction
import io.github.oneandonlybaka.kiolauncher.notify.NotifyMessage

/** How many cards are shown at once; of the others only their number. */
private const val MAX_CARDS = 3

/**
 * Cards for the waiting messages, newest on top; at most three are shown at once, and how many
 * more are waiting. Three tall cards can be more than the screen holds, so the list scrolls.
 */
@Composable
fun NotifyCards(
    messages: List<NotifyMessage>,
    onAnswer: (NotifyMessage, NotifyAction) -> Unit,
    onDismiss: (NotifyMessage) -> Unit,
    modifier: Modifier = Modifier,
    maxWidth: Dp = 560.dp,
) {
    Column(
        modifier.widthIn(max = maxWidth).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        for (message in messages.takeLast(MAX_CARDS).asReversed()) {
            Card(message, onAnswer = { onAnswer(message, it) }, onDismiss = { onDismiss(message) })
        }
        if (messages.size > MAX_CARDS) {
            Text(
                "+${messages.size - MAX_CARDS}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun Card(message: NotifyMessage, onAnswer: (NotifyAction) -> Unit, onDismiss: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.surfaceVariant, shape)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            TitleAndText(message, Modifier.weight(1f))
            DismissButton(onDismiss)
        }
        if (message.actions.isNotEmpty()) ActionButtons(message.actions, onAnswer)
    }
}

@Composable
internal fun TitleAndText(message: NotifyMessage, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (message.title.isNotEmpty()) {
            Text(
                message.title,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (message.message.isNotEmpty()) {
            Text(
                message.message,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun DismissButton(onDismiss: () -> Unit) {
    val close = stringResource(R.string.dismiss)
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onDismiss)
            .semantics { contentDescription = close },
        contentAlignment = Alignment.Center,
    ) {
        Text("×", fontSize = 28.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The answers the message offers, side by side; the first is the one that stands out. */
@Composable
internal fun ActionButtons(actions: List<NotifyAction>, onAnswer: (NotifyAction) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        actions.forEachIndexed { index, action ->
            Button(
                onClick = { onAnswer(action) },
                colors = if (index == 0) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 64.dp),
            ) {
                Text(action.label, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
