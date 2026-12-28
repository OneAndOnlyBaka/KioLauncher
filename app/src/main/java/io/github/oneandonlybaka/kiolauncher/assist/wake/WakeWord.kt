// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.assist.wake

/**
 * What the assistant can be called with, and who listens for it. The [phrase]s are names and stay
 * the same in every language; the models know only their English pronunciation.
 */
enum class WakeWord(val id: String, val phrase: String?, val cutoff: Float) {
    OkayNabu("okay_nabu", "Okay Nabu", 0.97f),
    HeyJarvis("hey_jarvis", "Hey Jarvis", 0.97f),
    HeyMycroft("hey_mycroft", "Hey Mycroft", 0.95f),

    /** The microphone is streamed to Home Assistant, whose own engine and wake word are used. */
    HomeAssistant("home_assistant", null, 1f),
    ;

    /** Whether the tablet itself listens for it. */
    val onDevice get() = phrase != null
}
