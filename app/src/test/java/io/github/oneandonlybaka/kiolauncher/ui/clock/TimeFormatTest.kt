// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.util.Locale

class TimeFormatTest {
    /** The languages the launcher has its texts in. */
    private val languages = listOf("en", "de", "es", "fr", "it", "nl", "pl", "pt").map(Locale::forLanguageTag)

    @Test
    fun `with twenty-four hours every time has four figures`() {
        assertEquals("00:00", TimeFormat.digits(0, 0, is24 = true))
        assertEquals("07:05", TimeFormat.digits(7, 5, is24 = true))
        assertEquals("12:00", TimeFormat.digits(12, 0, is24 = true))
        assertEquals("19:58", TimeFormat.digits(19, 58, is24 = true))
        assertEquals("23:59", TimeFormat.digits(23, 59, is24 = true))
    }

    @Test
    fun `with twice twelve hours there is no hour nought and no leading nought`() {
        assertEquals("12:00", TimeFormat.digits(0, 0, is24 = false))
        assertEquals("12:05", TimeFormat.digits(0, 5, is24 = false))
        assertEquals("1:00", TimeFormat.digits(1, 0, is24 = false))
        assertEquals("11:59", TimeFormat.digits(11, 59, is24 = false))
        assertEquals("12:00", TimeFormat.digits(12, 0, is24 = false))
        assertEquals("1:07", TimeFormat.digits(13, 7, is24 = false))
        assertEquals("11:59", TimeFormat.digits(23, 59, is24 = false))
    }

    @Test
    fun `every hour of the day is written with one or two figures, a colon and two more`() {
        for (hour in 0..23) for (minute in listOf(0, 9, 59)) {
            assertTrue(Regex("[0-2][0-9]:[0-5][0-9]").matches(TimeFormat.digits(hour, minute, is24 = true)))
            assertTrue(Regex("(1[0-2]|[1-9]):[0-5][0-9]").matches(TimeFormat.digits(hour, minute, is24 = false)))
        }
    }

    @Test
    fun `the figures are the Western ones whatever the language`() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG-u-nu-arab"))
            assertEquals("19:58", TimeFormat.digits(19, 58, is24 = true))
            assertEquals("7:58", TimeFormat.digits(19, 58, is24 = false))
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun `with twenty-four hours no language adds the half of the day`() {
        for (locale in languages) for (hour in listOf(0, 11, 12, 23)) {
            assertEquals("", TimeFormat.suffix(hour, is24 = true, locale))
            assertEquals("19:58", TimeFormat.text(19, 58, is24 = true, locale))
        }
    }

    @Test
    fun `with twice twelve hours every language tells morning from afternoon, and noon is afternoon`() {
        for (locale in languages) {
            val morning = TimeFormat.suffix(0, is24 = false, locale)
            val afternoon = TimeFormat.suffix(12, is24 = false, locale)
            assertTrue(locale.toString(), morning.isNotBlank() && afternoon.isNotBlank())
            assertNotEquals(locale.toString(), morning, afternoon)
            assertEquals(morning, TimeFormat.suffix(11, is24 = false, locale))
            assertEquals(afternoon, TimeFormat.suffix(23, is24 = false, locale))
            assertEquals("7:58 $afternoon", TimeFormat.text(19, 58, is24 = false, locale))
            assertEquals("12:00 $morning", TimeFormat.text(0, 0, is24 = false, locale))
        }
    }

    @Test
    fun `in English the halves of the day are AM and PM`() {
        assertEquals("12:00 AM", TimeFormat.text(0, 0, is24 = false, Locale.US))
        assertEquals("11:59 AM", TimeFormat.text(11, 59, is24 = false, Locale.US))
        assertEquals("12:00 PM", TimeFormat.text(12, 0, is24 = false, Locale.US))
        assertEquals("7:58 PM", TimeFormat.text(19, 58, is24 = false, Locale.US))
    }

    @Test
    fun `dates follow the system where the launcher speaks its language`() {
        for (tag in listOf("de-DE", "de-AT", "en-GB", "en-US", "es-MX", "fr-CA", "it-CH", "nl-BE", "pl-PL", "pt-BR")) {
            val system = Locale.forLanguageTag(tag)
            assertEquals(system, TimeFormat.localeFor(system, system.language))
        }
    }

    @Test
    fun `in a language the launcher does not speak dates are English in the order of the country`() {
        assertEquals(Locale.forLanguageTag("en-SE"), TimeFormat.localeFor(Locale.forLanguageTag("sv-SE"), "en"))
        assertEquals(Locale.forLanguageTag("en-JP"), TimeFormat.localeFor(Locale.JAPAN, "en"))
        assertEquals(Locale.forLanguageTag("en-EG"), TimeFormat.localeFor(Locale.forLanguageTag("ar-EG-u-nu-arab"), "en"))
        // A system language without a country.
        assertEquals(Locale.ENGLISH, TimeFormat.localeFor(Locale.forLanguageTag("sv"), "en"))
    }

    @Test
    fun `the days of an alarm stand in the order of the week as the country counts it`() {
        fun week(tag: String) = DayOfWeek.entries.sortedBy { weekPlace(it, Locale.forLanguageTag(tag)) }
        val fromMonday = DayOfWeek.entries.toList()
        val fromSunday = listOf(DayOfWeek.SUNDAY) + fromMonday.dropLast(1)
        for (tag in listOf("de-DE", "es-ES", "fr-FR", "it-IT", "nl-NL", "pl-PL", "en-GB")) assertEquals(tag, fromMonday, week(tag))
        for (tag in listOf("en-US", "pt-BR", "es-MX", "en-CA")) assertEquals(tag, fromSunday, week(tag))
        assertEquals(DayOfWeek.SATURDAY, week("en-EG").first())
        for (tag in listOf("de-DE", "en-US", "en-EG")) {
            assertEquals(tag, (0..6).toList(), DayOfWeek.entries.map { weekPlace(it, Locale.forLanguageTag(tag)) }.sorted())
        }
    }
}
