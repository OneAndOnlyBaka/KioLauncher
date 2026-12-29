// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.lock

import org.junit.Assert.assertEquals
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

    @Test
    fun `a pattern has four to nine dots of the pad, each once`() {
        assertTrue(PatternHash.isValid(listOf(0, 1, 2, 3)))
        assertTrue(PatternHash.isValid((0..8).toList()))
        assertTrue(PatternHash.isValid(listOf(8, 0, 6, 2, 4)))
        assertFalse(PatternHash.isValid(emptyList()))
        assertFalse(PatternHash.isValid((0..9).toList()))
        assertFalse(PatternHash.isValid(listOf(-1, 0, 1, 2)))
        assertFalse(PatternHash.isValid(listOf(0, 1, 2, 3, 0)))
        assertFalse(PatternHash.isValid(listOf(0, 1, 2, Int.MAX_VALUE)))
    }

    @Test
    fun `patterns of every length open with their own hash and no other`() {
        val longest = listOf(4, 0, 1, 2, 5, 8, 7, 6, 3)
        val hashes = (PatternHash.MIN_DOTS..9).associateWith { PatternHash.hash(longest.take(it)) }
        for ((size, stored) in hashes) {
            for (tried in PatternHash.MIN_DOTS..9) assertEquals("$size $tried", size == tried, PatternHash.verify(longest.take(tried), stored))
        }
    }

    @Test
    fun `what is no pattern opens nothing, whatever is stored`() {
        val stored = PatternHash.hash(pattern)
        assertFalse(PatternHash.verify(emptyList(), stored))
        assertFalse(PatternHash.verify(listOf(0, 1, 2), stored))
        assertFalse(PatternHash.verify(pattern + pattern, stored))
        assertFalse(PatternHash.verify(listOf(0, 1, 2, 5, 8, 8), stored))
    }

    @Test
    fun `a stored value that was cut or added to opens nothing`() {
        val stored = PatternHash.hash(pattern)
        val (version, salt, hash) = stored.split(':')
        val damaged = listOf(
            "$version:$salt", "$version:$salt:", "$version::$hash", "$version:$salt:$hash:", ":$salt:$hash", "$salt:$hash", "v3:$salt:$hash",
            "V2:$salt:$hash", " $stored", "$version:$salt:${hash.dropLast(4)}", "$version:${salt.dropLast(4)}:$hash", "$version:$hash:$salt",
            "$version:$salt:${hash.reversed()}", "$version:$salt:$hash\n", "$version:$salt:AAAA", "$version:$salt:!!!!",
        )
        for (value in damaged) assertFalse(value, PatternHash.verify(pattern, value))
        // The older kind counts more rounds: the same salt and hash under its name are another hash.
        assertFalse(PatternHash.verify(pattern, "v1:$salt:$hash"))
    }

    @Test
    fun `the hash is of the newest kind and holds a salt of sixteen bytes`() {
        val (version, salt, hash) = PatternHash.hash(pattern).split(':')
        assertEquals("v2", version)
        assertEquals(16, java.util.Base64.getDecoder().decode(salt).size)
        assertEquals(32, java.util.Base64.getDecoder().decode(hash).size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `what is no pattern is not hashed`() {
        PatternHash.hash(listOf(0, 1, 2))
    }
}
