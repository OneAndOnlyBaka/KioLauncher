// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.alarm.Tone

private const val AUDIO_FILES = "audio/*"

/** What to call a sound in the interface. */
@Composable
fun toneTitle(uri: String, tones: List<Tone>): String = when {
    uri.isEmpty() -> stringResource(R.string.tone_default)
    else -> tones.firstOrNull { it.uri == uri }?.title ?: stringResource(R.string.tone_file)
}

/** List of the tablet's alarm sounds plus "own file". Covers the screen it is placed in. */
@Composable
fun TonePicker(current: String, tones: List<Tone>, onPick: (String) -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            // Keep access to the file after a restart.
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            onPick(uri.toString())
        }
    }
    CoveringPage {
        Column(Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.alarm_tone),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel), style = MaterialTheme.typography.titleMedium) }
            }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ToneRow(stringResource(R.string.tone_default), current.isEmpty()) { onPick("") }
                for (tone in tones) ToneRow(tone.title, tone.uri == current) { onPick(tone.uri) }
                ToneRow(stringResource(R.string.tone_pick_file), current.isNotEmpty() && tones.none { it.uri == current }) {
                    runCatching { pickFile.launch(arrayOf(AUDIO_FILES)) }
                }
            }
        }
    }
}

@Composable
private fun ToneRow(title: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        title,
        style = MaterialTheme.typography.titleLarge,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 16.dp),
    )
}
