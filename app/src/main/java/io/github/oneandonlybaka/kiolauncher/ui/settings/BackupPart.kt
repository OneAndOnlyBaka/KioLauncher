// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.backup.Backup
import io.github.oneandonlybaka.kiolauncher.data.Config
import kotlinx.coroutines.launch
import java.time.LocalDate

/** What the last saving or restoring came to. Kept outside the form, which starts anew when a backup is restored. */
internal class BackupNotice {
    var text by mutableStateOf<String?>(null)
}

/** Saves settings and alarms to a file and restores them from one. */
@Composable
internal fun BackupPart(config: Config, notice: BackupNotice) {
    val backup = kioApp().backup
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var found by remember { mutableStateOf<Backup.Content?>(null) }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { to: Uri? ->
        if (to != null) scope.launch {
            notice.text = context.getString(if (backup.save(to)) R.string.backup_saved else R.string.backup_failed)
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { from: Uri? ->
        if (from != null) scope.launch {
            found = backup.read(from)
            notice.text = if (found == null) context.getString(R.string.backup_unreadable) else null
        }
    }
    // A tablet without Android's file picker has nobody to answer.
    fun choose(start: () -> Unit) {
        notice.text = null
        if (runCatching(start).isFailure) notice.text = context.getString(R.string.backup_no_picker)
    }

    SectionTitle(stringResource(R.string.backup))
    Hint(stringResource(R.string.backup_hint))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = { choose { save.launch("kiolauncher-${LocalDate.now()}.json") } }) { Text(stringResource(R.string.backup_save)) }
        // Many file managers do not know what JSON is, so every file is offered.
        OutlinedButton(onClick = { choose { open.launch(arrayOf("*/*")) } }) { Text(stringResource(R.string.backup_restore)) }
    }
    notice.text?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground) }
    found?.let { content ->
        RestoreQuestion(content, remember(content, config) { Backup.newServers(config, content) }, sameTablet = content.deviceId == config.deviceId, onCancel = { found = null }) { replaces ->
            found = null
            // Not in the scope of this form: it starts anew as soon as the settings have changed.
            backup.restoreInBackground(content, replaces) { skipped ->
                notice.text = if (skipped.isEmpty()) context.getString(R.string.backup_restored)
                else context.getString(R.string.backup_restored_partly, skipped.joinToString())
            }
        }
    }
}

/** Asks before everything is replaced. Not a dialog: that would lie above the lock screen. */
@Composable
private fun RestoreQuestion(content: Backup.Content, newServers: List<String>, sameTablet: Boolean, onCancel: () -> Unit, onRestore: (replaces: Boolean) -> Unit) {
    var replaces by remember(content) { mutableStateOf(sameTablet) }
    // On a small display it would open below the edge, and nothing would seem to have happened.
    val inSight = remember { BringIntoViewRequester() }
    LaunchedEffect(content) { inSight.bringIntoView() }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().bringIntoViewRequester(inSight),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                stringResource(R.string.backup_question, content.alarms.size),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (newServers.isNotEmpty()) Hint(stringResource(R.string.backup_new_servers, newServers.joinToString()))
            if (!sameTablet) {
                SwitchRowWithHint(stringResource(R.string.backup_replaces), stringResource(R.string.backup_replaces_hint), replaces) { replaces = it }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { onRestore(replaces) }) { Text(stringResource(R.string.backup_replace)) }
                TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
            }
        }
    }
}
