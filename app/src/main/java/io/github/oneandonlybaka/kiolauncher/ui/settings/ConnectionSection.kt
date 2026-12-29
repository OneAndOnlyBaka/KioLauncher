// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.settings

import androidx.annotation.StringRes
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.setup.SetupForm
import io.github.oneandonlybaka.kiolauncher.assist.HaException
import io.github.oneandonlybaka.kiolauncher.assist.HaFailure
import io.github.oneandonlybaka.kiolauncher.assist.HaSocket
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.HomeAccess
import io.github.oneandonlybaka.kiolauncher.data.Plaintext
import io.github.oneandonlybaka.kiolauncher.device.LocalNetwork
import io.github.oneandonlybaka.kiolauncher.mqtt.CertPin
import io.github.oneandonlybaka.kiolauncher.mqtt.MqttStatus
import io.github.oneandonlybaka.kiolauncher.setup.SetupPages
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The broker, the access to Home Assistant and the setup page.
 *
 * @param hasMqttPassword whether a broker password is stored (it is never shown).
 * @param hasHaToken whether a Home Assistant token is stored (it is never shown).
 */
@Composable
internal fun ConnectionSection(
    form: SettingsFormState,
    mqttStatus: MqttStatus,
    hasMqttPassword: Boolean,
    hasHaToken: Boolean,
    deviceId: String,
) {
    SectionTitle(stringResource(R.string.mqtt))
    Hint(mqttStatusText(mqttStatus))
    BrokerAddress(form)
    SwitchRow(stringResource(R.string.mqtt_tls), form.mqttTls) { on ->
        form.mqttTls = on
        // The usual port goes with it; one of the broker's own stays.
        if (form.mqttPortNumber == (if (on) Config.PLAIN_MQTT_PORT else Config.DEFAULT_MQTT_PORT)) {
            form.mqttPort = (if (on) Config.DEFAULT_MQTT_PORT else Config.PLAIN_MQTT_PORT).toString()
        }
    }
    BrokerCertificate(form, offered = (mqttStatus as? MqttStatus.Failed)?.certificate)
    BrokerAccount(form, hasMqttPassword)
    OutlinedTextField(
        value = form.deviceName,
        onValueChange = { form.deviceName = it.take(SetupForm.MAX_NAME) },
        singleLine = true,
        label = { Text(stringResource(R.string.device_name)) },
        supportingText = { Text(stringResource(R.string.device_name_hint, deviceId)) },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = form.mqttTopic,
        onValueChange = { form.mqttTopic = it },
        singleLine = true,
        isError = !form.mqttTopicValid,
        label = { Text(stringResource(R.string.mqtt_topic)) },
        supportingText = { Text(stringResource(R.string.mqtt_topic_hint, "kiolauncher/$deviceId")) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth().onFocusChanged { form.mqttTopicTyping = it.isFocused },
    )
    SwitchRowWithHint(
        stringResource(R.string.remote_config),
        stringResource(R.string.remote_config_hint),
        form.remoteConfig,
    ) { form.remoteConfig = it }

    SectionTitle(stringResource(R.string.ha_access))
    Hint(stringResource(R.string.ha_access_hint))
    HomeAssistantAccess(form, hasHaToken)
    if (hasHaToken) AccessCheck()

    SectionTitle(stringResource(R.string.plain_title))
    AllowPlaintext(form)

    SectionTitle(stringResource(R.string.signature_title))
    SignedCommands(form)

    SectionTitle(stringResource(R.string.setup_web))
    SetupWeb()
}

/** The consent to unencrypted connections, and as long as there are any, which. */
@Composable
private fun AllowPlaintext(form: SettingsFormState) {
    SwitchRowWithHint(stringResource(R.string.allow_plain), stringResource(R.string.allow_plain_hint), form.allowPlain) { form.allowPlain = it }
    val config by kioApp().settings.config.collectAsStateWithLifecycle(null)
    val wanted = config?.let(Plaintext::wanted).orEmpty()
    if (wanted.isNotEmpty()) {
        val names = wanted.map { stringResource(it.label) }.joinToString()
        Text(
            stringResource(if (form.allowPlain) R.string.plain_in_use else R.string.plain_refused, names),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@get:StringRes
private val Plaintext.label
    get() = when (this) {
        Plaintext.Broker -> R.string.mqtt_host
        Plaintext.HomeAssistant -> R.string.assist_url
        Plaintext.Dashboard -> R.string.dashboard_url
    }

@Composable
private fun BrokerAddress(form: SettingsFormState) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = form.mqttHost,
            onValueChange = {
                form.mqttHost = it
                // Accepted for one broker: it does not carry over to another address.
                form.mqttCertPin = ""
            },
            singleLine = true,
            isError = !form.mqttHostValid,
            label = { Text(stringResource(R.string.mqtt_host)) },
            placeholder = { Text("192.168.1.10") },
            supportingText = { Text(stringResource(R.string.mqtt_host_hint)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
            modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            value = form.mqttPort,
            onValueChange = {
                form.mqttPort = digits(it)
                form.mqttCertPin = ""
            },
            singleLine = true,
            isError = form.mqttPortNumber == null,
            label = { Text(stringResource(R.string.mqtt_port)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
            modifier = Modifier.width(140.dp),
        )
    }
}

/** @param offered the certificate the broker showed, if it is one that Android does not know. */
@Composable
private fun BrokerCertificate(form: SettingsFormState, offered: String?) {
    val accepted = form.mqttCertPin
    // A certificate other than the accepted one comes first: the accepted one no
    // longer says anything about this broker.
    if (form.mqttTls && offered != null && offered != accepted) {
        Hint(stringResource(if (accepted.isEmpty()) R.string.mqtt_cert_unknown else R.string.mqtt_cert_changed, offered))
        OutlinedButton(onClick = { form.mqttCertPin = offered }) { Text(stringResource(R.string.mqtt_cert_trust)) }
    } else if (form.mqttTls && accepted.isNotEmpty()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Hint(stringResource(R.string.mqtt_cert_trusted, CertPin.short(accepted))) }
            TextButton(onClick = { form.mqttCertPin = "" }) { Text(stringResource(R.string.mqtt_cert_forget)) }
        }
    }
}

@Composable
private fun BrokerAccount(form: SettingsFormState, hasMqttPassword: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = form.mqttUser,
            onValueChange = { form.mqttUser = it.take(SetupForm.MAX_USER) },
            singleLine = true,
            label = { Text(stringResource(R.string.mqtt_user)) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.weight(1f),
        )
        SecretField(
            value = form.mqttPassword,
            onChange = {
                form.mqttPassword = it
                form.mqttPasswordEdited = true
            },
            label = R.string.mqtt_password,
            // Below the field, not as its placeholder: that one shows only while the field has the focus, and
            // a stored password looked like none.
            supportingText = {
                if (hasMqttPassword && !form.mqttPasswordEdited) Text(stringResource(R.string.mqtt_password_stored))
            },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun HomeAssistantAccess(form: SettingsFormState, hasHaToken: Boolean) {
    val address = form.haUrlNormalized
    val plain = Plaintext.isPlain(address.orEmpty())
    OutlinedTextField(
        value = form.haUrl,
        onValueChange = { form.haUrl = it },
        singleLine = true,
        isError = address == null,
        label = { Text(stringResource(R.string.assist_url)) },
        supportingText = {
            val toConfirm = form.haUrlToConfirm
            Text(
                if (toConfirm.isNotEmpty()) stringResource(R.string.assist_url_confirm, toConfirm)
                else stringResource(
                    when {
                        plain && !form.allowPlain -> R.string.plain_address_refused
                        plain && (hasHaToken || form.haToken.isNotEmpty()) -> R.string.assist_url_plain
                        else -> R.string.assist_url_hint
                    },
                ),
            )
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )
    SecretField(
        value = form.haToken,
        onChange = {
            form.haToken = it
            form.haTokenEdited = true
        },
        label = R.string.assist_token,
        supportingText = {
            Column {
                if (hasHaToken && !form.haTokenEdited) Text(stringResource(R.string.mqtt_password_stored))
                Text(stringResource(R.string.assist_token_hint))
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * Tries the stored address and token on request. Not by itself: a wrong token sent again and again
 * while somebody is typing could get the tablet banned by Home Assistant.
 */
@Composable
private fun AccessCheck() {
    val app = kioApp()
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    OutlinedButton(
        enabled = !busy,
        onClick = {
            busy = true
            result = R.string.mqtt_status_connecting
            scope.launch {
                result = accessResult(HomeAccess.of(app.settings.config.first(), app.secrets.haToken.value))
                busy = false
            }
        },
    ) { Text(stringResource(R.string.ha_check)) }
    // Only the certificate's text has a place for a name.
    result?.let { Hint(stringResource(it, "Home Assistant")) }
}

private suspend fun accessResult(home: HomeAccess): Int = try {
    HaSocket.connect(home).close()
    R.string.ha_check_ok
} catch (e: HaException) {
    when (e.failure) {
        HaFailure.NoAddress -> R.string.assist_problem_address
        HaFailure.Plain -> R.string.assist_problem_plain
        HaFailure.NoToken -> R.string.assist_problem_token
        HaFailure.BadToken -> R.string.assist_problem_bad_token
        HaFailure.BadCertificate -> R.string.certificate_unknown
        HaFailure.Unreachable -> R.string.assist_problem_unreachable
    }
}

/** The switch for the setup page, and while it is on where to find it and the code it asks for. */
@Composable
private fun SetupWeb() {
    val server = kioApp().setupServer
    val state by server.state.collectAsStateWithLifecycle()
    var failed by remember { mutableStateOf(false) }
    var refused by remember { mutableStateOf(false) }
    var starting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    fun open() {
        if (starting) return
        starting = true
        // The first time the tablet makes a certificate, which takes a moment.
        scope.launch {
            failed = !server.start()
            starting = false
        }
    }
    val askLocalNetwork = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        refused = !granted
        if (granted) open()
    }
    SwitchRowWithHint(
        stringResource(R.string.setup_web_switch),
        stringResource(R.string.setup_web_hint),
        checked = state != null || starting,
    ) { on ->
        when {
            !on -> server.stop()
            // Without it Android 17 lets nobody in the network reach the page.
            LocalNetwork.missing(context) -> askLocalNetwork.launch(LocalNetwork.PERMISSION)
            else -> open()
        }
    }
    if (failed && state == null) Hint(stringResource(R.string.setup_web_failed))
    if (refused && state == null) Hint(stringResource(R.string.setup_web_no_permission))
    state?.let { open ->
        val where = if (open.addresses.isEmpty()) {
            stringResource(R.string.setup_web_no_address, open.port)
        } else {
            stringResource(R.string.setup_web_address, open.addresses.joinToString("  ·  ") { "https://$it:${open.port}" })
        }
        Text(where, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        Text(
            stringResource(R.string.setup_web_show_code, open.code.chunked(3).joinToString(" ")),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Hint(SetupPages.certificateText(context, open.certificate))
        Hint(stringResource(if (open.certificate.own) R.string.setup_web_fingerprint_own else R.string.setup_web_fingerprint))
        // In two rows of the same length, so that it can be compared piece by piece.
        Text(
            open.certificate.fingerprint.chunked(open.certificate.fingerprint.length / 2 + 1).joinToString("\n") { it.trimEnd(':') },
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
    // Also here, for the case that no browser accepts the uploaded one any more.
    val uploaded by kioApp().secrets.setupIdentity.collectAsStateWithLifecycle()
    if (uploaded.isNotEmpty()) {
        OutlinedButton(onClick = { scope.launch { server.useTabletCertificate() } }) { Text(stringResource(R.string.setup_cert_reset)) }
    }
}
