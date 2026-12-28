// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.lock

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
}
