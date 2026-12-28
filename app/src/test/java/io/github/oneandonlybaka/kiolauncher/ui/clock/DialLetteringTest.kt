// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DialLetteringTest {
    @Test
    fun datesTemperaturesAndShortLinesCanBeLettered() {
        assertTrue(letterable("25.12.2026"))
        assertTrue(letterable("-12,5 °C"))
        assertTrue(letterable("7,5 °C"))
        assertTrue(letterable("Wecker Mo 06:30"))
        assertTrue(letterable("Außen 3,5 °C"))
        assertTrue(letterable("Küche – Tür offen"))
        assertTrue(letterable("Luftfeuchte 50 % (Bad)"))
        assertTrue(letterable("The quick brown fox jumps over the lazy dog"))
        assertTrue(letterable("Zwölf Boxkämpfer jagen Viktor quer über den großen Sylter Deich"))
    }

    @Test
    fun whatHasNoSignIsLeftToPlainLetters() {
        assertFalse(letterable(""))
        assertFalse(letterable("Tom & Anna"))
        assertFalse(letterable("Señor"))
        assertFalse(letterable("日本"))
    }

    @Test
    fun aNarrowSignTakesLessRoom() {
        assertTrue(letteredWidth("11") < letteredWidth("00"))
        // small letters are narrower than capitals
        assertTrue(letteredWidth("wecker") < letteredWidth("WECKER"))
        // the capital sharp s is written out
        assertEquals(letteredWidth("STRASSE"), letteredWidth("STRAẞE"), 0.0001f)
    }
}
