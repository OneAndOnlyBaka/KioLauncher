// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.setup.SetupForm
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.mqtt.CertPin
import io.github.oneandonlybaka.kiolauncher.sip.PhoneCert
import io.github.oneandonlybaka.kiolauncher.sip.PhoneCertificate
import io.github.oneandonlybaka.kiolauncher.sip.PhoneLink
import io.github.oneandonlybaka.kiolauncher.sip.PhoneStatus

private val SIP_TRANSPORTS = listOf("udp", "tcp", "tls")

/** The telephone: whether it is on, how it is doing, the SIP account and the door intercom. */
@Composable
internal fun PhoneSection(form: SettingsFormState, phone: PhoneLink, secrets: Secrets) {
    SectionTitle(stringResource(R.string.phone))
    SwitchRow(stringResource(R.string.phone_enabled), form.sipEnabled) { form.sipEnabled = it }
    val status by phone.status.collectAsStateWithLifecycle()
    Hint(stringResource(R.string.phone_hint) + " " + phoneStatusText(status))
    val needsSetup by phone.needsSetup.collectAsStateWithLifecycle()
    if (needsSetup) {
        val context = LocalContext.current
        Hint(stringResource(R.string.phone_needs_setup))
        OutlinedButton(onClick = { phone.setup(context) }) { Text(stringResource(R.string.phone_setup)) }
    }
    if (form.sipEnabled) {
        SipAccount(form, secrets)
        Choice(SIP_TRANSPORTS, form.sipTransport, { form.sipTransport = it }) { it.uppercase() }
        val shown by phone.certificate.collectAsStateWithLifecycle()
        if (form.sipTransport == "tls") PhoneCertificateRows(form, PhoneCert.relevant(shown, form.sipServer, form.sipCert))
        DoorIntercom(form)
        CallTargets(form)
    }
}

/** @param shown the certificate over which signing in fails, if it is that. */
@Composable
private fun PhoneCertificateRows(form: SettingsFormState, shown: PhoneCertificate?) {
    val accepted = form.sipCert
    if (shown != null) Hint(stringResource(PhoneCert.explanation(shown, accepted), PhoneCert.fingerprint(shown.encoded)))
    if (shown != null && PhoneCert.acceptable(shown, accepted)) {
        OutlinedButton(onClick = { form.sipCert = shown.encoded }) { Text(stringResource(R.string.mqtt_cert_trust)) }
    }
    if (accepted.isNotEmpty()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Hint(stringResource(R.string.phone_cert_trusted, CertPin.short(PhoneCert.fingerprint(accepted)))) }
            TextButton(onClick = { form.sipCert = "" }) { Text(stringResource(R.string.mqtt_cert_forget)) }
        }
    }
}

@Composable
private fun phoneStatusText(status: PhoneStatus): String = when (status) {
    PhoneStatus.Off -> stringResource(R.string.phone_status_off)
    PhoneStatus.Connecting -> stringResource(R.string.phone_status_connecting)
    PhoneStatus.Ready -> stringResource(R.string.phone_status_ready)
    is PhoneStatus.Failed -> stringResource(R.string.phone_status_failed, status.reason)
    PhoneStatus.Missing -> stringResource(R.string.phone_status_missing)
}

@Composable
private fun SipAccount(form: SettingsFormState, secrets: Secrets) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        OutlinedTextField(
            value = form.sipServer,
            onValueChange = {
                form.sipServer = it.filterNot(Char::isWhitespace)
                // Accepted for one telephone system: it does not carry over to another address.
                form.sipCert = ""
            },
            singleLine = true,
            isError = !form.sipServerValid,
            label = { Text(stringResource(R.string.phone_server)) },
            supportingText = { Text(stringResource(R.string.phone_server_hint)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
            modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            value = form.sipUser,
            onValueChange = { form.sipUser = it.filterNot(Char::isWhitespace) },
            singleLine = true,
            isError = !form.sipUserValid,
            label = { Text(stringResource(R.string.mqtt_user)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
            modifier = Modifier.weight(1f),
        )
        SecretField(
            value = form.sipPassword,
            onChange = { form.sipPassword = it },
            label = R.string.mqtt_password,
            imeAction = ImeAction.Next,
            supportingText = {
                val stored by secrets.sipPassword.collectAsStateWithLifecycle()
                if (stored.isNotEmpty()) Text(stringResource(R.string.mqtt_password_stored))
            },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun DoorIntercom(form: SettingsFormState) {
    OutlinedTextField(
        value = form.sipDoorNumber,
        onValueChange = { form.sipDoorNumber = it.filterNot(Char::isWhitespace).take(SetupForm.MAX_DOOR_NUMBER) },
        singleLine = true,
        label = { Text(stringResource(R.string.phone_door_number)) },
        supportingText = { Text(stringResource(R.string.phone_door_number_hint)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = form.sipDoorButtons,
        onValueChange = { form.sipDoorButtons = it },
        minLines = 2,
        isError = !form.sipDoorButtonsValid,
        label = { Text(stringResource(R.string.phone_door_buttons)) },
        supportingText = { Text(stringResource(R.string.phone_door_buttons_hint)) },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun CallTargets(form: SettingsFormState) {
    OutlinedTextField(
        value = form.sipTargets,
        onValueChange = { form.sipTargets = it },
        minLines = 2,
        isError = !form.sipTargetsValid,
        label = { Text(stringResource(R.string.phone_targets)) },
        supportingText = { Text(stringResource(R.string.phone_targets_hint)) },
        modifier = Modifier.fillMaxWidth(),
    )
    SwitchRow(stringResource(R.string.phone_remote_calls), form.sipRemoteCalls) { form.sipRemoteCalls = it }
    Hint(stringResource(R.string.phone_remote_calls_hint))
}
