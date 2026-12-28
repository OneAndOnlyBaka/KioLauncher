// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.mqtt.SignatureFile
import io.github.oneandonlybaka.kiolauncher.mqtt.SignatureSetup
import kotlinx.coroutines.launch

/**
 * Signed commands: making the key, getting it to Home Assistant, what became of the last try, and the
 * switch that asks for signatures. That one can be switched on only after a try has succeeded.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SignedCommands(form: SettingsFormState) {
    val app = kioApp()
    val setup = app.signature
    val scope = rememberCoroutineScope()
    val key by app.secrets.signatureKey.collectAsStateWithLifecycle()
    val stored by app.settings.config.collectAsStateWithLifecycle(null)
    val check by app.bridge.signatureCheck.collectAsStateWithLifecycle()
    var notice by remember { mutableStateOf<Int?>(null) }
    var showLine by remember { mutableStateOf(false) }
    var replacing by remember { mutableStateOf(false) }
    val config = stored ?: return

    Hint(stringResource(R.string.signature_hint))
    if (key.isEmpty()) {
        Button(onClick = { scope.launch { setup.newKey() } }) { Text(stringResource(R.string.signature_create)) }
        if (!config.signedOnly) {
            Text(stringResource(R.string.signed_only_off), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        return
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { to: Uri? ->
        if (to != null) scope.launch { notice = if (setup.save(to, config)) R.string.signature_saved else R.string.backup_failed }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = {
            notice = null
            // A tablet without Android's file picker has nobody to answer.
            if (runCatching { save.launch(SignatureFile.NAME) }.isFailure) notice = R.string.backup_no_picker
        }) { Text(stringResource(R.string.signature_save_file)) }
        OutlinedButton(onClick = { showLine = !showLine }) { Text(stringResource(R.string.signature_show_line)) }
        OutlinedButton(onClick = { replacing = !replacing }) { Text(stringResource(R.string.signature_new_key)) }
    }
    notice?.let { Hint(stringResource(it)) }
    Hint(stringResource(R.string.signature_file_hint))
    if (showLine) {
        Hint(stringResource(R.string.signature_line_hint))
        SelectionContainer {
            Text(setup.line(config).orEmpty(), style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onBackground)
        }
    }
    if (replacing) {
        Hint(stringResource(R.string.signature_new_key_hint))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = {
                replacing = false
                scope.launch { setup.newKey() }
            }) { Text(stringResource(R.string.signature_replace_key)) }
            OutlinedButton(onClick = { replacing = false }) { Text(stringResource(R.string.cancel)) }
        }
    }
    Text(setup.status(config, check), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
    val may = SignatureSetup.mayRequire(config)
    SwitchRow(stringResource(R.string.signed_only), form.signedOnly, enabled = may || form.signedOnly) { form.signedOnly = it }
    Hint(stringResource(if (may) R.string.signed_only_hint else R.string.signed_only_locked))
    if (!form.signedOnly) {
        Text(stringResource(R.string.signed_only_off), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    }
}
