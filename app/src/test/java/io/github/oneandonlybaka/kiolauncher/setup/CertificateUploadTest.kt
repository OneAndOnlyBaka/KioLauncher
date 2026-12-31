// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import io.github.oneandonlybaka.kiolauncher.setup.CertificateUpload.Problem
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Test

/** The files are made by OpenSSL while the test runs, so that no key ever lies in the repository. */
class CertificateUploadTest {
    private val dir: File = Files.createTempDirectory("certificate").toFile()

    @After
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun openssl(arguments: String) {
        val started = runCatching {
            ProcessBuilder(listOf("openssl") + arguments.split(' ')).directory(dir).redirectErrorStream(true).start()
        }.getOrNull()
        assumeTrue("openssl is not installed", started != null)
        val said = started!!.inputStream.bufferedReader().readText()
        check(started.waitFor(30, TimeUnit.SECONDS) && started.exitValue() == 0) { said }
    }

    private fun file(name: String) = File(dir, name).readBytes()

    private fun parse(vararg names: String, password: String = "", now: Instant = Instant.now()) =
        CertificateUpload.parse(names.map(::file), password, now)

    private fun selfSigned(name: String, key: String, more: String = "") =
        openssl("req -x509 -newkey $key -nodes -keyout $name.key -out $name.crt -days 30 -subj /CN=$name$more")

    private val p256 = "ec -pkeyopt ec_paramgen_curve:P-256"

    @Test
    fun takesTheKindsOfKeysBrowsersKnow() {
        for ((name, key) in listOf("rsa" to "rsa:2048", "p256" to p256, "p384" to "ec -pkeyopt ec_paramgen_curve:P-384")) {
            selfSigned(name, key)
            val got = parse("$name.crt", "$name.key")
            assertNull(name, got.problem)
            // What is stored reads back as the same.
            val again = Identity.decode(got.identity!!.encode())!!
            assertEquals(got.identity.fingerprint, again.fingerprint)
            assertNotNull(again.sslContext())
        }
    }

    @Test
    fun takesTheOlderWayOfWritingKeys() {
        selfSigned("rsa", "rsa:2048")
        openssl("rsa -in rsa.key -traditional -out old-rsa.key")
        assertNull(parse("rsa.crt", "old-rsa.key").problem)
        selfSigned("ec", p256)
        openssl("ec -in ec.key -out old-ec.key")
        assertNull(parse("ec.crt", "old-ec.key").problem)
    }

    @Test
    fun takesPkcs12WithTheRightPasswordOnly() {
        selfSigned("a", p256)
        openssl("pkcs12 -export -in a.crt -inkey a.key -out a.p12 -passout pass:secret")
        assertNull(parse("a.p12", password = "secret").problem)
        assertEquals(Problem.Unreadable, parse("a.p12", password = "wrong").problem)
    }

    @Test
    fun readsPkcs12WhereTheSystemCannot() {
        selfSigned("root", p256)
        selfSigned("a", "rsa:2048")
        for (more in listOf("", " -certpbe AES-128-CBC -keypbe AES-128-CBC -macalg sha1", " -certpbe NONE")) {
            openssl("pkcs12 -export -in a.crt -inkey a.key -certfile root.crt -out a.p12 -passout pass:gehe\u00efm$more")
            val (keys, certificates) = Pkcs12.read(file("a.p12"), "gehe\u00efm".toCharArray())
            assertEquals(1, keys.size)
            assertEquals(listOf("CN=a", "CN=root"), certificates.map { it.subjectX500Principal.name })
            assertNotNull(CertificateUpload.key("RSA", keys.single()))
            assertNoKey(file("a.p12"), "wrong")
        }
        val whole = file("a.p12")
        for (length in 0 until whole.size step 37) {
            assertNoKey(whole.copyOf(length).copyOf(whole.size), "x")
        }
    }

    /** One wrong password in 256 leaves something that looks decrypted. It is no key, and that is what counts. */
    private fun assertNoKey(file: ByteArray, password: String) {
        val key = runCatching { CertificateUpload.key("RSA", Pkcs12.read(file, password.toCharArray()).first.single()) }.getOrNull()
        assertNull(key)
    }

    @Test
    fun putsTheChainInOrderWhateverTheOrderOfTheFile() {
        selfSigned("root", p256)
        openssl("req -newkey $p256 -nodes -keyout leaf.key -out leaf.csr -subj /CN=leaf")
        openssl("x509 -req -in leaf.csr -CA root.crt -CAkey root.key -days 20 -out leaf.crt")
        File(dir, "all.pem").writeBytes(file("root.crt") + file("leaf.key") + file("leaf.crt"))
        val got = parse("all.pem").identity!!
        assertEquals("CN=leaf", got.certificate.subjectX500Principal.name)
        assertEquals(2, got.length)
    }

