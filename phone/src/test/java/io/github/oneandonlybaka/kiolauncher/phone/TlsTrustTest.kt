// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.phone

import io.github.oneandonlybaka.kiolauncher.sip.CertificateFault
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.time.Instant
import java.util.Base64
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What is said about a certificate over which signing in failed. The ones here were made for this test and are valid from 2026 to 2046. */
class TlsTrustTest {
    private val own =
        "MIIBYDCCAQagAwIBAgIUbtCUKyc4AaKAKsdeSzxzvOQzUlwwCgYIKoZIzj0EAwIwFjEUMBIGA1UEAwwLcGJ4LmV4YW1wbGUwHhcN" +
        "MjYwMTAxMDAwMDAwWhcNNDYwMTAxMDAwMDAwWjAWMRQwEgYDVQQDDAtwYnguZXhhbXBsZTBZMBMGByqGSM49AgEGCCqGSM49AwEH" +
        "A0IABKbZxooTc+15a17uHZhRSiJ6ukogN4ifqRHO0Ov1uRyNpPdwLcvQYM75O+1XQWIx/rLL4WumbUfR8OV0wf4YNxCjMjAwMB0G" +
        "A1UdDgQWBBRyqWu6mbFQrL9PCdCyRAxDGQ+cJzAPBgNVHRMBAf8EBTADAQH/MAoGCCqGSM49BAMCA0gAMEUCIAjE+xAH7c/9z/iS" +
        "qojTwVvYn04ppOLwvG+pAUEW0qR7AiEA4eWEd5Nm9C3Io1tudWheWwM8ZJabFaJjgc++2z93cbY="
    private val issued =
        "MIIBdjCCARygAwIBAgIUchvY28PNS98BncxEAxZOi8L0ROYwCgYIKoZIzj0EAwIwHDEaMBgGA1UEAwwRRXhhbXBsZSBhdXRob3Jp" +
        "dHkwHhcNMjYwMTAxMDAwMDAwWhcNNDYwMTAxMDAwMDAwWjAWMRQwEgYDVQQDDAtwYnguZXhhbXBsZTBZMBMGByqGSM49AgEGCCqG" +
        "SM49AwEHA0IABDBYejtx3M01yBZ1KdFiJZ9wHShlHcYre184FAUN5blUrgck6G4Suvzb4PvtDV8VHdaoRhh/lysL6aKt+da4p8Wj" +
        "QjBAMB0GA1UdDgQWBBRh512clTvxGm2/z7ffEdbRmDLr+zAfBgNVHSMEGDAWgBQGuSH2ycmwqLF4ovj9DJMcwx432TAKBggqhkjO" +
        "PQQDAgNIADBFAiEA90yRsIl6BpcHJ3E+9Tz4UmZHsED8OiuyQvu2lw+g0DoCIB6p/SlUpYUKDIVQvOrMHWPMM3wCeuxYfMgoFy4v" +
        "czm0"

    /** Subject and issuer have the same name, but it is signed with the key of somebody else. */
    private val sameName =
        "MIIBfDCCASKgAwIBAgIUWLP0cqdWYAukhpu2SpW5yJLpCmUwCgYIKoZIzj0EAwIwHDEaMBgGA1UEAwwRRXhhbXBsZSBhdXRob3Jp" +
        "dHkwHhcNMjYwMTAxMDAwMDAwWhcNNDYwMTAxMDAwMDAwWjAcMRowGAYDVQQDDBFFeGFtcGxlIGF1dGhvcml0eTBZMBMGByqGSM49" +
        "AgEGCCqGSM49AwEHA0IABOojwhHZ2Z168rEiiowhXGCCpCR3eVnD2TRL419tgHWumvUeP0v8FrMkxOmNZbt/EUm+QK/o7vjlXcGp" +
        "wIUMvoejQjBAMB0GA1UdDgQWBBRH1/CGQDZ5WeMrWztHXQX/kB/+ZTAfBgNVHSMEGDAWgBQGuSH2ycmwqLF4ovj9DJMcwx432TAK" +
        "BggqhkjOPQQDAgNIADBFAiAoVcdtLN4+ACSvxA7rsRwuXF/H/2+DvyLgiDNsBNkkJwIhAL2q/eujbA+B2nevhwOVMVO62kjpqaRs" +
        "yC0vqf7l9T+c"

    private fun read(pem: String) = CertificateFactory.getInstance("X.509").generateCertificate(pem.byteInputStream()) as X509Certificate
    private fun certificate(encoded: String) = read(TlsTrust.pem(encoded))
    private val now = Date.from(Instant.parse("2030-01-01T00:00:00Z"))
    private val early = Date.from(Instant.parse("2025-12-31T00:00:00Z"))
    private val late = Date.from(Instant.parse("2046-01-02T00:00:00Z"))

    @Test
    fun oneTheTelephoneSystemMadeItselfCanBeAccepted() {
        assertEquals(CertificateFault.Unknown, TlsTrust.fault(certificate(own), accepted = false, now))
        // Accepted already: whatever makes signing in fail, it is not that.
        assertNull(TlsTrust.fault(certificate(own), accepted = true, now))
    }

    @Test
    fun acceptingDoesNotHelpWhereTheDateIsWrong() {
        for (accepted in listOf(false, true)) for (date in listOf(early, late)) {
            assertEquals(CertificateFault.Expired, TlsTrust.fault(certificate(own), accepted, date))
        }
    }

    @Test
    fun oneIssuedBySomebodyElseIsNeverOffered() {
        for (encoded in listOf(issued, sameName)) for (date in listOf(early, now, late)) {
            assertEquals(CertificateFault.Authority, TlsTrust.fault(certificate(encoded), accepted = false, date))
        }
    }

    @Test
    fun whatIsHandedToTheLibraryIsTheSameCertificate() {
        assertEquals(own, Base64.getEncoder().encodeToString(certificate(own).encoded))
        // Several behind each other are read one by one, as the list of Android is.
        val both = CertificateFactory.getInstance("X.509").generateCertificates((TlsTrust.pem(own) + TlsTrust.pem(issued)).byteInputStream())
        assertEquals(2, both.size)
    }

    @Test
    fun thePortIsTheOneForTlsUnlessAnotherIsGiven() {
        assertEquals("pbx.example" to 5061, TlsTrust.address("pbx.example"))
        assertEquals("pbx.example" to 5071, TlsTrust.address("pbx.example:5071"))
        for (port in listOf("", "0", "65536", "x")) assertEquals("pbx.example" to 5061, TlsTrust.address("pbx.example:$port"))
    }
}
