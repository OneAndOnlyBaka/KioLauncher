// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.ConfigJson
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignatureTest {
    @Test
    fun signaturesAreAskedForOnlyAfterHomeAssistantHasShownOne() {
        assertFalse(SignatureSetup.required(Config(signedOnly = false), wanted = true))
        assertTrue(SignatureSetup.required(Config(signedOnly = false, signatureChecked = true), wanted = true))
        // A new installation asks for signatures from the start, and Home Assistant may change no settings.
        assertTrue(Config().signedOnly)
        assertFalse(Config().remoteConfig)
        // Somebody who replaced the key keeps the switch, and it can always go off.
        assertTrue(SignatureSetup.required(Config(signedOnly = true), wanted = true))
        assertFalse(SignatureSetup.required(Config(signedOnly = true, signatureChecked = true), wanted = false))
    }

    @Test
    fun neitherTheSwitchNorTheCheckIsKnownOverMqtt() {
        val strict = Config(signedOnly = true, signatureChecked = true)
        assertFalse(ConfigJson.encode(strict).contains("sign", ignoreCase = true))
        val sent = """{"signed_only": false, "signedOnly": false, "signature_checked": false, "signature_key": "00"}"""
        assertEquals(strict, ConfigJson.apply(strict, sent).config)
        assertEquals(Config(), ConfigJson.apply(Config(), sent.replace("false", "true")).config)
        for (key in listOf("signed_only", "signature_checked", "signature_key", "signature")) assertNull(SettingCommand.parse(key, "ON"))
    }

    private val key = "a1".repeat(32)
    private val topic = "kiolauncher/abcd1234/set/lock"
    private val now = 1_798_491_262_911
    private val hour = 3_600_000L

    private fun signed(text: String, time: Long = now, to: String = topic, with: String = key) =
        """{"p":"${text.replace("\"", "\\\"")}","t":$time,"s":"${Signature.mac(with, to, time, text)}"}"""

    private fun SignatureGate.at(payload: String, time: Long = now, running: Long = hour, on: String = topic, with: String = key) =
        check(with, on, payload, time, running)

    /** The same numbers as Home Assistant's template works out. */
    @Test
    fun fixedValues() {
        assertEquals("06eae1c38f37087dd40e507ab2d569869039faf2e7d910070f298a140a502ce7", Signature.mac(key, topic, now, "UNLOCK"))
        assertEquals("c19fa260a9925fb3516aca289498b36c910d882b6e6b8bb761e7e451b4d1104c", Signature.mac(key, topic, now, "Tür \"€\"\n😀"))
        assertTrue(Regex("[0-9a-f]{64}").matches(Signature.newKey()))
        assertNotEquals(Signature.newKey(), Signature.newKey())
    }

    @Test
    fun aGoodOneIsTakenOnce() {
        val gate = SignatureGate()
        val message = signed("""{"id":"door"}""")
        assertEquals(Verdict.Good("""{"id":"door"}""", now), gate.at(message))
        assertEquals(Verdict.Repeated, gate.at(message))
        assertEquals(Verdict.Repeated, gate.at(message, time = now + 59_000))
        // The same command a moment later is another message.
        assertEquals(Verdict.Good("""{"id":"door"}""", now + 1), gate.at(signed("""{"id":"door"}""", now + 1)))
    }

    @Test
    fun nothingElseGetsThrough() {
        val gate = SignatureGate()
        assertEquals(Verdict.Forged, gate.at(signed("LOCK").replace("LOCK", "UNLOCK")))
        assertEquals(Verdict.Forged, gate.at(signed("LOCK").replace("$now", "${now + 1}")))
        assertEquals(Verdict.Forged, gate.at(signed("ON", to = "kiolauncher/abcd1234/set/night_mode")))
        assertEquals(Verdict.Forged, gate.at(signed("ON", with = "b2".repeat(32))))
        assertEquals(Verdict.Forged, gate.at(signed("ON", with = ""), with = ""))
        assertEquals(Verdict.OffTime(61), gate.at(signed("ON", now - 61_000)))
        assertEquals(Verdict.OffTime(-61), gate.at(signed("ON", now + 61_000)))
        assertTrue(gate.at(signed("ON", Long.MIN_VALUE)) is Verdict.OffTime)
        for (plain in listOf("", "ON", "{}", "[]", """{"p":"a","t":1}""", """{"p":"a","t":"1","s":"x"}""", """{"p":1,"t":1,"s":"x"}""", """{"p":"a","t":1,"s":"x","y":1}""", "{".repeat(9))) {
            assertEquals(plain, Verdict.Unsigned, gate.at(plain))
        }
    }

    @Test
    fun nothingFromBeforeTheStartOrAnEarlierClock() {
        assertEquals(Verdict.Repeated, SignatureGate().at(signed("ON", now - 5_000), running = 4_000))
        val gate = SignatureGate()
        val old = signed("ON")
        gate.at(old)
        gate.at(signed("OFF", now + hour), time = now + hour)
        assertEquals(Verdict.Repeated, gate.at(old, time = now))
    }

    @Test
    fun nothingFromBeforeARestartWhereHomeAssistantsClockIsAhead() {
        // Signed 30 s "after" the new start by a clock that is ahead, but taken by the gate before it.
        val before = signed("UNLOCK", now + 30_000)
        assertTrue(SignatureGate().at(before, running = 0) is Verdict.Good)
        val gate = SignatureGate(latest = now + 30_000)
        assertEquals(Verdict.Repeated, gate.at(before, running = 0))
        assertTrue(gate.at(signed("UNLOCK", now + 30_001), running = 0) is Verdict.Good)
    }

    @Test
    fun noPartOfWhatIsSignedCanPassForAnother() {
        // A topic that goes on with a line break, a time and the beginning of a text must not sign for that time.
        val later = now + 86_400_000
        val shifted = Signature.mac(key, "$topic\n$later\n{\"x\":", now, "}")
        assertNotEquals(shifted, Signature.mac(key, topic, later, "{\"x\":\n$now\n}"))
        val mac = SignatureFile.text("kiolauncher/abcd1234", key).substringAfter("macro _kio_mac").substringBefore("endmacro")
        assertTrue(mac.contains("'\\n' not in (topic ~ '') and time is integer"))
        assertTrue(mac.contains("'\\n1\\n' ~ time ~ '\\n' ~ topic ~ '\\n' ~ text"))
    }

    @Test
    fun whatIsTooLongIsNotOpened() {
        assertNull(Signature.open(signed("a".repeat(70_000))))
        assertEquals("a".repeat(60_000), Signature.open(signed("a".repeat(60_000)))?.text)
    }

    @Test
    fun theTemplateComparesItsTimeWithTheClockBeforeItSigns() {
        val sign = SignatureFile.text("kiolauncher/abcd1234", key).substringAfter("macro kio_sign").substringBefore("endmacro")
        assertTrue(sign.contains("as_datetime | time_since(precision=2)"))
        assertTrue(sign.contains("{%- if mac and age | length == 2"))
    }

    @Test
    fun answersCarryTheirSignature() {
        val answer = Signature.sealed(key, topic, """{"id":"door","action":"Öffnen"}""", now)
        assertTrue(answer.startsWith("""{"id":"door","action":"Öffnen","t":$now,"s":""""))
        // The template cuts the last 72 characters off and signs the rest again.
        assertEquals(""","s":"${Signature.mac(key, topic, now, answer.dropLast(72))}"}""", answer.takeLast(72))
        assertNull(Signature.open(answer))
    }

    @Test
    fun theFileHoldsOneLinePerTablet() {
        val file = SignatureFile.text("kitchen", key)
        assertTrue("  'kitchen': '$key',\n" in file)
        assertFalse("@" in file)
        assertEquals("{% from 'kiolauncher.jinja' import kio_sign %}{{ kio_sign('kitchen/announce', value) }}", SignatureFile.sign("kitchen/announce"))
    }

    /** The same file is a test of the integration, so both sides compute the same. */
    @Test
    fun bothSidesSignAsTheSharedDataSays() {
        val data = Json.parseToJsonElement(javaClass.getResource("/shared/signatures.json")!!.readText()).jsonObject
        fun JsonObject.text(name: String) = getValue(name).jsonPrimitive.content
        val key = data.text("key")
        val topic = data.text("topic")
        for (one in data.getValue("commands").jsonArray.map { it.jsonObject }) {
            assertEquals(one.text("signature"), Signature.mac(key, topic, one.text("time").toLong(), one.text("text")))
        }
        for (one in data.getValue("reports").jsonArray.map { it.jsonObject }) {
            assertEquals(one.text("sealed"), Signature.sealed(key, topic, one.text("json"), one.text("time").toLong()))
        }
    }
}
