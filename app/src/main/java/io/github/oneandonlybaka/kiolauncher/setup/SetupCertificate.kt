// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.mqtt.CertPin
import java.io.File
import java.math.BigInteger
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.Locale
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.X509ExtendedKeyManager

/**
 * A certificate with its key, ready to answer TLS connections.
 *
 * @param own whether somebody uploaded it, as opposed to the one the tablet made.
 */
internal class Identity(private val key: PrivateKey, private val chain: List<X509Certificate>, val own: Boolean = true) {
    val certificate: X509Certificate get() = chain.first()

    /** SHA-256, as browsers show it, so that the two can be compared. */
    val fingerprint: String get() = CertPin.fingerprint(certificate.encoded)

    /** The certificate, and those that lead from it to an authority. */
    val length: Int get() = chain.size

    /** As it is stored: key and certificates, in Base64, one on each line. */
    fun encode(): String = (listOf(key.encoded) + chain.map { it.encoded }).joinToString("\n") { Base64.getEncoder().encodeToString(it) }

    fun sslContext(): SSLContext = SSLContext.getInstance("TLS").apply { init(arrayOf(OnlyKey()), null, null) }

    /** Offers the one key there is to every client that can use its kind. */
    private inner class OnlyKey : X509ExtendedKeyManager() {
        private fun alias(keyType: String?) = ALIAS.takeIf { keyType == key.algorithm }

        override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?) = alias(keyType)
        override fun chooseEngineServerAlias(keyType: String?, issuers: Array<out Principal>?, engine: SSLEngine?) = alias(keyType)
        override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?) = alias(keyType)?.let { arrayOf(it) }
        override fun getCertificateChain(alias: String?) = chain.toTypedArray()
        override fun getPrivateKey(alias: String?) = key
        override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = null
        override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?) = null
    }

    companion object {
        private const val ALIAS = "setup"

        /** Reads what [encode] wrote; null if there is nothing or it is broken. */
        fun decode(stored: String): Identity? = runCatching {
            val parts = stored.takeIf { it.isNotEmpty() }?.lines()?.map { Base64.getDecoder().decode(it) } ?: return null
            val chain = parts.drop(1).map(CertificateUpload::certificate)
            Identity(CertificateUpload.key(chain.first().publicKey.algorithm, parts.first()), chain)
        }.getOrNull()
    }
}

/**
 * The certificate the setup page shows: the one somebody uploaded, for as long as they leave it
 * there, or else one the tablet makes itself. The key of the latter is created in the
 * Android Keystore and cannot be read out. That certificate stays the same until it has expired, also when the
 * tablet gets another address: every new one means another warning in the browser.
 */
internal class SetupCertificate(context: Context, private val secrets: Secrets) {
    private val file = File(context.applicationContext.filesDir, "setup-certificate.der")

    /** The certificate to use now. Slow the first time and after the old one has expired. */
    @Synchronized
    fun identity(addresses: List<ByteArray>): Identity {
        // One that has expired is used all the same: replacing it is up to whoever put it there.
        Identity.decode(secrets.setupIdentity.value)?.let { return it }
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        val stored = runCatching { CertificateUpload.certificate(file.readBytes()) }.getOrNull()
        val key = runCatching { store.getKey(KEY_ALIAS, null) as? PrivateKey }.getOrNull()
        val fits = stored != null && store.getCertificate(KEY_ALIAS)?.publicKey?.encoded.contentEquals(stored.publicKey.encoded)
        if (key != null && stored != null && fits && !worthless(stored, Instant.now())) return Identity(key, listOf(stored), own = false)
        return create(addresses)
    }

    private fun create(addresses: List<ByteArray>): Identity {
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE)
        generator.initialize(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                // TLS hands over a finished digest to sign.
                .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256)
                .build(),
        )
        val pair = generator.generateKeyPair()
        val serial = BigInteger(SERIAL_BITS, SecureRandom()).setBit(SERIAL_BITS)
        val encoded = SelfSigned.create(
            pair.public.encoded,
            // Part of the number in the name tells the certificates of several tablets apart.
            "kiolauncher-" + serial.toString(16).takeLast(NAME_DIGITS).lowercase(Locale.ROOT),
            addresses,
            // The clock of whoever opens the page may be slow.
            Instant.now().minus(HEAD_START),
            serial,
        ) { body -> Signature.getInstance("SHA256withECDSA").run { initSign(pair.private); update(body); sign() } }
        file.writeBytes(encoded)
        return Identity(pair.private, listOf(CertificateUpload.certificate(encoded)), own = false)
    }

    internal companion object {
        /** Whether it has expired, or was made while the clock was ahead and is not valid yet. */
        fun worthless(certificate: X509Certificate, now: Instant): Boolean =
            now > certificate.notAfter.toInstant() || now < certificate.notBefore.toInstant()

        private const val KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "kio-setup-tls"
        private const val SERIAL_BITS = 126
        private const val NAME_DIGITS = 6
        private val HEAD_START = Duration.ofDays(1)
    }
}
