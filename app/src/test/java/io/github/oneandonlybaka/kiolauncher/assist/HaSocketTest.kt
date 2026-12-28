// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.assist

import java.io.IOException
import java.security.cert.CertificateException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HaSocketTest {
    @Test
    fun aRefusedCertificateIsToldFromOtherFailures() {
        val refused = SSLHandshakeException("handshake").apply { initCause(CertificateException("no trust anchor")) }
        assertTrue(HaSocket.isCertificateProblem(refused))
        assertTrue(HaSocket.isCertificateProblem(SSLPeerUnverifiedException("other name")))
        assertFalse(HaSocket.isCertificateProblem(SSLHandshakeException("no common protocol")))
        assertFalse(HaSocket.isCertificateProblem(IOException("refused")))
    }
}
