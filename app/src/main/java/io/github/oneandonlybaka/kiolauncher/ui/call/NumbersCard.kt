// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.call

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.sip.NumberProposal
import io.github.oneandonlybaka.kiolauncher.ui.CardAction
import io.github.oneandonlybaka.kiolauncher.ui.CardButtons
import io.github.oneandonlybaka.kiolauncher.ui.CardText
import io.github.oneandonlybaka.kiolauncher.ui.TileLook
import io.github.oneandonlybaka.kiolauncher.ui.cardPadding
import io.github.oneandonlybaka.kiolauncher.ui.cardSpacing

private val LIST_HEIGHT = 300.dp

/** The numbers Home Assistant proposes, each with the one it replaces, and the question whether to take them. */
@Composable
fun NumbersCard(proposal: NumberProposal, changes: List<NumberProposal.Change>, onAccept: () -> Unit, onRefuse: () -> Unit, onLater: () -> Unit) {
    BackHandler(onBack = onLater)
    Surface(
        modifier = Modifier.widthIn(max = CALL_CARD_WIDTH).fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
    ) {
        Column(Modifier.padding(cardPadding()), Arrangement.spacedBy(cardSpacing()), Alignment.CenterHorizontally) {
            Text(stringResource(R.string.numbers_title), style = CardText.title, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
            Text(stringResource(R.string.numbers_hint), style = CardText.note, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Column(Modifier.heightIn(max = LIST_HEIGHT).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                for (change in changes) ChangeRow(change)
            }
            CardButtons(
                listOf(
                    CardAction("accept", stringResource(R.string.numbers_accept), "mdi:check", TileLook.Prominent, onClick = onAccept),
                    CardAction("refuse", stringResource(R.string.numbers_refuse), "mdi:close", onClick = onRefuse),
                    CardAction("later", stringResource(R.string.numbers_later), wide = true, onClick = onLater),
                ),
                // The list as well: what is accepted is what was there when the finger came down.
                of = proposal to changes,
            )
        }
    }
}

@Composable
private fun ChangeRow(change: NumberProposal.Change) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Text(
            change.name.ifEmpty { stringResource(R.string.call_door_station) },
            Modifier.weight(1f),
            style = CardText.state,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Column(Modifier.weight(1f)) {
            change.before?.let {
                Text(it, style = CardText.note, color = MaterialTheme.colorScheme.onSurfaceVariant, textDecoration = TextDecoration.LineThrough)
            }
            Text(change.after ?: stringResource(R.string.numbers_removed), style = CardText.state, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
