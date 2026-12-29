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

    @Test
    fun aListWithinTextMustBeAListOfThatSize() {
        for (text in listOf("", " ", "[", "]", "[1,", "{}", "null", "\"[1,2]\"", "[1,2,3]", "[[1,2]]", "1,2")) {
            assertNull(text, HaTemplate.texts(kotlinx.serialization.json.JsonPrimitive(text), 2))
        }
        assertEquals(emptyList<String>(), HaTemplate.texts(kotlinx.serialization.json.JsonPrimitive("[]"), 0))
        assertNull(HaTemplate.texts(kotlinx.serialization.json.JsonNull, 0))
        assertNull(HaTemplate.texts(kotlinx.serialization.json.JsonObject(emptyMap()), 0))
        // Lists and objects within the list are no texts, and neither is null; numbers and truths are written out.
        assertEquals(listOf("", "", "", "1.5", "true"), HaTemplate.texts(kotlinx.serialization.json.Json.parseToJsonElement("""[null, [1], {"a":1}, 1.5, true]"""), 5))
        assertNull(HaTemplate.texts(kotlinx.serialization.json.JsonPrimitive("[" + "[".repeat(100_000)), 1))
    }
}
