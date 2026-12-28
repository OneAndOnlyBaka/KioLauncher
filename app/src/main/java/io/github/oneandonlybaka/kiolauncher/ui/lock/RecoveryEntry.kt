// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.lock

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.lock.RecoveryPassword

private val KEY_WIDTH = 60.dp
private val KEY_HEIGHT = 44.dp
private val KEY_GAP = 6.dp
private const val KEY_ALPHA = 0.14f

/** The rows of letters as they lie on a keyboard; the digits above and the signs below come from [RecoveryPassword]. */
private val LETTER_ROWS = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")

/**
 * Where the password for a forgotten pattern is typed on the locked screen. The keys are the launcher's own:
 * Android's keyboard belongs to another app: the lock guard lets no touch through to it, and it is not to see this password.
 *
 * @param typed what has been typed so far; shown as dots only.
 * @param enabled false while a password is being checked or input is blocked.
 */
@Composable
fun RecoveryEntry(
    typed: String,
    color: Color,
    enabled: Boolean,
    onTyped: (String) -> Unit,
    onDone: () -> Unit,
    onBack: () -> Unit,
) {
    var capitals by remember { mutableStateOf(false) }
    val add = { key: Char -> if (enabled && typed.length < RecoveryPassword.MAX_LENGTH) onTyped(typed + key) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(KEY_GAP)) {
        Text(
            "•".repeat(typed.length).ifEmpty { " " },
            style = MaterialTheme.typography.headlineSmall,
            color = color,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = KEY_WIDTH * 10),
        )
        // A keyboard reads from left to right in every language.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            KeyRow(RecoveryPassword.DIGITS.drop(1) + "0", color, add)
            for (row in LETTER_ROWS) KeyRow(if (capitals) row.uppercase() else row, color, add)
            Row(horizontalArrangement = Arrangement.spacedBy(KEY_GAP)) {
                Key("⇧", color, KEY_WIDTH * 1.5f, stringResource(R.string.recovery_key_capitals), lit = capitals) { capitals = !capitals }
                for (sign in RecoveryPassword.SIGNS) Key(sign.toString(), color, KEY_WIDTH * 0.8f) { add(sign) }
                Key("⌫", color, KEY_WIDTH * 1.5f, stringResource(R.string.recovery_key_delete)) { if (enabled) onTyped(typed.dropLast(1)) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(enabled = enabled && RecoveryPassword.isValid(typed), onClick = onDone) { Text(stringResource(R.string.recovery_open)) }
            TextButton(onClick = onBack) { Text(stringResource(R.string.recovery_back), style = MaterialTheme.typography.titleMedium) }
        }
    }
}

@Composable
private fun KeyRow(keys: String, color: Color, onKey: (Char) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(KEY_GAP)) {
        for (key in keys) Key(key.toString(), color, KEY_WIDTH) { onKey(key) }
    }
}

@Composable
private fun Key(label: String, color: Color, width: Dp, description: String? = null, lit: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .width(width)
            .height(KEY_HEIGHT)
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = if (lit) KEY_ALPHA * 3 else KEY_ALPHA))
            .clickable(onClick = onClick)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.titleLarge, color = color)
    }
}
