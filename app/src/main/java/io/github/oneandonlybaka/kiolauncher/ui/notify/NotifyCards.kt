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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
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
import io.github.oneandonlybaka.kiolauncher.ui.CardAction
import io.github.oneandonlybaka.kiolauncher.ui.CardButtons
import io.github.oneandonlybaka.kiolauncher.ui.CardText
import io.github.oneandonlybaka.kiolauncher.ui.TileLook
import io.github.oneandonlybaka.kiolauncher.ui.cardSpacing
import io.github.oneandonlybaka.kiolauncher.ui.lowDisplay
import io.github.oneandonlybaka.kiolauncher.ui.guardedBy
import io.github.oneandonlybaka.kiolauncher.ui.rememberTapGuard

/**
 * Cards for the waiting messages, newest on top; as many as fit at a size one can read ([CardPile]), and on the first how
 * many more are waiting.
 */
@Composable
fun NotifyCards(
    messages: List<NotifyMessage>,
    onAnswer: (NotifyMessage, NotifyAction) -> Unit,
    onDismiss: (NotifyMessage) -> Unit,
    modifier: Modifier = Modifier,
    maxWidth: Dp = 560.dp,
) {
    val newest = messages.asReversed()
    val shown = CardPile.shown(newest, LocalConfiguration.current.screenHeightDp)
    Column(
        modifier.widthIn(max = maxWidth),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        newest.take(shown).forEachIndexed { index, message ->
            Card(message, waiting = if (index == 0) newest.size - shown else 0, onAnswer = { onAnswer(message, it) }, onDismiss = { onDismiss(message) })
        }
    }
}

/** [waiting]: so many more are there that are not shown. */
@Composable
private fun Card(message: NotifyMessage, waiting: Int, onAnswer: (NotifyAction) -> Unit, onDismiss: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.surfaceVariant, shape)
            .padding(if (lowDisplay()) 16.dp else 20.dp),
        verticalArrangement = Arrangement.spacedBy(cardSpacing()),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            TitleAndText(message, Modifier.weight(1f))
            if (waiting > 0) Text("+$waiting", Modifier.padding(16.dp), style = CardText.note, color = MaterialTheme.colorScheme.onSurfaceVariant)
            DismissButton(message, onDismiss)
        }
        ActionButtons(message, onAnswer)
    }
}

@Composable
internal fun TitleAndText(message: NotifyMessage, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (message.title.isNotEmpty()) {
            Text(
                message.title,
                style = CardText.title,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (message.message.isNotEmpty()) {
            Text(
                message.message,
                style = CardText.note,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
        message.gauge?.let { MessageGauge(it, message.since) }
    }
}

@Composable
internal fun DismissButton(message: NotifyMessage, onDismiss: () -> Unit) {
    val close = stringResource(R.string.dismiss)
    val guard = rememberTapGuard(message.id)
    Box(
        Modifier
            .size(64.dp)
            .guardedBy(guard)
            .clip(CircleShape)
            .clickable(role = Role.Button) { if (guard.allows()) onDismiss() }
            .semantics { contentDescription = close },
        contentAlignment = Alignment.Center,
    ) {
        Text("×", fontSize = 36.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The answers the [message] offers; the first is the one that stands out. */
@Composable
internal fun ActionButtons(message: NotifyMessage, onAnswer: (NotifyAction) -> Unit) = CardButtons(
    message.actions.mapIndexed { index, action ->
        CardAction(action.id, action.label, look = if (index == 0) TileLook.Prominent else TileLook.Plain) { onAnswer(action) }
    },
    of = message.id,
)
