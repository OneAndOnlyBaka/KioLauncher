// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import java.security.KeyFactory
import java.security.KeyStore
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Duration
import java.time.Instant
import java.util.Base64

/**
 * Reads a certificate somebody uploads for the setup page: PEM, or PKCS#12 with its password.
 * It is taken only if browsers can use it, so that a wrong file cannot shut anybody out.
 */
internal object CertificateUpload {
    enum class Problem { Unreadable, Encrypted, NoPair, NotValidNow, Unsuitable }

    /** Either [identity] or [problem] is set. */
    class Result(val identity: Identity?, val problem: Problem?)

    const val MAX_FILE = 64 * 1024
    private val CLOCK_SKEW = Duration.ofHours(1)
    private const val MAX_CERTIFICATES = 10
    private val RSA_BITS = 2048..8192
    private const val SERVER_AUTH = "1.3.6.1.5.5.7.3.1"
    private const val ANY_PURPOSE = "2.5.29.37.0"

    private class Refused(val problem: Problem) : Exception()

    /** @param files one file with everything in it, or the certificate and the key apart. */
    fun parse(files: List<ByteArray>, password: String, now: Instant): Result = try {
        if (files.isEmpty() || files.any { it.size > MAX_FILE }) throw Refused(Problem.Unreadable)
        val (keys, certificates) = files.map { if (isPem(it)) fromPem(it) else fromPkcs12(it, password) }
            .let { parts -> parts.flatMap { it.first } to parts.flatMap { it.second } }
        if (certificates.size > MAX_CERTIFICATES || keys.size > MAX_CERTIFICATES) throw Refused(Problem.Unreadable)
        Result(identity(keys, certificates, now), null)
    } catch (e: Refused) {
        Result(null, e.problem)
    } catch (_: Exception) {
        // Whatever the parsers of the system stumble over in a file that is not what it should be.
        Result(null, Problem.Unreadable)
    }

    private fun identity(keys: List<ByteArray>, certificates: List<X509Certificate>, now: Instant): Identity {
        if (keys.isEmpty() || certificates.isEmpty()) throw Refused(Problem.NoPair)
        for (certificate in certificates) {
            val key = keys.firstNotNullOfOrNull { readKey(it, certificate.publicKey) } ?: continue
            if (!suitable(certificate)) throw Refused(Problem.Unsuitable)
            // One made a moment ago on a computer whose clock is ahead is fine.
            if (SetupCertificate.worthless(certificate, now) && SetupCertificate.worthless(certificate, now.plus(CLOCK_SKEW))) throw Refused(Problem.NotValidNow)
            return Identity(key, chain(certificate, certificates))
        }
        throw Refused(Problem.NoPair)
    }

    private fun isPem(file: ByteArray) = String(file, Charsets.ISO_8859_1).contains("-----BEGIN ")

    private val PEM = Regex("-----BEGIN ([A-Z0-9 ]+)-----(.*?)-----END \\1-----", RegexOption.DOT_MATCHES_ALL)

    /** The keys as they stand in the file, and the certificates. */
    private fun fromPem(file: ByteArray): Pair<List<ByteArray>, List<X509Certificate>> {
        val keys = ArrayList<ByteArray>()
        val certificates = ArrayList<X509Certificate>()
        for (block in PEM.findAll(String(file, Charsets.ISO_8859_1))) {
            val (kind, text) = block.destructured
            if (kind == "ENCRYPTED PRIVATE KEY" || "ENCRYPTED" in text.substringBefore("\n\n") && ':' in text) throw Refused(Problem.Encrypted)
            when (kind) {
                "CERTIFICATE" -> certificates += certificate(Base64.getMimeDecoder().decode(text))
                "PRIVATE KEY", "RSA PRIVATE KEY", "EC PRIVATE KEY" -> keys += Base64.getMimeDecoder().decode(text)
            }
        }
        return keys to certificates
    }

    private fun fromPkcs12(file: ByteArray, password: String): Pair<List<ByteArray>, List<X509Certificate>> {
        val secret = password.toCharArray()
        val store = runCatching { KeyStore.getInstance("PKCS12").apply { load(file.inputStream(), secret) } }.getOrNull()
            ?: return Pkcs12.read(file, secret)
        val names = store.aliases().toList()
        val keys = names.mapNotNull { store.getKey(it, secret)?.encoded }
        val certificates = names.flatMap { name ->
            store.getCertificateChain(name)?.toList() ?: listOfNotNull(store.getCertificate(name))
        }
        return keys to certificates.filterIsInstance<X509Certificate>().distinct()
    }

    fun certificate(encoded: ByteArray): X509Certificate =
        CertificateFactory.getInstance("X.509").generateCertificate(encoded.inputStream()) as X509Certificate

    /**
     * The key in [encoded] if it is the one that belongs to [public]. The older kinds (`RSA PRIVATE
     * KEY`, `EC PRIVATE KEY`) leave out what kind they are; the certificate's own key says it.
     */
    private fun readKey(encoded: ByteArray, public: PublicKey): PrivateKey? {
        val wrapped = SelfSigned.pkcs8(algorithm(public), encoded)
        return listOf(encoded, wrapped).firstNotNullOfOrNull { form ->
            runCatching { key(public.algorithm, form).takeIf { belongs(it, public) } }.getOrNull()
        }
    }

    fun key(algorithm: String, encoded: ByteArray): PrivateKey =
        KeyFactory.getInstance(algorithm).generatePrivate(PKCS8EncodedKeySpec(encoded))

    private fun belongs(key: PrivateKey, public: PublicKey): Boolean {
        val algorithm = if (public is RSAPublicKey) "SHA256withRSA" else "SHA256withECDSA"
        val probe = "kiolauncher".toByteArray()
        val signed = Signature.getInstance(algorithm).run { initSign(key); update(probe); sign() }
        return Signature.getInstance(algorithm).run { initVerify(public); update(probe); verify(signed) }
    }

    private fun suitable(certificate: X509Certificate): Boolean {
        val purposes = certificate.extendedKeyUsage
        if (purposes != null && SERVER_AUTH !in purposes && ANY_PURPOSE !in purposes) return false
        // Every connection is signed with the key; one that is only for certificates or for the old way will not do.
        if (certificate.keyUsage?.get(0) == false) return false
        val public = certificate.publicKey
        return if (public is RSAPublicKey) public.modulus.bitLength() in RSA_BITS
        else CURVES.any { it.contentEquals(algorithm(public)) }
    }

    /** The first part of a public key's encoding: what kind of key it is, and on which curve. */
    private fun algorithm(public: PublicKey): ByteArray {
        val encoded = public.encoded
        // The outer sequence's length takes one byte, or one that counts the bytes that follow it.
        val long = encoded[1].toInt() and 0xff
        val start = 2 + if (long > 0x80) long - 0x80 else 0
        return encoded.copyOfRange(start, start + 2 + encoded[start + 1])
    }

    /** [leaf] followed by the certificate that signed it, the one that signed that, and so on. */
    private fun chain(leaf: X509Certificate, all: List<X509Certificate>): List<X509Certificate> {
        val chain = arrayListOf(leaf)
        while (true) {
            val next = all.firstOrNull { it !in chain && it.subjectX500Principal == chain.last().issuerX500Principal } ?: return chain
            chain += next
        }
    }

    /** P-256 and P-384, which every browser knows. */
    private val CURVES = listOf("301306072a8648ce3d020106082a8648ce3d030107", "301006072a8648ce3d020106052b81040022")
        .map { hex -> hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray() }
}
