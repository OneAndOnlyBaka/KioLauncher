// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.KioApp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.data.ClockColor
import io.github.oneandonlybaka.kiolauncher.data.ClockStyle
import io.github.oneandonlybaka.kiolauncher.mqtt.MqttStatus
import io.github.oneandonlybaka.kiolauncher.ui.ValueSlider
import kotlinx.coroutines.flow.drop

private const val MAX_NUMBER_DIGITS = 6

/** What accessibility services get for each character of a secret. */
private const val HIDDEN_CHARACTER = "•"

/** As long as `23:59`. */
private const val TIME_LENGTH = 5

/** The application, which holds the long-lived parts some sections talk to. */
@Composable
internal fun kioApp(): KioApp = LocalContext.current.applicationContext as KioApp

@Composable
fun mqttStatusText(status: MqttStatus): String = when (status) {
    MqttStatus.Off -> stringResource(R.string.mqtt_status_off)
    MqttStatus.Connecting -> stringResource(R.string.mqtt_status_connecting)
    MqttStatus.Connected -> stringResource(R.string.mqtt_status_connected)
    MqttStatus.ConnectedOld -> stringResource(R.string.mqtt_status_connected_old)
    MqttStatus.Unprotected -> stringResource(R.string.mqtt_status_plain)
    is MqttStatus.Failed -> stringResource(R.string.mqtt_status_failed, status.reason)
}

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(top = 16.dp),
    )
}

@Composable
internal fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun SwitchRow(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, enabled = enabled, onCheckedChange = onChange)
    }
}

/** A switch with an explanation under its name. */
@Composable
internal fun SwitchRowWithHint(label: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
            Hint(hint)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
internal fun <T> Choice(options: List<T>, selected: T, onSelect: (T) -> Unit, rows: Int = 1, label: @Composable (T) -> String) {
    // Many options with long names are spread over several rows instead of being cut off.
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in options.chunked((options.size + rows - 1) / rows)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                row.forEachIndexed { index, option ->
                    SegmentedButton(
                        selected = selected == option,
                        onClick = { onSelect(option) },
                        shape = SegmentedButtonDefaults.itemShape(index, row.size),
                        icon = {},
                    ) { Text(label(option), maxLines = 1) }
                }
            }
        }
    }
}

@StringRes
internal fun clockStyleLabel(style: ClockStyle): Int = when (style) {
    ClockStyle.Digital -> R.string.clock_digital
    ClockStyle.Radio -> R.string.clock_radio
    ClockStyle.Flip -> R.string.clock_flip
    ClockStyle.Analog -> R.string.clock_analog
    ClockStyle.Forest -> R.string.clock_forest
    ClockStyle.Seventies -> R.string.clock_seventies
    ClockStyle.Photos -> R.string.clock_photos
    ClockStyle.Minimal -> R.string.clock_minimal
}

@StringRes
internal fun clockColorLabel(color: ClockColor): Int = when (color) {
    ClockColor.White -> R.string.color_white
    ClockColor.Red -> R.string.color_red
    ClockColor.Amber -> R.string.color_amber
    ClockColor.Green -> R.string.color_green
    ClockColor.Blue -> R.string.color_blue
}

/** Only the digits of [text], and no more than a number here can have. */
internal fun digits(text: String) = text.filter { it in '0'..'9' }.take(MAX_NUMBER_DIGITS)

/** What a [ShortField] takes, whatever the keyboard or a paste offers. */
internal enum class ShortInput(val keyboard: KeyboardType) {
    Number(KeyboardType.Number),
    Time(KeyboardType.Ascii),
    Plain(KeyboardType.Text),
    ;

    fun accepted(text: String): String = when (this) {
        Number -> digits(text)
        Time -> text.filter { it in '0'..'9' || it == ':' }.take(TIME_LENGTH)
        Plain -> text
    }
}

/** A one-line field without a hint of its own, as several of them stand side by side. */
@Composable
internal fun ShortField(
    value: String,
    onChange: (String) -> Unit,
    wrong: Boolean,
    @StringRes label: Int,
    modifier: Modifier = Modifier,
    input: ShortInput = ShortInput.Number,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(input.accepted(it)) },
        singleLine = true,
        isError = wrong,
        label = { Text(stringResource(label)) },
        keyboardOptions = KeyboardOptions(keyboardType = input.keyboard, imeAction = ImeAction.Next),
        modifier = modifier,
    )
}

/**
 * A field for a password or token. Every character is hidden at once, whatever Android is set to:
 * a panel on the wall is read by whoever stands beside it.
 *
 * @param value what the field starts with; from then on it holds its own text and reports changes.
 */
@Composable
internal fun SecretField(
    value: String,
    onChange: (String) -> Unit,
    @StringRes label: Int,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Done,
    placeholder: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
) {
    val field = remember { TextFieldState(value) }
    val report by rememberUpdatedState(onChange)
    LaunchedEffect(field) {
        // The first one is the text the field came with.
        snapshotFlow { field.text.toString() }.drop(1).collect { report(it) }
    }
    OutlinedSecureTextField(
        state = field,
        label = { Text(stringResource(label)) },
        placeholder = placeholder,
        supportingText = supportingText,
        textObfuscationMode = TextObfuscationMode.Hidden,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = imeAction),
        // The field hides its text from the eye only and hands it to accessibility services as it is.
        modifier = modifier.semantics { editableText = AnnotatedString(HIDDEN_CHARACTER.repeat(field.text.length)) },
    )
}

@Composable
internal fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
        ValueSlider(value, range, onChange)
    }
}
