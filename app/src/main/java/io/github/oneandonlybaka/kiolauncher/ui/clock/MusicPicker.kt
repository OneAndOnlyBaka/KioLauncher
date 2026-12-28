// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmMusic
import io.github.oneandonlybaka.kiolauncher.music.MusicLibrary
import io.github.oneandonlybaka.kiolauncher.music.MusicProblem
import kotlinx.coroutines.launch

/** The radio stations and playlists of Music Assistant, with a search field. Covers the screen it is placed in. */
@Composable
internal fun MusicPicker(current: AlarmMusic?, library: MusicLibrary, onPick: (AlarmMusic) -> Unit, onCancel: () -> Unit) {
    val items by library.items.collectAsState()
    val loading by library.loading.collectAsState()
    val problem by library.problem.collectAsState()
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    // Always look for what is new; the stored list is shown meanwhile.
    LaunchedEffect(Unit) { library.refresh() }
    CoveringPage {
        Column(Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 16.dp)) {
            MusicPickerTitle(
                query = query,
                onQuery = { query = it },
                loading = loading,
                onRefresh = { scope.launch { library.refresh() } },
                onCancel = onCancel,
            )
            problem?.let {
                Text(
                    // Only the certificate's text has a place for a name.
                    stringResource(problemText(it), "Home Assistant"),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
            val shown = items.filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) }
            if (shown.isEmpty() && !loading && problem == null) {
                Text(
                    stringResource(if (items.isEmpty()) R.string.music_empty else R.string.music_no_match),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
            LazyColumn(Modifier.fillMaxSize()) {
                items(shown, key = { it.type + it.uri }) { item ->
                    MusicRow(item, chosen = item.uri == current?.uri, onClick = { onPick(item) })
                }
            }
        }
    }
}

@StringRes
private fun problemText(problem: MusicProblem): Int = when (problem) {
    MusicProblem.NoPlayer -> R.string.music_problem_player
    MusicProblem.NoAddress, MusicProblem.NoToken, MusicProblem.BadToken -> R.string.music_problem_access
    MusicProblem.BadCertificate -> R.string.certificate_unknown
    MusicProblem.Unreachable -> R.string.music_problem_unreachable
    MusicProblem.NoMusicAssistant -> R.string.music_problem_integration
}

@Composable
private fun MusicPickerTitle(query: String, onQuery: (String) -> Unit, loading: Boolean, onRefresh: () -> Unit, onCancel: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(R.string.alarm_music),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            placeholder = { Text(stringResource(R.string.music_search)) },
            modifier = Modifier.weight(1f),
        )
        TextButton(enabled = !loading, onClick = onRefresh) {
            Text(stringResource(if (loading) R.string.music_loading else R.string.music_refresh), style = MaterialTheme.typography.titleMedium)
        }
        TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel), style = MaterialTheme.typography.titleMedium) }
    }
}

/** One station or playlist: its name and which of the two it is. */
@Composable
private fun MusicRow(item: AlarmMusic, chosen: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            item.name,
            style = MaterialTheme.typography.titleLarge,
            color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            stringResource(if (item.type == AlarmMusic.RADIO) R.string.music_radio else R.string.music_playlist),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
