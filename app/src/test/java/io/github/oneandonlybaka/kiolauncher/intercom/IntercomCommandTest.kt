// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.intercom

import io.github.oneandonlybaka.kiolauncher.notify.Media
import io.github.oneandonlybaka.kiolauncher.notify.NotifyAction
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** One line for sound, as the library writes it. */
internal val SOUND_SDP = listOf(
    "v=0", "o=- 1 2 IN IP4 127.0.0.1", "s=-", "t=0 0", "a=group:BUNDLE 0", "m=audio 9 UDP/TLS/RTP/SAVPF 111", "c=IN IP4 0.0.0.0",
    "a=candidate:1 1 udp 2122260223 192.0.2.7 50000 typ host", "a=ice-ufrag:abcd", "a=ice-pwd:0123456789012345678901",
    "a=fingerprint:sha-256 AA:BB", "a=setup:actpass", "a=mid:0", "a=sendrecv", "a=rtpmap:111 opus/48000/2", "",
).joinToString("\r\n")

class IntercomCommandTest {
    private fun parse(text: String) = IntercomJson.parse(text)

    @Test
    fun `a door rings with its camera and its buttons`() {
        val ring = parse(
            """{"command":"ring","id":"door-1","name":" Front door ","camera":"camera.front_door","timeout":30,
               "actions":[{"id":"open","label":"Open"},{"id":"light"}]}""",
        )
        val actions = listOf(NotifyAction("open", "Open"), NotifyAction("light", "light"))
        assertEquals(IntercomCommand.Ring("door-1", "Front door", "camera.front_door", false, 30, actions), ring)
    }

    @Test
    fun `a ring can bring more cameras along, as a message can`() {
        fun media(text: String) = (parse("""{"command":"ring","id":"a","name":"A","camera":"camera.door","media":$text}""") as IntercomCommand.Ring?)?.media
        assertEquals(
            listOf(Media(Media.Kind.Camera, "camera.yard", "Yard", 2), Media(Media.Kind.Image, "image.last_visitor")),
            media("""[{"camera":"camera.yard","label":"Yard","priority":2},{"image":"image.last_visitor"}]"""),
        )
        assertEquals(emptyList<Media>(), media("null"))
        fun many(count: Int) = (1..count).joinToString(",", "[", "]") { """{"camera":"camera.c$it"}""" }
        assertEquals(Media.MAX_MEDIA, media(many(Media.MAX_MEDIA))?.size)
        for (bad in listOf(many(Media.MAX_MEDIA + 1), "{}", """["camera.a"]""", """[{"camera":"light.a"}]""")) assertNull(bad, media(bad))
    }

    @Test
    fun `a panel rings without anything else`() {
        assertEquals(IntercomCommand.Ring("k7", "Kitchen", null, true, 45, emptyList()), parse("""{"command":"ring","id":"k7","name":"Kitchen","panel":true}"""))
    }

