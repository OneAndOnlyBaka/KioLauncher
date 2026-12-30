// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WordsTest {
    @Test
    fun aLineMayEndBetweenWordsOnly() {
        assertTrue(cutsWord("Waschmaschine", 11))
        assertFalse(cutsWord("Saugroboter fährt", 12))
        assertFalse(cutsWord("Waschmaschine", 13))
        assertFalse(cutsWord("Wasch-Maschine", 6))
    }

    @Test
    fun writingWithoutSpacesMayBreakAnywhere() = assertFalse(cutsWord("洗濯機が終わりました", 1 + 1))

    @Test
    fun wholeWordsComeBeforeHyphensAndHyphensBeforeSmallWriting() {
        val all = settings(2)
        assertEquals(Setting(1f, 2, hyphens = false), all.first())
        assertTrue(all.indexOfFirst { it.hyphens } > all.indexOfLast { !it.hyphens && it.size >= 0.76f })
        assertTrue(all.indexOfFirst { it.size < 0.76f } > all.indexOfFirst { it.hyphens && it.size == 1f })
        assertTrue(all.all { it.size >= 0.58f })
    }

    @Test
    fun smallerWritingGetsMoreLinesOnlyInAboutTheSameHeight() {
        for (lines in 1..2) for (setting in settings(lines)) {
            assertTrue("$setting", setting.lines >= lines && setting.lines * setting.size <= lines * 1.2f)
        }
        assertEquals(2, settings(1).last().lines)
        assertEquals(3, settings(2).last().lines)
    }

    @Test
    fun aDividedWordKeepsFourLettersOnEachLine() {
        val word = "Der Feuchtigkeitssensor meldet"
        assertTrue(shortRemains(word, word.indexOf("sor meldet")))
        assertFalse(shortRemains(word, word.indexOf("sensor")))
        assertTrue(shortRemains("Der Abend", 6))
    }

    @Test
    fun aTextThatIsTooLongEndsAfterAWholeWord() {
        assertEquals("Fenster im Bad…", withoutLastWord("Fenster im Bad offen"))
        assertEquals("Fenster im…", withoutLastWord("Fenster im Bad…"))
        assertEquals("Bad…", withoutLastWord("Bad, Küche"))
        assertNull("nothing to read is left", withoutLastWord("- Waschmaschine"))
        assertNull(withoutLastWord("Waschmaschine"))
        assertNull(withoutLastWord("Waschmaschine…"))
    }
}
