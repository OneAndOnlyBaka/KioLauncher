// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.assist

import io.github.oneandonlybaka.kiolauncher.data.Plaintext
import io.github.oneandonlybaka.kiolauncher.data.text
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/** What a voice pipeline of Home Assistant reports while it runs. */
sealed interface AssistEvent {
    /** The pipeline is ready; audio goes to [handlerId]. */
    data class RunStart(val handlerId: Int?) : AssistEvent
    data object WakeWordStart : AssistEvent
    data object WakeWordDetected : AssistEvent
    data object SttStart : AssistEvent
    /** Home Assistant heard the end of the sentence; no more audio is needed. */
    data object SpeechEnded : AssistEvent
    data class Heard(val text: String) : AssistEvent
    data class Answer(val text: String, val conversationId: String?, val continueConversation: Boolean) : AssistEvent
    data class Speech(val url: String) : AssistEvent
    data object RunEnd : AssistEvent
    data class Failed(val code: String, val message: String) : AssistEvent
}

object AssistEvents {
    private fun JsonObject.obj(key: String) = this[key] as? JsonObject

    /** Translates one message of the `assist_pipeline/run` command; null for those of no interest. */
    fun parse(message: JsonObject): AssistEvent? {
        when (message.text("type")) {
            "result" -> {
                if ((message["success"] as? JsonPrimitive)?.booleanOrNull != false) return null
                val error = message.obj("error")
                return AssistEvent.Failed(error?.text("code").orEmpty(), error?.text("message").orEmpty())
            }
            "event" -> Unit
            else -> return null
        }
        val event = message.obj("event") ?: return null
        val data = event.obj("data") ?: JsonObject(emptyMap())
        return when (event.text("type")) {
            "run-start" -> AssistEvent.RunStart((data.obj("runner_data")?.get("stt_binary_handler_id") as? JsonPrimitive)?.intOrNull)
            "wake_word-start" -> AssistEvent.WakeWordStart
            "wake_word-end" -> AssistEvent.WakeWordDetected
            "stt-start" -> AssistEvent.SttStart
            "stt-vad-end" -> AssistEvent.SpeechEnded
            "stt-end" -> AssistEvent.Heard(data.obj("stt_output")?.text("text").orEmpty())
            "intent-end" -> {
                val output = data.obj("intent_output")
                AssistEvent.Answer(
                    text = output?.obj("response")?.obj("speech")?.obj("plain")?.text("speech").orEmpty(),
                    conversationId = output?.text("conversation_id"),
                    continueConversation = (output?.get("continue_conversation") as? JsonPrimitive)?.booleanOrNull == true,
                )
            }
            "tts-end" -> data.obj("tts_output")?.text("url")?.let(AssistEvent::Speech)
            "run-end" -> AssistEvent.RunEnd
            "error" -> AssistEvent.Failed(data.text("code").orEmpty(), data.text("message").orEmpty())
            else -> null
        }
    }
}

/** Where a spoken answer is fetched. Home Assistant names it, so it is no more trusted than any other message. */
object SpeechAddress {
    private const val MAX_LENGTH = 2_000
    private val ENCRYPTED = Regex("https://[^/?#]+.*", RegexOption.IGNORE_CASE)
    private val PLAIN = Regex("http://[^/?#]+.*", RegexOption.IGNORE_CASE)

    /**
     * The address to play for what Home Assistant at [home] names as its [answer], or null if that is not played.
     * A path is taken from Home Assistant itself. A full address is one in the network and nothing else: the
     * player would also open a file or another app's data. Without encryption it is fetched only where Home
     * Assistant itself is reached that way and that is allowed, so the spoken text does not cross readable
     * although the conversation did not. This judges the address that is named: where its server sends the player
     * on is not looked at.
     */
    fun of(home: String, allowPlain: Boolean, answer: String): String? {
        val address = answer.trim()
        return when {
            address.length > MAX_LENGTH || address.any { it.isISOControl() } -> null
            address.startsWith("/") -> home.trimEnd('/') + address
            ENCRYPTED.matches(address) -> address
            PLAIN.matches(address) -> address.takeIf { allowPlain && Plaintext.isPlain(home) }
            else -> null
        }
    }
}
