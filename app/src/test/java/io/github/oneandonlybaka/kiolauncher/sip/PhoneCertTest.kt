// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sip

import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.data.Config
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneCertTest {
    private fun shown(fault: CertificateFault, encoded: String = "AQID") = PhoneCertificate(encoded, fault, "pbx:5061")

    @Test
    fun theFingerprintIsThatOfTheCertificateItself() {
        // printf "\\1\\2\\3" | sha256sum
        assertTrue(PhoneCert.fingerprint("AQID").startsWith("03:90:58:C6:F2:C0:CB:49"))
        assertEquals("", PhoneCert.fingerprint(""))
        assertEquals("", PhoneCert.fingerprint("not base64!"))
    }

    @Test
    fun onlyAnUnknownOneTheTelephoneSystemMadeItselfIsOffered() {
        assertTrue(PhoneCert.acceptable(shown(CertificateFault.Unknown), accepted = ""))
        assertTrue(PhoneCert.acceptable(shown(CertificateFault.Unknown), accepted = "BBBB"))
        assertFalse(PhoneCert.acceptable(shown(CertificateFault.Unknown), accepted = "AQID"))
        assertFalse(PhoneCert.acceptable(shown(CertificateFault.Authority), accepted = ""))
        assertFalse(PhoneCert.acceptable(shown(CertificateFault.Expired), accepted = ""))
        assertFalse(PhoneCert.acceptable(shown(CertificateFault.Unknown, "not base64!"), accepted = ""))
        assertFalse(PhoneCert.acceptable(null, accepted = ""))
    }

    @Test
    fun anotherOneThanTheAcceptedIsAWarningWhateverElseIsWrongWithIt() {
        for (fault in CertificateFault.entries) {
            assertEquals(R.string.phone_cert_changed, PhoneCert.explanation(shown(fault), accepted = "BBBB"))
        }
        assertEquals(R.string.phone_cert_expired, PhoneCert.explanation(shown(CertificateFault.Expired), accepted = "AQID"))
        assertEquals(R.string.phone_cert_unknown, PhoneCert.explanation(shown(CertificateFault.Unknown), accepted = ""))
        assertEquals(R.string.phone_cert_authority, PhoneCert.explanation(shown(CertificateFault.Authority), accepted = ""))
    }

    @Test
    fun oneFromTheServerEnteredBeforeIsNotSpokenOf() {
        val shown = shown(CertificateFault.Unknown)
        assertEquals(shown, PhoneCert.relevant(shown, "pbx:5061 ", accepted = ""))
        for (server in listOf("pbx", "pbx:5062", "other:5061", "")) assertEquals(null, PhoneCert.relevant(shown, server, accepted = ""))
        // Just accepted, and signing in has not begun yet.
        assertEquals(null, PhoneCert.relevant(shown, "pbx:5061", accepted = shown.encoded))
        val expired = shown(CertificateFault.Expired)
        assertEquals(expired, PhoneCert.relevant(expired, "pbx:5061", accepted = expired.encoded))
        assertEquals(null, PhoneCert.relevant(null, "pbx:5061", accepted = ""))
    }

    @Test
    fun itBelongsToOneServerReachedOverTls() {
        val before = Config(sipServer = "pbx", sipTransport = "tls", sipCert = "AQID")
        assertEquals("AQID", PhoneCert.kept(before, before.copy(sipUser = "x")))
        assertEquals("", PhoneCert.kept(before, before.copy(sipServer = "pbx2")))
        assertEquals("", PhoneCert.kept(before, before.copy(sipTransport = "udp")))
    }

    @Test
    fun onlyACertificateWithinBoundsIsTakenFromTheTelephoneApp() {
        assertEquals(shown(CertificateFault.Unknown), PhoneWire.certificate("AQID", "unknown", "pbx:5061"))
        for (fault in CertificateFault.entries) assertEquals(fault, PhoneWire.certificate("AQID", fault.id, null)?.fault)
        assertEquals(null, PhoneWire.certificate("AQID", "fine", "pbx"))
        assertEquals(null, PhoneWire.certificate("AQID", null, "pbx"))
        assertEquals(null, PhoneWire.certificate(null, "unknown", "pbx"))
        assertEquals(null, PhoneWire.certificate("", "unknown", "pbx"))
        assertEquals(PhoneCertificate.MAX_LENGTH, PhoneWire.certificate("A".repeat(PhoneCertificate.MAX_LENGTH), "unknown", "pbx")?.encoded?.length)
        assertEquals(null, PhoneWire.certificate("A".repeat(PhoneCertificate.MAX_LENGTH + 1), "unknown", "pbx"))
    }
}
