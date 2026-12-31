// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingTest {
    private val certificate = List(32) { "AB" }.joinToString(":")
    private val other = List(32) { "CD" }.joinToString(":")
    private val nonce = "0c".repeat(32)
    private var now = 0L
    private val pairing = Pairing({ "k3m8p2q7" }, "0K10T4VNCH3R", clock = { now })

    private fun answer(hello: Pairing.Hello, code: String = pairing.code, seen: String = certificate, side: Pairing.Side = Pairing.Side.HomeAssistant, id: String = "k3m8p2q7") =
        Pairing.proof(Pairing.derive(code, hello.salt), side, nonce, hello.tabletNonce, seen, id)

    /** The same file is a test of the integration, so both sides compute the same. */
    @Test
    fun bothSidesComputeWhatTheSharedDataSays() {
        val data = Json.parseToJsonElement(javaClass.getResource("/shared/pairing.json")!!.readText()).jsonObject.mapValues { it.value.jsonPrimitive.content }
        val key = Pairing.derive(data.getValue("code"), data.getValue("salt"))
        assertEquals(data["key"], key.joinToString("") { "%02x".format(it) })
        fun proof(side: Pairing.Side) =
            Pairing.proof(key, side, data.getValue("client_nonce"), data.getValue("tablet_nonce"), data.getValue("fingerprint"), data.getValue("device_id"))
        assertEquals(data["tablet_proof"], proof(Pairing.Side.Tablet))
        assertEquals(data["home_assistant_proof"], proof(Pairing.Side.HomeAssistant))
        assertEquals(data["token"], proof(Pairing.Side.Session))
    }

    @Test
    fun whoKnowsTheCodeIsLetInOnce() {
        val hello = pairing.hello(nonce, certificate)!!
        assertEquals(answer(hello, side = Pairing.Side.Tablet), hello.proof)
        val another = pairing.hello(nonce, certificate)!!
        assertEquals(answer(hello, side = Pairing.Side.Session), pairing.finish(hello.tabletNonce, answer(hello)))
        assertNull(pairing.finish(hello.tabletNonce, answer(hello)))
        // The code is used up as well.
        assertNull(pairing.finish(another.tabletNonce, answer(another)))
    }

    @Test
    fun anythingElseIsRefused() {
        fun refused(proof: (Pairing.Hello) -> String) {
            val hello = pairing.hello(nonce, certificate)!!
            assertNull(pairing.finish(hello.tabletNonce, proof(hello)))
        }
        refused { answer(it, code = "0K10T4VNCH3S") }
        // A device in between shows a certificate of its own.
        refused { answer(it, seen = other) }
        // The tablet's own proof sent back.
        refused { it.proof }
        refused { answer(it, id = "another1") }
        refused { "" }
        val hello = pairing.hello(nonce, certificate)!!
        assertNull(pairing.finish("7e".repeat(32), answer(hello)))
    }

    @Test
    fun aWrongAnswerUsesTheNumberUp() {
        val hello = pairing.hello(nonce, certificate)!!
        assertNull(pairing.finish(hello.tabletNonce, "00"))
        assertNull(pairing.finish(hello.tabletNonce, answer(hello)))
    }

    @Test
    fun anAnswerComesWithinAMinute() {
        val late = pairing.hello(nonce, certificate)!!
        now += 61L * 1_000_000_000
        assertNull(pairing.finish(late.tabletNonce, answer(late)))
        val inTime = pairing.hello(nonce, certificate)!!
        now += 59L * 1_000_000_000
        assertNotNull(pairing.finish(inTime.tabletNonce, answer(inTime)))
    }

    @Test
    fun onlySoManyAreKept() {
        val first = pairing.hello(nonce, certificate)!!
        val rest = List(256) { pairing.hello(nonce, certificate)!! }
        assertNull(pairing.finish(first.tabletNonce, answer(first)))
        assertNotNull(pairing.finish(rest.first().tabletNonce, answer(rest.first())))
    }

    @Test
    fun aNumberThatIsNoneGetsNoProof() {
        for (text in listOf("", "0c", "0C".repeat(32), "0c".repeat(33), "0c".repeat(31) + "\n0", "zz".repeat(32))) assertNull(text, pairing.hello(text, certificate))
        assertNull(pairing.hello(nonce, ""))
        assertNull(Pairing({ "a\nb" }, clock = { 0 }).hello(nonce, certificate))
        assertNotNull(pairing.hello(nonce, certificate))
    }

    @Test
    fun codesHaveNoLettersThatAreTakenForOthers() {
        val codes = List(200) { Pairing.newCode() }
        assertTrue(codes.all { it.length == 12 && it.none { c -> c in "ILOU" || c.isLowerCase() } })
        assertEquals(200, codes.toSet().size)
        assertEquals("0K10-T4VN-CH3R", Pairing.shown("0K10T4VNCH3R"))
        assertNotEquals(pairing.hello(nonce, certificate)!!.tabletNonce, pairing.hello(nonce, certificate)!!.tabletNonce)
    }
}
