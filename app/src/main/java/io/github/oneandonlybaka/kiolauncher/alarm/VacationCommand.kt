// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.alarm

import io.github.oneandonlybaka.kiolauncher.data.textOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** A vacation entered from Home Assistant, for several alarms at once. */
sealed interface VacationCommand {
    /** The alarms [ids], or all that repeat and are switched on, stay silent during [pause]. */
    data class Enter(val pause: AlarmPause, val ids: Set<String>?) : VacationCommand

    /** No alarm is paused any longer. */
    data object End : VacationCommand

    companion object {
        const val EXPECTED = "expected {\"from\": \"YYYY-MM-DD\", \"until\": \"YYYY-MM-DD\", \"alarms\": [ids]} or {\"end\": true}"
        private const val MAX_PAYLOAD = 4_000

        /**
         * `{"from":"2027-01-01","until":"2027-01-09","alarms":["weekdays"]}`; `from` and `alarms` may be
         * left out. `{"end":true}` ends it. Null for anything else.
         */
        fun parse(payload: String): VacationCommand? {
            if (payload.length > MAX_PAYLOAD) return null
            val json = runCatching { Json.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return null
            if ("end" in json) {
                return End.takeIf { json.size == 1 && (json["end"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull == true }
            }
            val pause = AlarmJson.parsePause(JsonObject(json - "alarms")) ?: return null
            val list = json["alarms"] ?: return Enter(pause, null)
            val ids = (list as? JsonArray)?.map { it.textOrNull()?.takeIf(Alarm::isValidId) ?: return null }
            return ids?.takeIf { it.isNotEmpty() && it.size <= Alarm.MAX_ALARMS }?.let { Enter(pause, it.toSet()) }
        }
    }
}
