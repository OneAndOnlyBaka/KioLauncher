// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.device.LocalNetwork
import io.github.oneandonlybaka.kiolauncher.setup.Pairing
import io.github.oneandonlybaka.kiolauncher.setup.SetupServer
import kotlinx.coroutines.launch

/** Switching the setup page on, with the question Android wants asked first and what went wrong. */
internal class SetupStart(val busy: Boolean, private val problem: Int?, val begin: () -> Unit) {
    /** To be shown while the page is off. */
    @Composable
    fun Problem() {
        problem?.let { Hint(stringResource(it, SetupServer.PORT)) }
    }
}

@Composable
internal fun rememberSetupStart(): SetupStart {
    val server = kioApp().setupServer
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<Int?>(null) }
    fun open() {
        if (busy) return
        busy = true
        // The first time the tablet makes a certificate, which takes a moment.
        scope.launch {
            problem = when (server.start()) {
                SetupServer.Start.On -> null
                SetupServer.Start.NoCertificate -> R.string.setup_web_failed
                SetupServer.Start.PortTaken -> R.string.setup_web_port_taken
            }
            busy = false
        }
    }
    val askLocalNetwork = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) open() else problem = R.string.setup_web_no_permission
    }
    return SetupStart(busy, problem) {
        // Without it Android 17 lets nobody in the network reach the page.
        if (LocalNetwork.missing(context)) askLocalNetwork.launch(LocalNetwork.PERMISSION) else open()
    }
}

/** Lets Home Assistant's integration set the tablet up: a button, then the address and the code to enter there. */
@Composable
fun ConnectPart(modifier: Modifier = Modifier) {
    val server = kioApp().setupServer
    val state by server.state.collectAsStateWithLifecycle()
    val start = rememberSetupStart()
    val scope = rememberCoroutineScope()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val open = state
        when {
            open == null -> {
                Hint(stringResource(R.string.connect_hint))
                Button(onClick = start.begin, enabled = !start.busy) { Text(stringResource(R.string.connect_button)) }
                start.Problem()
            }
            open.paired -> Text(stringResource(R.string.connect_paired), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
            // Whoever has the key of an uploaded one could sit in between unnoticed.
            open.certificate.own -> {
                Hint(stringResource(R.string.connect_own_certificate))
                OutlinedButton(onClick = { scope.launch { server.useTabletCertificate() } }) { Text(stringResource(R.string.setup_cert_reset)) }
            }
            open.addresses.isEmpty() -> Hint(stringResource(R.string.setup_web_no_address, open.port))
            else -> {
                Text(stringResource(R.string.connect_steps), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
                Text(
                    stringResource(R.string.connect_address, open.addresses.joinToString("  ·  ")),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Hint(stringResource(R.string.connect_code))
                Text(
                    Pairing.shown(open.pairingCode),
                    style = MaterialTheme.typography.headlineLarge.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (open != null) OutlinedButton(onClick = server::stop) { Text(stringResource(R.string.cancel)) }
    }
}
