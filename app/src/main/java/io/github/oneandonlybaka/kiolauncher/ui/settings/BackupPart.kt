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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.backup.Backup
import io.github.oneandonlybaka.kiolauncher.backup.BackupFiles
import io.github.oneandonlybaka.kiolauncher.backup.SealedBackup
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
    var asked by remember { mutableStateOf<Asked?>(null) }
    var found by remember { mutableStateOf<Backup.Content?>(null) }
    var unprotected by remember { mutableStateOf(false) }
    // Android's picker comes between typing it and writing the file.
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { to: Uri? ->
        val typed = password
        password = ""
        if (to != null) scope.launch {
            busy = true
            notice.text = context.getString(if (backup.save(to, typed)) R.string.backup_saved else R.string.backup_failed)
            busy = false
            asked = null
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { from: Uri? ->
        if (from != null) scope.launch {
            val file = backup.read(from)
            found = file?.content
            unprotected = found != null
            asked = file?.takeIf { it.sealed }?.let(Asked::ToOpen)
            notice.text = if (file == null) context.getString(R.string.backup_unreadable) else null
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
        OutlinedButton(onClick = { notice.text = null; found = null; asked = Asked.ToSave }) { Text(stringResource(R.string.backup_save)) }
        // Many file managers do not know what JSON is, so every file is offered.
        OutlinedButton(onClick = { choose { open.launch(arrayOf("*/*")) } }) { Text(stringResource(R.string.backup_restore)) }
    }
    asked?.let { purpose ->
        PasswordQuestion(purpose, busy, onCancel = { asked = null }) { typed ->
            when (purpose) {
                Asked.ToSave -> {
                    password = typed
                    choose { save.launch("kiolauncher-${LocalDate.now()}.json") }
                }
                is Asked.ToOpen -> scope.launch {
                    busy = true
                    found = backup.open(purpose.file, typed)
                    unprotected = false
                    busy = false
                    if (found != null) asked = null
                    notice.text = if (found == null) context.getString(R.string.backup_wrong_password) else null
                }
            }
        }
    }
    notice.text?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground) }
    found?.let { content ->
        RestoreQuestion(content, remember(content, config) { Backup.newServers(config, content) }, sameTablet = content.deviceId == config.deviceId, unprotected, onCancel = { found = null }) { replaces ->
            found = null
            // Not in the scope of this form: it starts anew as soon as the settings have changed.
            backup.restoreInBackground(content, replaces) { skipped ->
                notice.text = if (skipped.isEmpty()) context.getString(R.string.backup_restored)
                else context.getString(R.string.backup_restored_partly, skipped.joinToString())
            }
        }
    }
}

/** What a password is wanted for: a new file, or one that was found locked. */
private sealed interface Asked {
    data object ToSave : Asked
    class ToOpen(val file: BackupFiles.Found) : Asked
}

/** For a new file the password is typed twice: nobody sees it while typing, and nothing opens the file without it. */
@Composable
private fun PasswordQuestion(purpose: Asked, busy: Boolean, onCancel: () -> Unit, onPassword: (String) -> Unit) {
    var password by remember(purpose) { mutableStateOf("") }
    var again by remember(purpose) { mutableStateOf("") }
    val saving = purpose == Asked.ToSave
    val ready = if (saving) SealedBackup.isPassword(password) && again == password else password.isNotEmpty()
    val inSight = remember { BringIntoViewRequester() }
    LaunchedEffect(purpose) { inSight.bringIntoView() }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().bringIntoViewRequester(inSight),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // A field keeps its text itself, so each file gets a new one.
            key(purpose) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SecretField(
                        value = "",
                        onChange = { password = it },
                        label = if (saving) R.string.backup_password else R.string.backup_password_of_file,
                        imeAction = if (saving) ImeAction.Next else ImeAction.Done,
                        modifier = Modifier.weight(1f),
                    )
                    if (saving) SecretField(value = "", onChange = { again = it }, label = R.string.backup_password_again, modifier = Modifier.weight(1f))
                }
            }
            if (saving) Hint(stringResource(R.string.backup_password_hint, SealedBackup.MIN_PASSWORD))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(enabled = ready && !busy, onClick = { onPassword(password) }) {
                    Text(stringResource(if (saving) R.string.backup_save else R.string.backup_open))
                }
                TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
            }
        }
    }
}

/** Asks before everything is replaced. Not a dialog: that would lie above the lock screen. */
@Composable
private fun RestoreQuestion(content: Backup.Content, newServers: List<String>, sameTablet: Boolean, unprotected: Boolean, onCancel: () -> Unit, onRestore: (replaces: Boolean) -> Unit) {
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
            if (unprotected) Hint(stringResource(R.string.backup_unprotected))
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
