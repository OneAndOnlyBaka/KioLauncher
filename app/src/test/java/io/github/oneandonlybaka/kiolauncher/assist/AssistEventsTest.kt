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
}
