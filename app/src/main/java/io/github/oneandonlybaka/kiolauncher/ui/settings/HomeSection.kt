// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.apps.IconPack
import io.github.oneandonlybaka.kiolauncher.data.BackgroundSpec
import io.github.oneandonlybaka.kiolauncher.data.ColorTheme
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.Mode
import io.github.oneandonlybaka.kiolauncher.data.Plaintext

private const val MAX_DIM_PERCENT = 100f

/** The home screen: wall or desk, the dashboard, colours, icons, background and status bar. */
@Composable
internal fun HomeSection(
    form: SettingsFormState,
    iconPacks: List<IconPack>,
    onImportImage: (Uri, done: (Boolean) -> Unit) -> Unit,
) {
    SectionTitle(stringResource(R.string.mode))
    ModeChoice(form)

    SectionTitle(stringResource(R.string.dashboard))
    DashboardAddress(form)

    SectionTitle(stringResource(R.string.look))
    Colors(form)
    IconPackChoice(form, iconPacks)

    SectionTitle(stringResource(R.string.background))
    Background(form, onImportImage)

    SectionTitle(stringResource(R.string.status_bar))
    SwitchRow(stringResource(R.string.status_bar_hide), form.hideStatusBar) { form.hideStatusBar = it }
    Hint(stringResource(R.string.status_bar_hint))
    SwitchRow(stringResource(R.string.status_show_battery), form.showBattery) { form.showBattery = it }
}

@Composable
private fun ModeChoice(form: SettingsFormState) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        Mode.entries.forEachIndexed { index, option ->
            SegmentedButton(
                selected = form.mode == option,
                onClick = { form.mode = option },
                shape = SegmentedButtonDefaults.itemShape(index, Mode.entries.size),
            ) {
                Text(stringResource(if (option == Mode.Wall) R.string.mode_wall else R.string.mode_desk))
            }
        }
    }
    Hint(stringResource(if (form.mode == Mode.Wall) R.string.mode_wall_hint else R.string.mode_desk_hint))
}

@Composable
private fun DashboardAddress(form: SettingsFormState) {
    val valid = form.dashboardUrlNormalized != null
    OutlinedTextField(
        value = form.dashboardUrl,
        onValueChange = { form.dashboardUrl = it },
        singleLine = true,
        isError = !valid,
        label = { Text(stringResource(R.string.dashboard_url)) },
        placeholder = { Text("http://homeassistant.local:8123/lovelace/0") },
        supportingText = {
            val refused = !form.allowPlain && Plaintext.isPlain(form.dashboardUrlNormalized.orEmpty())
            Text(stringResource(if (refused) R.string.plain_address_refused else if (valid) R.string.dashboard_url_hint else R.string.dashboard_url_invalid))
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Colors(form: SettingsFormState) {
    Choice(ColorTheme.entries, form.colorTheme, { form.colorTheme = it }) { stringResource(colorThemeLabel(it)) }
    OutlinedTextField(
        value = form.accentColor,
        onValueChange = { form.accentColor = it },
        singleLine = true,
        isError = !form.accentColorValid,
        label = { Text(stringResource(R.string.accent_color)) },
        supportingText = { Text(stringResource(R.string.accent_color_hint)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth(),
    )
}

@StringRes
internal fun colorThemeLabel(theme: ColorTheme): Int = when (theme) {
    ColorTheme.Ocean -> R.string.theme_ocean
    ColorTheme.Amber -> R.string.theme_amber
    ColorTheme.Forest -> R.string.theme_forest
    ColorTheme.Rose -> R.string.theme_rose
    ColorTheme.Violet -> R.string.theme_violet
    ColorTheme.Graphite -> R.string.theme_graphite
    ColorTheme.Black -> R.string.theme_black
}

@Composable
private fun IconPackChoice(form: SettingsFormState, installed: List<IconPack>) {
    Text(stringResource(R.string.icon_pack), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    val chosen = form.iconPack
    // A pack that was chosen and has since been removed stays in the list, so it can be switched off.
    val removed = chosen.takeIf { it.isNotEmpty() && installed.none { pack -> pack.packageName == it } }
    val packs = listOf(IconPack("", stringResource(R.string.icon_pack_none))) + installed +
        listOfNotNull(removed?.let { IconPack(it, it) })
    if (packs.size > 1) {
        Choice(packs, packs.first { it.packageName == chosen }, { form.iconPack = it.packageName }) { it.label }
    }
    Hint(stringResource(if (installed.isEmpty()) R.string.icon_pack_hint_none else R.string.icon_pack_hint))
}

@Composable
private fun Background(form: SettingsFormState, onImportImage: (Uri, done: (Boolean) -> Unit) -> Unit) {
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            onImportImage(uri) { ok ->
                form.backgroundImportFailed = !ok
                if (ok) form.background = BackgroundSpec.LOCAL
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        OutlinedTextField(
            value = form.background,
            onValueChange = { form.background = it },
            singleLine = true,
            isError = !form.backgroundValid,
            label = { Text(stringResource(R.string.background_value)) },
            supportingText = { Text(stringResource(backgroundHint(form.backgroundImportFailed, form.backgroundValid))) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(
            onClick = {
                pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            modifier = Modifier.padding(top = 8.dp),
        ) { Text(stringResource(R.string.background_pick)) }
    }
    LabeledSlider(
        stringResource(R.string.background_dim, form.backgroundDim.toInt()),
        form.backgroundDim,
        0f..MAX_DIM_PERCENT,
    ) { form.backgroundDim = it }
    LabeledSlider(
        stringResource(R.string.background_blur, form.backgroundBlur.toInt()),
        form.backgroundBlur,
        0f..Config.MAX_BLUR.toFloat(),
    ) { form.backgroundBlur = it }
}

@StringRes
private fun backgroundHint(importFailed: Boolean, valid: Boolean): Int = when {
    importFailed -> R.string.background_import_failed
    valid -> R.string.background_hint
    else -> R.string.background_invalid
}
