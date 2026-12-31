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
    fun `a temperature just below zero is not shown as minus nothing`() {
        assertEquals("0 °C", WeatherNow("snowy", -0.04, "°C").temperatureText(Locale.GERMANY))
        assertEquals("0 °C", WeatherNow("snowy", -0.0, "°C").temperatureText(Locale.GERMANY))
        assertEquals("-0,1 °C", WeatherNow("snowy", -0.05001, "°C").temperatureText(Locale.GERMANY))
        assertEquals("-1 °C", WeatherNow("snowy", -0.96, "°C").temperatureText(Locale.GERMANY))
    }

    @Test
    fun `temperatures are rounded to one place and keep their noughts before the point`() {
        assertEquals("100 °F", WeatherNow("sunny", 100.0, "°F").temperatureText(Locale.US))
        assertEquals("20 °C", WeatherNow("sunny", 19.96, "°C").temperatureText(Locale.US))
        assertEquals("-10 °C", WeatherNow("sunny", -10.0, "°C").temperatureText(Locale.US))
        assertEquals("7.3 °C", WeatherNow("sunny", 7.3456, "°C").temperatureText(Locale.US))
        assertEquals("7°", WeatherNow("sunny", 7.0, " ").temperatureText(Locale.US))
        assertEquals("7.5°", WeatherNow("sunny", 7.5, "").temperatureText(Locale.US))
    }

    @Test
    fun `what is no number is no temperature`() {
        assertNull(WeatherNow("sunny", Double.NaN, "°C").temperatureText(Locale.US))
        assertNull(WeatherNow("sunny", Double.POSITIVE_INFINITY, "°C").temperatureText(Locale.US))
        assertNull(Weather.parse(Json.parseToJsonElement("""["sunny", "NaN", "°C"]"""))?.temperatureText(Locale.US))
        assertEquals(WeatherNow("sunny", null, "°C"), Weather.parse(Json.parseToJsonElement("""["sunny", "warm", "°C"]""")))
    }

    @Test
    fun `the comma follows the language in all eight`() {
        val now = WeatherNow("sunny", 7.5, "°C")
        for (tag in listOf("de-DE", "es-ES", "fr-FR", "it-IT", "nl-NL", "pl-PL", "pt-PT", "pt-BR")) {
            assertEquals(tag, "7,5 °C", now.temperatureText(Locale.forLanguageTag(tag)))
        }
        for (tag in listOf("en-US", "en-GB", "de-CH", "es-MX")) assertEquals(tag, "7.5 °C", now.temperatureText(Locale.forLanguageTag(tag)))
    }

    @Test
    fun `an answer of another shape is no weather`() {
        for (answer in listOf("""[]""", """["sunny", 1]""", """["sunny", 1, "°C", 4]""", """{"state":"sunny"}""", """["", 7, "°C"]""", "null", "5")) {
            assertNull(answer, Weather.parse(Json.parseToJsonElement(answer)))
        }
        // A condition this launcher has no words for is still weather.
        assertEquals("tornado", Weather.parse(Json.parseToJsonElement("""["tornado", 7, "°C"]"""))?.condition)
        assertNull(Weather.conditionText("tornado"))
    }

    @Test
    fun `only a weather entity is asked for`() {
        assertTrue(Weather.isEntity("weather.forecast_home_2"))
        assertTrue(Weather.isEntity("weather." + "a".repeat(80)))
        for (bad in listOf("", "weather.", "weather", "Weather.home", "weather.Home", "weather.home ", " weather.home", "weather.ho me",
            "weather.home.x", "weather.home'", "weather.home\n", "weather.home\"", "weather.home}}", "weather." + "a".repeat(81), "weather.höme")) {
            assertFalse(bad, Weather.isEntity(bad))
        }
    }

    @Test
    fun entityNames() {
        assertTrue(Weather.isEntity("weather.home"))
        assertFalse(Weather.isEntity("sensor.temperature"))
        assertFalse(Weather.isEntity("weather.home') }}"))
    }
}
