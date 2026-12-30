// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemLineTest {
    @Test
    fun aLineMayEndBetweenWordsOnly() {
        assertTrue(cutsWord("Waschmaschine", 11))
        assertFalse(cutsWord("Saugroboter fährt", 12))
        assertFalse(cutsWord("Waschmaschine", 13))
        assertFalse(cutsWord("Wasch-Maschine", 6))
    }

    @Test
    fun writingWithoutSpacesMayBreakAnywhere() = assertFalse(cutsWord("洗濯機が終わりました", 1 + 1))
}
