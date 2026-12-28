// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.assist

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HaTemplateTest {
    @Test
    fun readsAListAndAListWrittenOutAsText() {
        val expected = listOf("playing", "", "7.5")
        assertEquals(expected, HaTemplate.texts(Json.parseToJsonElement("""["playing", null, 7.5]"""), size = 3))
        assertEquals(expected, HaTemplate.texts(JsonPrimitive("""["playing", null, 7.5]"""), size = 3))
    }

    @Test
    fun turnsAwayWhatIsNoListOfTheExpectedSize() {
        assertNull(HaTemplate.texts(Json.parseToJsonElement("""["playing", null]"""), size = 3))
        assertNull(HaTemplate.texts(JsonPrimitive("nonsense"), size = 3))
        assertNull(HaTemplate.texts(Json.parseToJsonElement("""{"state": "playing"}"""), size = 3))
    }
}