    @Test
    fun refusesWhatWouldShutSomebodyOut() {
        selfSigned("a", p256)
        selfSigned("b", p256)
        assertEquals(Problem.NoPair, parse("a.crt", "b.key").problem)
        assertEquals(Problem.NoPair, parse("a.crt").problem)
        assertEquals(Problem.NoPair, parse("a.key").problem)
        assertEquals(Problem.NotValidNow, parse("a.crt", "a.key", now = Instant.now().plusSeconds(40L * 86_400)).problem)
        assertEquals(Problem.NotValidNow, parse("a.crt", "a.key", now = Instant.now().minusSeconds(86_400)).problem)
        openssl("pkcs8 -topk8 -in a.key -out locked.key -passout pass:x")
        assertEquals(Problem.Encrypted, parse("a.crt", "locked.key").problem)
        selfSigned("small", "rsa:1024")
        assertEquals(Problem.Unsuitable, parse("small.crt", "small.key").problem)
        selfSigned("odd", "ec -pkeyopt ec_paramgen_curve:P-521")
        assertEquals(Problem.Unsuitable, parse("odd.crt", "odd.key").problem)
        selfSigned("mail", p256, " -addext extendedKeyUsage=emailProtection")
        assertEquals(Problem.Unsuitable, parse("mail.crt", "mail.key").problem)
        selfSigned("sign", p256, " -addext keyUsage=keyCertSign")
        assertEquals(Problem.Unsuitable, parse("sign.crt", "sign.key").problem)
    }

    @Test
    fun refusesRubbish() {
        fun problem(vararg files: ByteArray) = CertificateUpload.parse(files.toList(), "", Instant.now()).problem
        assertEquals(Problem.Unreadable, problem())
        assertEquals(Problem.Unreadable, problem(ByteArray(0)))
        assertEquals(Problem.Unreadable, problem(ByteArray(500) { it.toByte() }))
        assertEquals(Problem.Unreadable, problem(ByteArray(CertificateUpload.MAX_FILE + 1)))
        assertEquals(Problem.Unreadable, problem("-----BEGIN CERTIFICATE-----\nAAAA\n-----END CERTIFICATE-----".toByteArray()))
        assertNull(Identity.decode(""))
        assertNull(Identity.decode("AAAA\nBBBB"))
    }

    @Test
    fun anUploadedFileStaysAsItIs() {
        val bytes = ByteArray(300) { it.toByte() }
        val body = "--b\r\nContent-Disposition: form-data; name=\"certificate\"; filename=\"a\"\r\n\r\n".toByteArray() + bytes + "\r\n--b--\r\n".toByteArray()
        val request = HttpRequest("POST", "/certificate", mapOf("content-type" to "multipart/form-data; boundary=b"), body)
        assertArrayEquals(bytes, SetupHttp.file(request, "certificate"))
    }

    @Test
    fun aDamagedFileIsRefusedAndBreaksNothing() {
        selfSigned("a", p256)
        openssl("pkcs12 -export -in a.crt -inkey a.key -out a.p12 -passout pass:secret")
        File(dir, "a.pem").writeBytes(file("a.key") + file("a.crt"))
        for ((name, password) in listOf("a.p12" to "secret", "a.pem" to "")) {
            val whole = file(name)
            assertNotNull(name, CertificateUpload.parse(listOf(whole), password, Instant.now()).identity)
            for (length in 0 until whole.size step 23) {
                val cut = CertificateUpload.parse(listOf(whole.copyOf(length)), password, Instant.now())
                assertTrue("$name cut at $length", cut.identity == null && cut.problem != null)
            }
            // Whatever a changed byte leads to, it is an answer and never something thrown.
            for (at in whole.indices step 7) {
                val changed = whole.clone().also { it[at] = (it[at].toInt() xor 0x55).toByte() }
                val result = CertificateUpload.parse(listOf(changed), password, Instant.now())
                assertTrue("$name changed at $at", (result.identity == null) != (result.problem == null))
            }
        }
    }

    @Test
    fun takesNoMoreKeysAndCertificatesThanAChainHas() {
        selfSigned("a", p256)
        val many = ByteArray(0) + file("a.key") + (1..11).fold(ByteArray(0)) { all, _ -> all + file("a.crt") }
        assertEquals(Problem.Unreadable, CertificateUpload.parse(listOf(many), "", Instant.now()).problem)
        // The key under its certificate, twice over: still the one pair.
        assertNull(parse("a.crt", "a.key", "a.crt", "a.key").problem)
    }

    @Test
    fun aStoredCertificateThatIsDamagedCountsAsNone() {
        selfSigned("a", p256)
        val stored = parse("a.crt", "a.key").identity!!.encode()
        assertEquals(parse("a.crt", "a.key").identity!!.fingerprint, Identity.decode(stored)!!.fingerprint)
        assertNull(Identity.decode(stored.lines().first()))
        assertNull(Identity.decode(stored.lines().last()))
        assertNull(Identity.decode(stored.dropLast(10)))
        assertNull(Identity.decode(stored + "\n"))
        assertNull(Identity.decode("\n"))
    }
}
