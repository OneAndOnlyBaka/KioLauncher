// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignatureBoundsTest {
    private val key = "c3".repeat(32)
    private val topic = "kiolauncher/abcd1234/set/lock"
    private val now = 1_798_491_262_911
    private val hour = 3_600_000L

    private fun quoted(text: String) = JsonPrimitive(text).toString()

    private fun signed(text: String, time: Long = now, to: String = topic, with: String = key) =
        """{"p":${quoted(text)},"t":$time,"s":"${Signature.mac(with, to, time, text)}"}"""

    private fun SignatureGate.at(payload: String, time: Long = now, running: Long = hour, on: String = topic, with: String = key) =
        check(with, on, payload, time, running)

    @Test
    fun theOrderOfTheFieldsAndSpaceAroundThemDoNotMatter() {
        val mac = Signature.mac(key, topic, now, "LOCK")
        assertEquals(Verdict.Good("LOCK", now), SignatureGate().at(""" { "s" : "$mac" , "t" : $now , "p" : "LOCK" } """))
        assertEquals(Verdict.Good("LOCK", now), SignatureGate().at("\n\t{\"t\":$now,\"p\":\"\\u004cOCK\",\"s\":\"$mac\"}\n"))
    }

    /** The report says how far off a time is, also one so far off that subtracting it would wrap round. */
    @Test
    fun theDistanceOfAnAbsurdTimeKeepsItsSignAndStopsAtTheLargestNumber() {
        assertEquals(Verdict.OffTime(Long.MAX_VALUE / 1000), SignatureGate().at(signed("ON", Long.MIN_VALUE)))
        assertEquals(Verdict.OffTime(Long.MAX_VALUE / 1000), SignatureGate().at(signed("ON", Long.MIN_VALUE + now)))
        assertEquals(Verdict.OffTime(Long.MAX_VALUE / 1000), SignatureGate().at(signed("ON", now - Long.MAX_VALUE - 1)))
        assertEquals(Verdict.OffTime(Long.MAX_VALUE / 1000), SignatureGate().at(signed("ON", now - Long.MAX_VALUE)))
        assertEquals(Verdict.OffTime(2 * now / 1000), SignatureGate().at(signed("ON", -now)))
        assertEquals(Verdict.OffTime((now - Long.MAX_VALUE) / 1000), SignatureGate().at(signed("ON", Long.MAX_VALUE)))
        // A clock that stands before 1970 is as far from the largest time as numbers go.
        assertEquals(Verdict.OffTime(Long.MIN_VALUE / 1000), SignatureGate().at(signed("ON", Long.MAX_VALUE), time = -now))
        for (time in listOf(Long.MIN_VALUE, Long.MIN_VALUE + 1, -now, -1, 0)) {
            val verdict = SignatureGate().at(signed("ON", time)) as Verdict.OffTime
            assertTrue("$time", verdict.seconds > 0)
        }
    }

    /** The same message written in another way is still the same message: it is not carried out a second time. */
    @Test
    fun aTimeWrittenInAnotherWayDoesNotMakeANewMessage() {
        val mac = Signature.mac(key, topic, now, "UNLOCK")
        for (time in listOf("0$now", "+$now", "$now.0", "${now}e0", "${now}E0", " $now", "0x" + now.toString(16), "\"$now\"")) {
            val gate = SignatureGate()
            assertEquals(Verdict.Good("UNLOCK", now), gate.at(signed("UNLOCK")))
            val again = gate.at("""{"p":"UNLOCK","t":$time,"s":"$mac"}""")
            assertFalse("$time: $again", again is Verdict.Good)
        }
    }

    @Test
    fun whatIsSignedIsWhatIsCarriedOutWhateverElseTheMessageSays() {
        val mac = Signature.mac(key, topic, now, "LOCK")
        for (payload in listOf(
            """{"p":"LOCK","p":"UNLOCK","t":$now,"s":"$mac"}""",
            """{"p":"UNLOCK","p":"LOCK","t":$now,"s":"$mac"}""",
            """{"p":"LOCK","t":$now,"s":"$mac","s":"${"0".repeat(64)}"}""",
            """{"p":"LOCK","t":$now,"t":${now + 1},"s":"$mac"}""",
            """{"p":"LOCK ","t":$now,"s":"$mac"}""",
            """{"p":"lock","t":$now,"s":"$mac"}""",
            """{"p":"LOCK","t":$now,"s":"${mac.uppercase()}"}""",
            """{"p":"LOCK","t":$now,"s":"$mac "}""",
            """{"p":"LOCK","t":$now,"s":"${mac.dropLast(1)}"}""",
            """{"p":"LOCK","t":$now,"s":""}""",
        )) {
            val verdict = SignatureGate().at(payload)
            assertTrue("$payload: $verdict", verdict == Verdict.Forged || verdict == Verdict.Good("LOCK", now))
        }
    }

    @Test
    fun anEnvelopeHasExactlyItsThreeFieldsOfTheRightKind() {
        val mac = Signature.mac(key, topic, now, "ON")
        for (payload in listOf(
            """{"p":"ON","t":$now,"s":"$mac","x":null}""", """{"p":"ON","t":$now}""", """{"p":"ON","s":"$mac"}""", """{"t":$now,"s":"$mac"}""",
            """{"P":"ON","T":$now,"S":"$mac"}""", """{"p":"ON","t":null,"s":"$mac"}""", """{"p":"ON","t":true,"s":"$mac"}""",
            """{"p":"ON","t":[$now],"s":"$mac"}""", """{"p":null,"t":$now,"s":"$mac"}""", """{"p":["ON"],"t":$now,"s":"$mac"}""",
            """{"p":{"v":"ON"},"t":$now,"s":"$mac"}""", """{"p":"ON","t":$now,"s":null}""", """{"p":"ON","t":$now,"s":1}""",
            """{"p":"ON","t":$now,"s":["$mac"]}""", """[{"p":"ON","t":$now,"s":"$mac"}]""", """"{\"p\":\"ON\"}"""", """{"p":"ON","t":$now,"s":"$mac"}{}""",
            """{"p":"ON","t":$now,"s":"$mac"} x""", """{"p":"ON","t":99999999999999999999,"s":"$mac"}""", """{"p":"ON","t":1.5,"s":"$mac"}""",
        )) {
            assertNull(payload, Signature.open(payload))
            assertEquals(payload, Verdict.Unsigned, SignatureGate().at(payload))
        }
    }

    @Test
    fun whatIsNestedDeeplyIsNoEnvelopeAndDoesNoHarm() {
        assertNull(Signature.open("{\"p\":" + "[".repeat(60_000)))
        assertNull(Signature.open("{\"p\":" + "{\"p\":".repeat(10_000) + "1" + "}".repeat(10_000) + ",\"t\":1,\"s\":\"x\"}"))
        assertNull(Signature.open(" ".repeat(70_000) + signed("ON")))
    }

    @Test
    fun aMessageCountsForAMinuteBeforeAndAfterItsTime() {
        val window = Signature.WINDOW_MS
        assertEquals(Verdict.Good("ON", now - window), SignatureGate().at(signed("ON", now - window)))
        assertEquals(Verdict.Good("ON", now + window), SignatureGate().at(signed("ON", now + window)))
        assertEquals(Verdict.OffTime(60), SignatureGate().at(signed("ON", now - window - 1)))
        assertEquals(Verdict.OffTime(-60), SignatureGate().at(signed("ON", now + window + 1)))
        assertTrue(SignatureGate().at(signed("ON", Long.MAX_VALUE)) is Verdict.OffTime)
        assertTrue(SignatureGate().at(signed("ON", 0)) is Verdict.OffTime)
        assertTrue(SignatureGate().at(signed("ON", -now)) is Verdict.OffTime)
    }

    /** A wrong signature is told as that, whatever its time: only who has the key learns how the clocks stand. */
    @Test
    fun aForgedMessageIsForgedWhateverItsTime() {
        val forged = signed("ON", now - hour, with = "00".repeat(32))
        assertEquals(Verdict.Forged, SignatureGate().at(forged))
        assertEquals(Verdict.Forged, SignatureGate().at(signed("ON", with = key.dropLast(1))))
        assertEquals(Verdict.Forged, SignatureGate().at(signed("ON", with = key.uppercase())))
        assertEquals(Verdict.Forged, SignatureGate().at(signed("ON", with = "$key\n")))
    }

    @Test
    fun aMessageIsForItsTopicOnly() {
        val gate = SignatureGate()
        val message = signed("ON", to = "kiolauncher/abcd1234/set/night_mode")
        for (other in listOf(topic, "kiolauncher/abcd1234/set/night_mode/", "kiolauncher/abcd1234/set/night_mod", "kiolauncher/abcd12345/set/night_mode", "KIOLAUNCHER/abcd1234/set/night_mode", "")) {
            assertEquals(other, Verdict.Forged, gate.at(message, on = other))
        }
        assertEquals(Verdict.Good("ON", now), gate.at(message, on = "kiolauncher/abcd1234/set/night_mode"))
    }

    @Test
    fun aMessageSignedAtTheMomentTheLauncherStartedCounts() {
        assertEquals(Verdict.Good("ON", now - 4_000), SignatureGate().at(signed("ON", now - 4_000), running = 4_000))
        assertEquals(Verdict.Repeated, SignatureGate().at(signed("ON", now - 4_001), running = 4_000))
    }

    /** Every one of many is taken once, in any order, and none of them a second time: not at once, not later, not with the clock set back. */
    @Test
    fun noneOfManyIsTakenTwice() {
        val gate = SignatureGate()
        val messages = (0 until 2_000).map { signed("""{"id":"m$it"}""", now + (it * 37 % 2_000) - 1_000) }
        for (message in messages) assertTrue(gate.at(message) is Verdict.Good)
        for (message in messages.shuffled(java.util.Random(1))) assertEquals(Verdict.Repeated, gate.at(message))
        for (message in messages) assertEquals(Verdict.Repeated, gate.at(message, time = now + 58_000))
        // A new one two minutes on lets the gate forget the old ones.
        assertTrue(gate.at(signed("ON", now + 120_000), time = now + 120_000) is Verdict.Good)
        for (message in messages) assertTrue(gate.at(message, time = now + 120_000) is Verdict.OffTime)
        for (message in messages) assertEquals(Verdict.Repeated, gate.at(message, time = now))
        for (message in messages) assertEquals(Verdict.Repeated, gate.at(message, time = now - 30_000))
    }

    /** What was refused left no trace: it is neither remembered as taken nor does it move what counts as old. */
    @Test
    fun whatWasRefusedDoesNotKeepAGoodOneOut() {
        val gate = SignatureGate()
        assertEquals(Verdict.Forged, gate.at(signed("ON").replace("ON", "OFF")))
        assertTrue(gate.at(signed("ON", now + hour)) is Verdict.OffTime)
        assertEquals(Verdict.Forged, gate.at(signed("ON"), on = "kiolauncher/abcd1234/set/other"))
        assertEquals(Verdict.Good("ON", now), gate.at(signed("ON")))
    }

    @Test
    fun aMessageForTheOldKeyIsForgedOnceTheKeyWasReplaced() {
        val gate = SignatureGate()
        val other = "d4".repeat(32)
        assertEquals(Verdict.Forged, gate.at(signed("ON"), with = other))
        assertEquals(Verdict.Good("ON", now), gate.at(signed("ON", with = other), with = other))
        // The same text and time under the first key is another message.
        assertEquals(Verdict.Good("ON", now), gate.at(signed("ON")))
    }

    @Test
    fun textsOfAnyKindAreSignedAsTheyAre() {
        for (text in listOf("", " ", "\n", "\u0000", "Tür \"€\"\n😀", "{\"a\":\"}\"}", "\\", "a\nb\n$now\n$topic", "\u2028", "ı İ")) {
            assertEquals(text, Verdict.Good(text, now), SignatureGate().at(signed(text)))
            assertNotEquals(Signature.mac(key, topic, now, text), Signature.mac(key, topic, now, "$text "))
        }
    }

    @Test
    fun theSignatureDependsOnEveryPart() {
        val mac = Signature.mac(key, topic, now, "ON")
        assertTrue(Regex("[0-9a-f]{64}").matches(mac))
        assertNotEquals(mac, Signature.mac(key, topic, now + 1, "ON"))
        assertNotEquals(mac, Signature.mac(key, "$topic ", now, "ON"))
        assertNotEquals(mac, Signature.mac("$key ", topic, now, "ON"))
        // Moving a character from one part to its neighbour makes another signature.
        assertNotEquals(Signature.mac(key, "a/b", 12, "3x"), Signature.mac(key, "a/b", 123, "x"))
        assertNotEquals(Signature.mac(key, "a/b", 1, "cd"), Signature.mac(key, "a/bc", 1, "d"))
        assertNotEquals(Signature.mac("ab", "c", 1, "x"), Signature.mac("a", "bc", 1, "x"))
        assertTrue(Signature.same(mac, mac + ""))
        assertFalse(Signature.same(mac, mac.dropLast(1)))
        assertFalse(Signature.same(mac, ""))
    }

    private fun checkedAsHomeAssistantDoes(answer: String, on: String = topic) {
        // The template cuts the last 72 characters off and signs the rest again.
        assertEquals(answer, ""","s":"${Signature.mac(key, on, (Json.parseToJsonElement(answer) as JsonObject)["t"].toString().toLong(), answer.dropLast(72))}"}""", answer.takeLast(72))
    }

    @Test
    fun anAnswerIsOneJsonObjectWithTimeAndSignatureLast() {
        for (json in listOf("""{"state":"OK"}""", """{"id":"door","action":"}"}""", "{\"a\":{\"b\":[1,2,{}]}}  \n", """{"text":"Tür \"€\" 😀"}""")) {
            val answer = Signature.sealed(key, topic, json, now)
            val fields = Json.parseToJsonElement(answer) as JsonObject
            assertEquals(json, listOf("t", "s"), fields.keys.toList().takeLast(2))
            assertEquals(json, (Json.parseToJsonElement(json) as JsonObject).entries.toList(), fields.entries.toList().dropLast(2))
            assertEquals(now.toString(), fields["t"].toString())
            checkedAsHomeAssistantDoes(answer)
        }
    }

    @Test
    fun anAnswerWithoutAnyFieldIsStillJson() {
        for (json in listOf("{}", "{ }", " {\n}\n")) {
            val answer = Signature.sealed(key, topic, json, now)
            assertEquals(json, setOf("t", "s"), (Json.parseToJsonElement(answer) as JsonObject).keys)
            checkedAsHomeAssistantDoes(answer)
        }
    }

    /** An answer of the tablet, sent back to it, is no command: it has other fields, and is signed for another topic. */
    @Test
    fun anAnswerSentBackIsNoCommand() {
        val state = "kiolauncher/abcd1234/state/signature"
        val answer = Signature.sealed(key, state, """{"p":"UNLOCK"}""", now)
        assertEquals(setOf("p", "t", "s"), (Json.parseToJsonElement(answer) as JsonObject).keys)
        assertEquals(Verdict.Forged, SignatureGate().at(answer))
        assertEquals(Verdict.Forged, SignatureGate().at(answer, on = state))
    }

    @Test
    fun aNewKeyIsNeverTheOneBefore() {
        val keys = (1..200).map { Signature.newKey() }
        assertEquals(200, keys.toSet().size)
        assertTrue(keys.all { Regex("[0-9a-f]{64}").matches(it) })
    }

    @Test
    fun theFileNamesTheTabletAndItsTopicsAsTheyAre() {
        val file = SignatureFile.text("kiolauncher/abcd1234", key)
        assertEquals(1, Regex.fromLiteral("'kiolauncher/abcd1234': '$key',").findAll(file).count())
        assertEquals(1, Regex.fromLiteral(key).findAll(file).count())
        assertEquals("'kitchen': '$key',", SignatureFile.line("kitchen", key).trim())
        // The key is inside the one macro that is not handed out.
        assertTrue(file.indexOf(key) in file.indexOf("macro _kio_mac")..file.indexOf("endmacro"))
        assertEquals("{% from 'kiolauncher.jinja' import kio_sign %}{{ kio_sign('a/set/x', value) }}", SignatureFile.sign("a/set/x"))
        for (on in listOf(true, false)) {
            val light = SignatureFile.light("a/set/display", on)
            assertTrue(light.endsWith("{{ kio_sign('a/set/display', c) }}"))
            assertTrue(light.contains("'state': '${if (on) "ON" else "OFF"}'"))
            assertEquals(on, light.contains("brightness"))
            assertTrue(light.contains("transition"))
        }
        assertTrue(SignatureFile.verified("a/state/signature").contains("kio_valid('a/state/signature', value, 0)"))
    }

    /** The beginning of the topics is written between quotes into Home Assistant's templates: nothing in it may end them. */
    @Test
    fun noBeginningOfTopicsCanEndTheQuotesOfATemplate() {
        for (char in "'\"\\{}%\n\r\t #+/\u0000ä ".toList()) {
            assertFalse(char.toString(), Topics.isValidPrefix("kit${char}chen"))
            assertFalse(char.toString(), Topics.isValidDeviceId("abcd${char}1234"))
        }
        val topics = Topics("abcd1234", "Kitchen_1-a")
        for (topic in topics.subscriptions + topics.command("lock") + topics.state("signature")) assertTrue(topic, Regex("[A-Za-z0-9_/#-]+").matches(topic))
    }
}
