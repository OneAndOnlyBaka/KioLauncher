// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.dashboard

import android.net.http.SslError
import org.junit.Assert.assertEquals
import org.junit.Test

class CertificateProblemTest {

    @Test
    fun `names the problem behind each code`() {
        assertEquals(CertificateProblem.UnknownAuthority, CertificateProblem.of(SslError.SSL_UNTRUSTED))
        assertEquals(CertificateProblem.WrongName, CertificateProblem.of(SslError.SSL_IDMISMATCH))
        for (code in listOf(SslError.SSL_NOTYETVALID, SslError.SSL_EXPIRED, SslError.SSL_DATE_INVALID)) {
            assertEquals(CertificateProblem.WrongDate, CertificateProblem.of(code))
        }
    }

    @Test
    fun `anything else counts as refused`() {
        assertEquals(CertificateProblem.Refused, CertificateProblem.of(SslError.SSL_INVALID))
        assertEquals(CertificateProblem.Refused, CertificateProblem.of(99))
    }
}
