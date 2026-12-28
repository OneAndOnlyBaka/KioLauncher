// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.weather

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class WeatherTest {
    @Test
    fun parsesListAndText() {
        assertEquals(WeatherNow("partlycloudy", 7.5, "°C"), Weather.parse(Json.parseToJsonElement("""["partlycloudy", 7.5, "°C"]""")))
        assertEquals(WeatherNow("rainy", 3.0, "°C"), Weather.parse(JsonPrimitive("""["rainy", 3, "°C"]""")))
        assertEquals(WeatherNow("sunny", null, ""), Weather.parse(Json.parseToJsonElement("""["sunny", null, null]""")))
    }

    @Test
    fun nothingWhileTheEntityIsSilent() {
        assertNull(Weather.parse(Json.parseToJsonElement("""["unavailable", null, null]""")))
        assertNull(Weather.parse(Json.parseToJsonElement("""["unknown", null, null]""")))
        assertNull(Weather.parse(Json.parseToJsonElement("""["sunny"]""")))
        assertNull(Weather.parse(JsonPrimitive("nonsense")))
    }

    @Test
    fun temperatureText() {
        assertEquals("7 °C", WeatherNow("sunny", 7.0, "°C").temperatureText(Locale.GERMANY))
        assertEquals("7,5 °C", WeatherNow("sunny", 7.5, "°C").temperatureText(Locale.GERMANY))
        assertEquals("7.5 °F", WeatherNow("sunny", 7.5, "°F").temperatureText(Locale.US))
        assertEquals("-7,5 °C", WeatherNow("sunny", -7.5, "°C").temperatureText(Locale.forLanguageTag("ar-EG")))
        assertEquals("-3.2 °F", WeatherNow("sunny", -3.2, "°F").temperatureText(Locale.US))
        assertEquals("10 °C", WeatherNow("sunny", 10.0, "°C").temperatureText(Locale.GERMANY))
        assertEquals("0 °C", WeatherNow("sunny", 0.0, "°C").temperatureText(Locale.GERMANY))
        assertNull(WeatherNow("sunny", null, "°C").temperatureText())
    }

    @Test
    fun entityNames() {
        assertTrue(Weather.isEntity("weather.home"))
        assertFalse(Weather.isEntity("sensor.temperature"))
        assertFalse(Weather.isEntity("weather.home') }}"))
    }
}