    @Test
    fun `what does not fit is refused as a whole`() {
        fun ring(more: String) = parse("""{"command":"ring","id":"a","name":"A"$more}""")
        assertNotNull(ring(""))
        for (more in listOf(
            ""","camera":"light.kitchen"""", ""","camera":"camera.a/../../b"""", ""","camera":"http://example/a"""", ""","camera":7""",
            ""","camera":"camera.a","panel":true""", ""","panel":"true"""", ""","panel":1""", ""","timeout":4""", ""","timeout":301""",
            ""","timeout":"soon"""", ""","actions":{}""", ""","actions":[{"label":"x"}]""",
            ""","actions":[${(1..5).joinToString(",") { """{"id":"b$it"}""" }}]""",
        )) assertNull(more, ring(more))
        for (text in listOf(
            "", "ring", "[]", "{}", """{"command":"ring"}""", """{"command":"ring","id":"a"}""", """{"command":"ring","id":"a","name":" "}""",
            """{"command":"ring","id":"a b","name":"A"}""", """{"command":"ring","id":"${"x".repeat(65)}","name":"A"}""", """{"command":"ring","id":7,"name":"A"}""",
        )) assertNull(text, parse(text))
    }

    @Test
    fun `nothing answers, starts or opens the microphone`() {
        for (word in listOf("answer", "call", "dial", "accept", "unmute", "listen", "Ring")) {
            assertNull(word, parse("""{"command":"$word","id":"a","name":"A","target":"b"}"""))
            assertNull(word, parse(word))
        }
    }

    @Test
    fun `names are short and one line`() {
        val ring = parse("""{"command":"ring","id":"a","name":"A\nB${"c".repeat(100)}"}""") as IntercomCommand.Ring
        assertTrue(ring.name.startsWith("ABc"))
        assertEquals(60, ring.name.length)
    }

    @Test
    fun `an end may say why`() {
        assertEquals(IntercomCommand.End("a", null), parse("""{"command":"end","id":"a"}"""))
        assertEquals(IntercomCommand.End("a", EndReason.Busy), parse("""{"command":"end","id":"a","reason":"busy"}"""))
        assertNull(parse("""{"command":"end","id":"a","reason":"because"}"""))
        assertNull(parse("""{"command":"end"}"""))
    }

    @Test
    fun `the list of whom to call has its bounds`() {
        fun list(count: Int) = (1..count).joinToString(",") { """{"id":"r$it","name":"Room $it"}""" }
        assertEquals(12, (parse("""{"command":"targets","targets":[${list(12)}]}""") as IntercomCommand.Targets).targets.size)
        assertEquals(IntercomCommand.Targets(emptyList()), parse("""{"command":"targets","targets":[]}"""))
        assertNull(parse("""{"command":"targets","targets":[${list(13)}]}"""))
        assertNull("twice the same", parse("""{"command":"targets","targets":[{"id":"a","name":"A"},{"id":"a","name":"B"}]}"""))
        assertNull(parse("""{"command":"targets","targets":[{"id":"a"}]}"""))
        assertNull(parse("""{"command":"targets"}"""))
    }

    @Test
    fun `the list survives a restart, and rubbish in its place does no harm`() {
        val targets = listOf(IntercomTarget("kitchen", "Küche \"2\""), IntercomTarget("all", "All"))
        assertEquals(targets, IntercomJson.restore(IntercomJson.store(targets)))
        for (text in listOf("", "{}", "[1]", "null", "[{]")) assertEquals(emptyList<IntercomTarget>(), IntercomJson.restore(text))
    }

    @Test
    fun `what one panel says to the other is about sound only`() {
        fun signal(sdp: String, type: String = "offer") = parse("""{"command":"signal","id":"a","type":"$type","sdp":${JsonPrimitive(sdp)}}""")
        assertEquals(IntercomCommand.Signal("a", TalkDescription(TalkDescription.Kind.Offer, SOUND_SDP)), signal(SOUND_SDP))
        assertNotNull(signal(SOUND_SDP, "answer"))
        assertNull(signal(SOUND_SDP, "rollback"))
        val whole = """{"command":"signal","id":"a","type":"offer","from":%s,"sdp":${JsonPrimitive(SOUND_SDP)}}"""
        assertEquals("p2", (parse(whole.format("\"p2\"")) as IntercomCommand.Signal).from)
        for (bad in listOf("2", "\"a b\"", "null")) assertNull(bad, parse(whole.format(bad)))
        val offer = """{"command":"signal","id":"a","type":"offer","target":%s,"sdp":${JsonPrimitive(SOUND_SDP)}}"""
        assertEquals("all", (parse(offer.format("\"all\"")) as IntercomCommand.Signal).target)
        assertNull(parse(offer.format("7")))
        assertEquals(IntercomCommand.Reached("a", 30), parse("""{"command":"reached","id":"a","timeout":30}"""))
        assertNull(parse("""{"command":"reached","id":"a","timeout":3000}"""))
        assertEquals(IntercomCommand.End("a", null, "p2"), parse("""{"command":"end","id":"a","from":"p2"}"""))
        assertEquals(IntercomCommand.End("a", EndReason.Taken), parse("""{"command":"end","id":"a","reason":"taken"}"""))
        for (bad in listOf(
            "", "hello", SOUND_SDP + "m=video 9 UDP/TLS/RTP/SAVPF 96\r\n", SOUND_SDP + "m=application 9 UDP/DTLS/SCTP webrtc-datachannel\r\n",
            SOUND_SDP + "m=audio 9 UDP/TLS/RTP/SAVPF 111\r\n", SOUND_SDP.replace("m=audio", "m=video"), SOUND_SDP.replace("sha-256", "sha-1"),
            SOUND_SDP + "a=crypto:1 AES_CM_128_HMAC_SHA1_80 inline:x\r\n", SOUND_SDP + "a=candidate:1 1 udp 1 192.0.2.7 5 typ host\r\n".repeat(40),
            SOUND_SDP + "a=x:" + "y".repeat(IntercomJson.MAX_SDP), SOUND_SDP + "\u0000",
        )) assertFalse(bad.take(300), IntercomJson.isSoundOnly(bad))
        assertNull(signal(SOUND_SDP + "m=video 9 UDP/TLS/RTP/SAVPF 96\r\n"))
    }

    @Test
    fun `events are written so that Home Assistant can read them`() {
        assertEquals("""{"event_type":"call","id":"a","target":"kitchen"}""", IntercomEvent(IntercomEvent.CALL, "a", "target" to "kitchen").json())
        assertEquals("""{"event_type":"answered","id":"a"}""", IntercomEvent(IntercomEvent.ANSWERED, "a").json())
        val told = IntercomEvent.signal("a", TalkDescription(TalkDescription.Kind.Answer, SOUND_SDP), "all", "p2")
        assertTrue(told, told.startsWith("""{"id":"a","target":"all","to":"p2","type":"answer""""))
        assertEquals("what one panel sends the other can read", IntercomCommand.Signal("a", TalkDescription(TalkDescription.Kind.Answer, SOUND_SDP), target = "all"), parse(told.replaceFirst("{", """{"command":"signal",""")))
    }

    @Test
    fun `a word about a door needs the door and the word`() {
        assertEquals(IntercomCommand.Note("a", "It is open."), parse("""{"command":"note","id":"a","text":" It is open.\n"}"""))
        for (bad in listOf("""{"command":"note","id":"a"}""", """{"command":"note","text":"x"}""", """{"command":"note","id":"a","text":" "}""", """{"command":"note","id":"a","text":7}""")) {
            assertNull(bad, parse(bad))
        }
    }

    @Test
    fun `holding and joining are read strictly`() {
        assertEquals(IntercomCommand.Hold("a", true, "p1", 7), parse("""{"command":"hold","id":"a","on":true,"from":"p1","at":7}"""))
        for (part in listOf(""""on":true,""", ""","from":"p1"""", ""","at":7""")) assertNull(part, parse("""{"command":"hold","id":"a","on":true,"from":"p1","at":7}""".replace(part, "")))
        assertNull(parse("""{"command":"hold","id":"a"}"""))
        assertNull(parse("""{"command":"hold","id":"a","on":"true","from":"p1","at":7}"""))
        assertEquals("p2", (parse("""{"command":"ring","id":"a","name":"A","panel":true,"from":"p2"}""") as IntercomCommand.Ring).from)
        fun join(more: String, from: String = "p1") = parse("""{"command":"join","id":"a","from":"$from","leg":"b","name":"Hall","outgoing":true$more}""")
        assertEquals(IntercomCommand.Join("a", "p1", "b", "Hall", "p2", null, true), join(""","peer":"p2""""))
        assertEquals(IntercomCommand.Join("a", "p1", "b", "Hall", null, "camera.door", true), join(""","camera":"camera.door""""))
        for (bad in listOf("", ""","peer":"p2","camera":"camera.door"""", ""","camera":"light.door"""", ""","peer":7""", ""","camera":null""")) assertNull(bad, join(bad))
        assertNull(join(""","peer":"p2"""", from = "p 1"))
        assertNull("who brings them in has to be known", parse("""{"command":"join","id":"a","leg":"b","name":"Hall","outgoing":true,"peer":"p2"}"""))
        assertNull(parse("""{"command":"join","id":"a","from":"p1","leg":"b","name":"Hall","peer":"p2"}"""))
    }
}
