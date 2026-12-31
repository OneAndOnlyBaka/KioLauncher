// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.device

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

/**
 * Command for the "Display" light entity (Home Assistant JSON schema), e.g.
 * `{"state":"ON","brightness":40,"transition":2}`. Brightness is 0..100 percent.
 */
data class LightCommand(
    /** true = on, false = off, null = leave as is (brightness-only command). */
    val on: Boolean?,
    val brightness: Int?,
    val transitionSeconds: Double,
) {
    companion object {
        const val MAX_TRANSITION_SECONDS = 3600.0
        private val PARTS = listOf("state", "brightness", "transition")

        /** Returns null if the payload is not a usable command. Plain "ON"/"OFF" is accepted too. */
        fun parse(payload: String): LightCommand? {
            val text = payload.trim()
            when (text.uppercase()) {
                "ON" -> return LightCommand(true, null, 0.0)
                "OFF" -> return LightCommand(false, null, 0.0)
            }
            val root = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
            // A part that is there but is a list or an object is wrong, not missing: the rest would be carried out without it.
            if (PARTS.any { root[it] != null && root[it] !is JsonPrimitive }) return null
            val on = when ((root["state"] as? JsonPrimitive)?.content?.uppercase()) {
                "ON" -> true
                "OFF" -> false
                null -> null
                else -> return null
            }
            val brightness = (root["brightness"] as? JsonPrimitive)?.let {
                // Judged before the fraction is cut off, which would bring -0.9 and 100.9 into the scale. NaN is in no range.
                it.doubleOrNull?.takeIf { v -> v in 0.0..100.0 }?.toInt() ?: return null
            }
            val transition = (root["transition"] as? JsonPrimitive)?.let {
                it.doubleOrNull?.takeIf { v -> v in 0.0..MAX_TRANSITION_SECONDS } ?: return null
            } ?: 0.0
            if (on == null && brightness == null) return null
            return LightCommand(on, brightness, transition)
        }

        fun state(on: Boolean, brightness: Int): String = buildJsonObject {
            put("state", if (on) "ON" else "OFF")
            put("brightness", brightness.coerceIn(0, 100))
        }.toString()
    }
}

/** Maps brightness percent to Android's 0..255 system setting and back. 0 % is the system minimum, not off. */
object BrightnessScale {
    private const val MIN = 1
    private const val MAX = 255

    fun toSystem(percent: Int): Int = MIN + (percent.coerceIn(0, 100) * (MAX - MIN) + 50) / 100

    fun toPercent(system: Int): Int = ((system.coerceIn(MIN, MAX) - MIN) * 100 + (MAX - MIN) / 2) / (MAX - MIN)
}
