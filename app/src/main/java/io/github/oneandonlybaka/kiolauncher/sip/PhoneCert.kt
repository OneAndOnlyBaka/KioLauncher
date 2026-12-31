// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sip

import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.mqtt.CertPin
import java.util.Base64

/** The telephone system's certificate as the settings and the setup page speak of it. */
object PhoneCert {
    /** The fingerprint to compare and accept it by; empty if [encoded] is none. */
    fun fingerprint(encoded: String): String =
        runCatching { Base64.getDecoder().decode(encoded) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let(CertPin::fingerprint).orEmpty()

    /**
     * [shown] if there is something to say about it: it is from the [server] that is entered now, not from the one
     * before, and not the one just [accepted], with which signing in is still to begin.
     */
    fun relevant(shown: PhoneCertificate?, server: String, accepted: String): PhoneCertificate? =
        shown?.takeIf { it.server == server.trim() && !(it.fault == CertificateFault.Unknown && it.encoded == accepted) }

    /** Whether accepting [shown] helps: it is the telephone system's own, valid, and not the one accepted already. */
    fun acceptable(shown: PhoneCertificate?, accepted: String): Boolean =
        shown != null && shown.fault == CertificateFault.Unknown && shown.encoded != accepted && fingerprint(shown.encoded).isNotEmpty()

    /** What to say about a certificate that was refused while [accepted] was the accepted one, if any. */
    fun explanation(shown: PhoneCertificate, accepted: String): Int = when {
        // Whatever else is wrong with it: it is not the one that was accepted.
        accepted.isNotEmpty() && shown.encoded != accepted -> R.string.phone_cert_changed
        shown.fault == CertificateFault.Authority -> R.string.phone_cert_authority
        shown.fault == CertificateFault.Expired -> R.string.phone_cert_expired
        else -> R.string.phone_cert_unknown
    }

    /** [now] without the accepted certificate if it is no longer about the telephone system it was accepted for. */
    fun kept(before: Config, now: Config): String =
        if (now.sipTransport == "tls" && now.sipServer == before.sipServer) now.sipCert else ""
}
