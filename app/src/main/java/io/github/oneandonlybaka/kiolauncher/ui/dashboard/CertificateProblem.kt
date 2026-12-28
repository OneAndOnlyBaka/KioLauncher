// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.dashboard

import android.net.http.SslError
import androidx.annotation.StringRes
import io.github.oneandonlybaka.kiolauncher.R

/** Why the web view refuses the certificate of the dashboard's server, with a text that says what to do. */
enum class CertificateProblem(@StringRes val text: Int) {
    UnknownAuthority(R.string.certificate_unknown),
    WrongDate(R.string.certificate_date),
    WrongName(R.string.certificate_name),

    /**
     * Everything the web view has no code of its own for. At home that is mostly an authority of
     * one's own in Android's system store: the web view then takes it for a public one, and those
     * may not vouch for names that exist only at home.
     */
    Refused(R.string.certificate_refused),
    ;

    companion object {
        /** [primaryError] is what [SslError.getPrimaryError] says. */
        fun of(primaryError: Int): CertificateProblem = when (primaryError) {
            SslError.SSL_UNTRUSTED -> UnknownAuthority
            SslError.SSL_NOTYETVALID, SslError.SSL_EXPIRED, SslError.SSL_DATE_INVALID -> WrongDate
            SslError.SSL_IDMISMATCH -> WrongName
            else -> Refused
        }
    }
}
