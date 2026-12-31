// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import android.content.Context
import android.net.Uri
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.data.Settings
import io.github.oneandonlybaka.kiolauncher.ui.clock.TimeFormat
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Setting signatures up, for the settings at the tablet and for the setup page: making the key and
 * handing out what Home Assistant needs. The key leaves the tablet in the file and over the setup page's interface only.
 */
class SignatureSetup(private val context: Context, private val settings: Settings, private val secrets: Secrets) {
    val hasKey get() = secrets.signatureKey.value.isNotEmpty()

    /**
     * Makes a key, in the place of the one there is. Home Assistant has to show anew that it has it; a switch
     * that asks for signatures stays on, so nothing unsigned gets in while the file is on its way.
     */
    suspend fun newKey() = withContext(NonCancellable) {
        secrets.setSignatureKey(Signature.newKey())
        settings.update { it.copy(signatureChecked = false) }
    }

    /** The whole file for Home Assistant, or null without a key. */
    fun file(config: Config): String? = secrets.signatureKey.value.takeIf { it.isNotEmpty() }?.let { SignatureFile.text(base(config), it) }

    /** This tablet's line for a file that is there already, or null without a key. */
    fun line(config: Config): String? = secrets.signatureKey.value.takeIf { it.isNotEmpty() }?.let { SignatureFile.line(base(config), it).trim() }

    suspend fun save(to: Uri, config: Config): Boolean = withContext(Dispatchers.IO) {
        val text = file(config) ?: return@withContext false
        runCatching { context.contentResolver.openOutputStream(to, "wt")!!.use { it.write(text.toByteArray()) } }.isSuccess
    }

    /** What to say about the last try of the key. */
    fun status(config: Config, check: SignatureCheck?): String = when (check) {
        is SignatureCheck.Fine -> {
            val time = Instant.ofEpochMilli(check.at).atZone(ZoneId.systemDefault())
            context.getString(R.string.signature_check_fine, TimeFormat.text(time.hour, time.minute))
        }
        SignatureCheck.WrongKey -> context.getString(R.string.signature_check_wrong_key)
        is SignatureCheck.ClockOff -> context.getString(R.string.signature_check_clock, kotlin.math.abs(check.seconds))
        SignatureCheck.Unsigned -> context.getString(R.string.signature_check_unsigned)
        null -> context.getString(if (config.signatureChecked) R.string.signature_check_before else R.string.signature_check_never)
    }

    /** Topic and key for a program that signs itself, or null without a key. */
    fun shared(config: Config): Pair<String, String>? = secrets.signatureKey.value.takeIf { it.isNotEmpty() }?.let { base(config) to it }

    /** Where the tablet's messages lie. */
    fun topic(config: Config): String = base(config)

    private fun base(config: Config) = Topics(config.deviceId, config.mqttTopic).base

    companion object {
        /** Whether signatures may be asked for: Home Assistant has shown that it can sign, or they are asked for already. */
        fun mayRequire(config: Config) = config.signedOnly || config.signatureChecked

        /** [wanted] as far as it is allowed for the tablet with [stored]. Switching off always is. */
        fun required(stored: Config, wanted: Boolean) = wanted && mayRequire(stored)
    }
}
