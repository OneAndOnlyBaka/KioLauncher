// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.lock

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PatternHashTest {
    private val pattern = listOf(0, 1, 2, 5, 8)

    @Test
    fun validity() {
        assertTrue(PatternHash.isValid(pattern))
        assertFalse(PatternHash.isValid(listOf(0, 1, 2)))
        assertFalse(PatternHash.isValid(listOf(0, 1, 1, 2)))
        assertFalse(PatternHash.isValid(listOf(0, 1, 2, 9)))
    }

    @Test
    fun verifiesOnlyTheSamePattern() {
        val stored = PatternHash.hash(pattern)
        assertTrue(PatternHash.verify(pattern, stored))
        assertFalse(PatternHash.verify(pattern.reversed(), stored))
        assertFalse(PatternHash.verify(listOf(0, 1, 2, 5), stored))
    }

    @Test
    fun saltedAndDoesNotContainThePattern() {
        val a = PatternHash.hash(pattern)
        assertNotEquals(a, PatternHash.hash(pattern))
        assertFalse(a.contains("01258"))
    }

    @Test
    fun garbageStoredValueNeverVerifies() {
        assertFalse(PatternHash.verify(pattern, ""))
        assertFalse(PatternHash.verify(pattern, "v1:xx:yy"))
        assertFalse(PatternHash.verify(pattern, "v0:AAAA:AAAA"))
    }

    @Test
    fun aHashOfTheOlderSlowerKindStillVerifiesAndCountsAsOutdated() {
        val old = "v1:AAECAwQFBgcICQoLDA0ODw==:K73E8M5Y4csNq0XMM6IcDmqf/fJR4NXiDZzlAh0/Ktg="
        assertTrue(PatternHash.verify(listOf(0, 1, 2, 5), old))
        assertFalse(PatternHash.verify(listOf(0, 1, 2, 4), old))
        assertTrue(PatternHash.outdated(old))
        assertFalse(PatternHash.outdated(PatternHash.hash(listOf(0, 1, 2, 5))))
        assertFalse(PatternHash.outdated(""))
    }
}
