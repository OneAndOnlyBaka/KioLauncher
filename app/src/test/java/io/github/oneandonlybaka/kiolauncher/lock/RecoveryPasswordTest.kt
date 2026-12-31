// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.lock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecoveryPasswordTest {
    @Test
    fun onlyWhatTheKeysOnTheLockedScreenCanType() {
        assertTrue(RecoveryPassword.isValid("Garden-42"))
        assertTrue(RecoveryPassword.isValid("aZ09-_.!?@#+*"))
        assertFalse(RecoveryPassword.isValid("short-1"))
        assertFalse(RecoveryPassword.isValid("with space 1"))
        assertFalse(RecoveryPassword.isValid("Gärtchen-42"))
        // Capital letters of other alphabets whose small form is a plain letter.
        assertFalse(RecoveryPassword.isValid("garden-42K".replace('K', '\u212A')))
        assertFalse(RecoveryPassword.isValid("a".repeat(RecoveryPassword.MAX_LENGTH + 1)))
    }

    @Test
    fun theHashOpensForTheSamePasswordOnly() {
        val stored = RecoveryPassword.hash("Garden-42")
        assertTrue(RecoveryPassword.verify("Garden-42", stored))
        assertFalse(RecoveryPassword.verify("garden-42", stored))
        assertFalse(RecoveryPassword.verify("Garden-43", stored))
        assertFalse(stored.contains("Garden"))
        assertNotEquals(stored, RecoveryPassword.hash("Garden-42"))
    }

    @Test
    fun nothingOpensWithoutAStoredPassword() {
        for (stored in listOf("", "r1", "r1::", "r1:AAAA:", "v2:AAAA:AAAA", "r1:not base64:AAAA")) {
            assertFalse(RecoveryPassword.verify("Garden-42", stored))
        }
        assertFalse(RecoveryPassword.verify("", RecoveryPassword.hash("Garden-42")))
    }

    @Test
    fun `eight to sixty-four characters make a password`() {
        assertFalse(RecoveryPassword.isValid(""))
        assertFalse(RecoveryPassword.isValid("a".repeat(RecoveryPassword.MIN_LENGTH - 1)))
        assertTrue(RecoveryPassword.isValid("a".repeat(RecoveryPassword.MIN_LENGTH)))
        assertTrue(RecoveryPassword.isValid("a".repeat(RecoveryPassword.MAX_LENGTH)))
        assertTrue(RecoveryPassword.isValid("12345678"))
        assertTrue(RecoveryPassword.isValid("-_.!?@#+*"))
    }

    @Test
    fun `every letter, figure and sign on the keys is allowed, small and capital`() {
        val keys = RecoveryPassword.LETTERS + RecoveryPassword.LETTERS.uppercase() + RecoveryPassword.DIGITS + RecoveryPassword.SIGNS
        assertEquals(26 + 26 + 10 + 9, keys.toSet().size)
        for (key in keys) assertTrue(key.toString(), RecoveryPassword.isValid("garden42$key"))
    }

    @Test
    fun `nothing else is, however much it looks like a key`() {
        val others = listOf(
            ' ', '\t', '\n', '\u0000', ',', ';', ':', '/', '\\', '"', '\'', '$', '%', '&', '(', '=', '~', '<', '|',
            'ä', 'ß', 'é', 'ı', 'İ', 'а', 'О', '０', '９', '٣', '\u00A0', '\u200B', '\u017F',
        )
        for (other in others) assertFalse("U+%04X".format(other.code), RecoveryPassword.isValid("garden42$other"))
        assertFalse(RecoveryPassword.isValid("garden42🔑"))
    }

    @Test
    fun `a stored value that was cut or added to opens nothing`() {
        val stored = RecoveryPassword.hash("Garden-42")
        val (version, salt, hash) = stored.split(':')
        val damaged = listOf(
            "$version:$salt", "$version::$hash", "$version:$salt:$hash:", "R1:$salt:$hash", "r2:$salt:$hash", "$version:$hash:$salt",
            "$version:$salt:${hash.dropLast(4)}", " $stored",
        )
        for (value in damaged) assertFalse(value, RecoveryPassword.verify("Garden-42", value))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `what is no password is not hashed`() {
        RecoveryPassword.hash("short")
    }
}
