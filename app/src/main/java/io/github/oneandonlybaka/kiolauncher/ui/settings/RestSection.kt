// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.data.ClockColor
import io.github.oneandonlybaka.kiolauncher.data.ClockStyle
import io.github.oneandonlybaka.kiolauncher.data.Plaintext
import io.github.oneandonlybaka.kiolauncher.data.RestDisplay
import io.github.oneandonlybaka.kiolauncher.photos.PhotoFolder
import io.github.oneandonlybaka.kiolauncher.photos.PhotoKind
import io.github.oneandonlybaka.kiolauncher.setup.PhotoPage

/** What the tablet shows when nobody uses it, and after how long. */
@Composable
internal fun RestSection(form: SettingsFormState) {
    SectionTitle(stringResource(R.string.rest_screen))
    RestDisplayChoice(form)
    ClockLook(form)
    OutlinedTextField(
        value = form.idleSeconds,
        onValueChange = { form.idleSeconds = digits(it) },
        singleLine = true,
        isError = form.idleSecondsNumber == null,
        label = { Text(stringResource(R.string.idle_seconds)) },
        supportingText = { Text(stringResource(R.string.idle_seconds_hint)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )

    Hint(stringResource(R.string.clock_lines_hint))
    ClockLines(form)

    SwitchRow(stringResource(R.string.clock_show_title), form.clockShowTitle) { form.clockShowTitle = it }
    Hint(stringResource(R.string.clock_show_title_hint))
    OutlinedTextField(
        value = form.weatherEntity,
        onValueChange = { form.weatherEntity = it },
        singleLine = true,
        isError = !form.weatherEntityValid,
        label = { Text(stringResource(R.string.weather_entity)) },
        supportingText = { Text(stringResource(R.string.weather_entity_hint)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun RestDisplayChoice(form: SettingsFormState) {
    Choice(RestDisplay.entries, form.restDisplay, { form.restDisplay = it }) {
        stringResource(if (it == RestDisplay.Clock) R.string.rest_clock else R.string.rest_dashboard)
    }
    if (form.restDisplay == RestDisplay.Dashboard) {
        OutlinedTextField(
            value = form.restDashboardUrl,
            onValueChange = { form.restDashboardUrl = it },
            singleLine = true,
            isError = form.restDashboardUrlNormalized == null,
            label = { Text(stringResource(R.string.rest_dashboard_url)) },
            supportingText = {
                val refused = !form.allowPlain && Plaintext.isPlain(form.restDashboardUrlNormalized.orEmpty())
                Text(stringResource(if (refused) R.string.plain_address_refused else R.string.rest_dashboard_hint))
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ClockLook(form: SettingsFormState) {
    Choice(ClockStyle.entries, form.clockStyle, { form.clockStyle = it }, rows = 2) { stringResource(clockStyleLabel(it)) }
    // The table with the photos has the colours of what lies on it.
    if (form.clockStyle != ClockStyle.Photos) {
        Choice(ClockColor.entries, form.clockColor, { form.clockColor = it }) { stringResource(clockColorLabel(it)) }
    }
    if (form.clockStyle == ClockStyle.Photos || form.nightClockStyle == ClockStyle.Photos) PhotoSettings(form)
    if (form.clockStyle == ClockStyle.Forest) {
        Hint(stringResource(R.string.forest_color))
        Choice(ClockColor.entries, form.forestColor, { form.forestColor = it }) { stringResource(clockColorLabel(it)) }
    }
}

/** Which photos the clock shows, and for how long. */
@Composable
private fun PhotoSettings(form: SettingsFormState) {
    val photos = kioApp().photoFolder
    val album = kioApp().photoAlbum
    val uploads = kioApp().photoUploads
    val uploaded by uploads.names.collectAsState()
    val context = LocalContext.current
    var choosing by remember { mutableStateOf(false) }
    var noPicker by remember { mutableStateOf(false) }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
        if (folder != null) {
            photos.keepAccess(folder)
            form.photoFolder = folder.toString()
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // A tablet without Android's file picker has nobody to answer.
        OutlinedButton(onClick = { noPicker = runCatching { choose.launch(PhotoFolder.PICKER_START) }.isFailure }) { Text(stringResource(R.string.photo_folder)) }
        OutlinedButton(onClick = { choosing = true }) { Text(stringResource(R.string.photo_album)) }
        if (uploaded.isNotEmpty()) {
            OutlinedButton(onClick = { form.photoFolder = PhotoKind.UPLOADS }) { Text(stringResource(R.string.photo_uploads, uploaded.size)) }
        }
    }
    if (choosing) {
        AlbumChoice(album, onCancel = { choosing = false }) { id ->
            form.photoFolder = id
            choosing = false
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            // The number of uploaded photos is part of it, so it is made anew when that changes.
            if (noPicker) stringResource(R.string.backup_no_picker) else remember(form.photoFolder, uploaded) { PhotoPage.title(context, form.photoFolder, album, uploads) },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        if (form.photoFolder.isNotEmpty()) TextButton(onClick = { form.photoFolder = "" }) { Text(stringResource(R.string.photo_folder_remove)) }
    }
    Hint(stringResource(R.string.photo_folder_hint))
    if (PhotoKind.of(form.photoFolder) == PhotoKind.Album) Hint(stringResource(R.string.photo_album_hint))
    if (uploaded.isEmpty()) Hint(stringResource(R.string.photo_uploads_none)) else DeleteUploads(uploads, uploaded.size)
    OutlinedTextField(
        value = form.photoSeconds,
        onValueChange = { form.photoSeconds = digits(it) },
        singleLine = true,
        isError = form.photoSecondsNumber == null,
        label = { Text(stringResource(R.string.photo_seconds)) },
        supportingText = { Text(stringResource(R.string.photo_seconds_hint)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )
    SwitchRow(stringResource(R.string.photo_captions), form.photoCaptions) { form.photoCaptions = it }
    Hint(stringResource(R.string.photo_captions_hint))
}

@Composable
private fun ClockLines(form: SettingsFormState) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val each = Modifier.weight(1f)
        ShortField(form.clockLine1, { form.clockLine1 = it }, false, R.string.clock_line_1, each, ShortInput.Plain)
        ShortField(form.clockLine2, { form.clockLine2 = it }, false, R.string.clock_line_2, each, ShortInput.Plain)
        ShortField(form.clockLine3, { form.clockLine3 = it }, false, R.string.clock_line_3, each, ShortInput.Plain)
    }
}
