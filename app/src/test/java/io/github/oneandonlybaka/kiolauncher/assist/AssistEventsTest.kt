// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.assist

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AssistEventsTest {
    private fun parse(text: String) = AssistEvents.parse(Json.parseToJsonElement(text) as JsonObject)
    private fun event(type: String, data: String = "{}") = parse("""{"id":3,"type":"event","event":{"type":"$type","data":$data}}""")

    @Test fun runStartCarriesAudioHandler() =
        assertEquals(AssistEvent.RunStart(7), event("run-start", """{"pipeline":"x","runner_data":{"stt_binary_handler_id":7,"timeout":60}}"""))

    @Test fun runStartWithoutAudio() = assertEquals(AssistEvent.RunStart(null), event("run-start", """{"runner_data":{"stt_binary_handler_id":null}}"""))

    @Test fun heardText() = assertEquals(AssistEvent.Heard("Turn on the light"), event("stt-end", """{"stt_output":{"text":"Turn on the light"}}"""))

    @Test fun answer() = assertEquals(
        AssistEvent.Answer("Light turned on", "abc", true),
        event("intent-end", """{"intent_output":{"response":{"speech":{"plain":{"speech":"Light turned on"}}},"conversation_id":"abc","continue_conversation":true}}"""),
    )

    @Test fun speechUrl() = assertEquals(AssistEvent.Speech("/api/tts_proxy/x.mp3"), event("tts-end", """{"tts_output":{"url":"/api/tts_proxy/x.mp3","mime_type":"audio/mpeg"}}"""))

    @Test fun pipelineError() = assertEquals(AssistEvent.Failed("stt-no-text-recognized", "No text"), event("error", """{"code":"stt-no-text-recognized","message":"No text"}"""))

    @Test fun rejectedCommand() = assertEquals(
        AssistEvent.Failed("pipeline-not-found", "nope"),
        parse("""{"id":3,"type":"result","success":false,"error":{"code":"pipeline-not-found","message":"nope"}}"""),
    )

    @Test fun uninterestingMessages() {
        assertNull(parse("""{"id":3,"type":"result","success":true,"result":null}"""))
        assertNull(event("intent-progress", """{"chat_log_delta":{}}"""))
        assertEquals(AssistEvent.SpeechEnded, event("stt-vad-end", """{"timestamp":900}"""))
        assertEquals(AssistEvent.RunEnd, event("run-end"))
    }

    @Test fun originOfDashboardUrl() {
        assertEquals("http://ha.local:8123", AssistController.origin("http://ha.local:8123/lovelace/tablet?kiosk"))
        assertEquals("https://ha.example", AssistController.origin("https://ha.example/"))
        assertEquals("", AssistController.origin("nonsense"))
    }

    @Test fun messagesOfTheWrongShapeAreOfNoInterest() {
        for (text in listOf(
            "{}", """{"type":null}""", """{"type":7}""", """{"type":["event"]}""", """{"type":"event"}""", """{"type":"event","event":null}""",
            """{"type":"event","event":"run-start"}""", """{"type":"event","event":[]}""", """{"type":"event","event":{}}""",
            """{"type":"event","event":{"type":null}}""", """{"type":"event","event":{"type":7,"data":{}}}""", """{"type":"pong"}""",
            """{"type":"EVENT","event":{"type":"run-end"}}""", """{"type":"event","event":{"type":"RUN-END"}}""",
            """{"type":"result"}""", """{"type":"result","success":null}""", """{"type":"result","success":"no"}""", """{"type":"result","success":0}""",
        )) assertNull(text, parse(text))
    }

    @Test fun eventsWithOddDataStillSayWhatHappened() {
        assertEquals(AssistEvent.RunEnd, parse("""{"type":"event","event":{"type":"run-end","data":"none"}}"""))
        assertEquals(AssistEvent.RunStart(null), event("run-start"))
        for (handler in listOf("\"one\"", "1.5", "99999999999", "true", "[1]", "{}")) {
            assertEquals(handler, AssistEvent.RunStart(null), event("run-start", """{"runner_data":{"stt_binary_handler_id":$handler}}"""))
        }
        assertEquals(AssistEvent.RunStart(null), event("run-start", """{"runner_data":[1]}"""))
        assertEquals(AssistEvent.Heard(""), event("stt-end"))
        assertEquals(AssistEvent.Heard(""), event("stt-end", """{"stt_output":{"text":null}}"""))
        assertEquals(AssistEvent.Heard(""), event("stt-end", """{"stt_output":{"text":["a"]}}"""))
        assertEquals(AssistEvent.Heard(""), event("stt-end", """{"stt_output":"text"}"""))
        assertEquals(AssistEvent.Answer("", null, false), event("intent-end"))
        assertEquals(AssistEvent.Answer("", null, false), event("intent-end", """{"intent_output":{"response":{"speech":{"plain":"hello"}},"conversation_id":5,"continue_conversation":"yes"}}"""))
        assertEquals(AssistEvent.Answer("", null, false), event("intent-end", """{"intent_output":{"response":{"speech":[]},"continue_conversation":null}}"""))
        assertNull(event("tts-end"))
        assertNull(event("tts-end", """{"tts_output":{"url":null}}"""))
        assertNull(event("tts-end", """{"tts_output":{"url":5}}"""))
        assertEquals(AssistEvent.Failed("", ""), event("error"))
        assertEquals(AssistEvent.Failed("", ""), event("error", """{"code":5,"message":["x"]}"""))
        assertEquals(AssistEvent.Failed("", ""), parse("""{"type":"result","success":false}"""))
        assertEquals(AssistEvent.Failed("", ""), parse("""{"type":"result","success":false,"error":"broken"}"""))
    }

    @Test fun theOriginOfWhatIsNoAddressIsEmpty() {
        for (url in listOf("", " ", "ha.example:8123", "/lovelace", "http://", "http:///x", "http://ha example/", "javascript:alert(1)", "file:///sdcard", "http://ha.example:port/")) {
            assertEquals(url, "", AssistController.origin(url))
        }
        assertEquals("http://other.example", AssistController.origin("http://ha.example@other.example/x"))
        assertEquals("https://ha.example:8443", AssistController.origin("https://user:secret@ha.example:8443/x?y#z"))
    }
}
