// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import java.security.KeyStore
import java.security.MessageDigest
import java.security.Provider
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.ManagerFactoryParameters
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.TrustManagerFactorySpi
import javax.net.ssl.X509TrustManager

/**
 * Trust for the broker's certificate. What Android trusts is trusted. A certificate Android does
 * not know, as a broker at home usually has, is trusted only if its fingerprint is the one
 * somebody accepted at the tablet; otherwise the connection fails and the fingerprint is handed
 * out, so that the settings can show it and offer to accept it. While one is accepted, it is the
 * only one that is.
 */
object CertPin {
    /** SHA-256 of the certificate as it is sent, as `AB:CD:…`. */
    fun fingerprint(encoded: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(encoded).joinToString(":") { "%02X".format(it) }

    /** Whether [encoded] is the certificate that was accepted as [pin]. An empty pin matches nothing. */
    fun matches(pin: String, encoded: ByteArray): Boolean =
        pin.isNotEmpty() && MessageDigest.isEqual(pin.toByteArray(Charsets.US_ASCII), fingerprint(encoded).toByteArray(Charsets.US_ASCII))

    /** A shorter form to show: the first and last four bytes. */
    fun short(pin: String): String = if (pin.length > 26) pin.take(11) + " … " + pin.takeLast(11) else pin

    fun trust(pin: String, onUnknown: (fingerprint: String) -> Unit): TrustManagerFactory {
        val system = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(null as KeyStore?) }
            .trustManagers.filterIsInstance<X509TrustManager>().first()
        val manager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) = throw CertificateException("not a server")

            override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
                val leaf = chain.firstOrNull()?.encoded ?: throw CertificateException("no certificate")
                if (matches(pin, leaf)) return
                // Once one was accepted no other will do, whoever vouches for it.
                if (pin.isNotEmpty()) {
                    onUnknown(fingerprint(leaf))
                    throw CertificateException("not the accepted certificate")
                }
                try {
                    system.checkServerTrusted(chain, authType)
                } catch (e: CertificateException) {
                    onUnknown(fingerprint(leaf))
                    throw e
                }
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers
        }
        // The client library takes a factory, not a manager; this one hands out the manager above.
        val spi = object : TrustManagerFactorySpi() {
            override fun engineInit(keyStore: KeyStore?) = Unit
            override fun engineInit(parameters: ManagerFactoryParameters?) = Unit
            override fun engineGetTrustManagers(): Array<TrustManager> = arrayOf(manager)
        }
        @Suppress("DEPRECATION")
        val provider = object : Provider("KioPin", 1.0, "Trust for an accepted broker certificate") {}
        return object : TrustManagerFactory(spi, provider, "KioPin") {}
    }
}
