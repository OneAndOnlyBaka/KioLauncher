// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.phone

import android.annotation.SuppressLint
import io.github.oneandonlybaka.kiolauncher.sip.CertificateFault
import io.github.oneandonlybaka.kiolauncher.sip.PhoneCertificate
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.Date
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Whom the telephone believes to be the telephone system over TLS. The Linphone library does the checking, against the
 * list it is given here: what Android trusts, or only the certificate somebody accepted. It does not say why it
 * refused a connection, so the certificate is looked at in a connection of its own.
 */
internal object TlsTrust {
    private const val USUAL_PORT = 5061
    private const val PATIENCE_MS = 8_000L

    /** Everybody Android trusts, those installed by hand included, as the library wants to read them. */
    fun android(): String {
        val store = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
        val trusted = store.aliases().asSequence().mapNotNull { runCatching { store.getCertificate(it)?.encoded }.getOrNull() }
        return trusted.joinToString("") { pem(Base64.getEncoder().encodeToString(it)) }.ifEmpty { error("no trusted certificates") }
    }

    fun pem(encoded: String): String = "-----BEGIN CERTIFICATE-----\n${encoded.chunked(64).joinToString("\n")}\n-----END CERTIFICATE-----\n"

    /** Host and port of [server]; the port for TLS where none is given. */
    fun address(server: String): Pair<String, Int> =
        server.substringBefore(':') to (server.substringAfter(':', "").toIntOrNull()?.takeIf { it in 1..65535 } ?: USUAL_PORT)

    /**
     * The certificate [server] shows, with what is wrong with it; null if it cannot be reached or nothing is wrong
     * that can be seen here.
     */
    suspend fun refused(server: String, accepted: String): PhoneCertificate? = coroutineScope {
        val socket = Socket()
        val look = async(Dispatchers.IO) { shownBy(server, socket) }
        try {
            // For the whole of it: a server that sends a byte now and then would hold out against a limit for each.
            val shown = withTimeoutOrNull(PATIENCE_MS) { look.await() }
            // Whoever answers there may have written anything into it.
            shown?.let { runCatching { judged(it, server, accepted) }.getOrNull() }
        } finally {
            // Nothing else ends a connection that waits for an answer.
            runCatching { socket.close() }
        }
    }

    private fun judged(shown: X509Certificate, server: String, accepted: String): PhoneCertificate? {
        val encoded = Base64.getEncoder().encodeToString(shown.encoded)
        if (encoded.length > PhoneCertificate.MAX_LENGTH) return null
        return fault(shown, encoded == accepted, Date())?.let { PhoneCertificate(encoded, it, server) }
    }

    /** What is wrong with [certificate], given that signing in over it failed. */
    fun fault(certificate: X509Certificate, accepted: Boolean, now: Date): CertificateFault? {
        val own = certificate.subjectX500Principal == certificate.issuerX500Principal &&
            runCatching { certificate.verify(certificate.publicKey) }.isSuccess
        val valid = runCatching { certificate.checkValidity(now) }.isSuccess
        return when {
            !own -> CertificateFault.Authority
            !valid -> CertificateFault.Expired
            accepted -> null
            else -> CertificateFault.Unknown
        }
    }

    /** Begins a connection only to see the certificate: it is never believed, so the connection always ends there. */
    private fun shownBy(server: String, socket: Socket): X509Certificate? {
        var shown: X509Certificate? = null
        val look = @SuppressLint("CustomX509TrustManager") object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) = throw CertificateException("not a server")

            override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
                shown = chain.firstOrNull()
                throw CertificateException("only looked at")
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val (host, port) = address(server)
        runCatching {
            val factory = SSLContext.getInstance("TLS").apply { init(null, arrayOf(look), null) }.socketFactory
            // The library is set to IPv4, so that is where it was refused.
            val address = InetAddress.getAllByName(host).first { it is Inet4Address }
            socket.connect(InetSocketAddress(address, port), PATIENCE_MS.toInt())
            (factory.createSocket(socket, host, port, true) as SSLSocket).use { it.startHandshake() }
        }
        return shown
    }
}
