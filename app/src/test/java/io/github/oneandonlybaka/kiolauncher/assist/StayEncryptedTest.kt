// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.assist

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StayEncryptedTest {
    @Test
    fun whatBeganEncryptedDoesNotGoOnWithout() = assertFalse(StayEncrypted.allows(beganEncrypted = true, encryptedNow = false))

    @Test
    fun aRedirectToAnEncryptedAddressIsFollowed() {
        assertTrue(StayEncrypted.allows(beganEncrypted = false, encryptedNow = true))
        assertTrue(StayEncrypted.allows(beganEncrypted = true, encryptedNow = true))
    }

    @Test
    fun whatWasAllowedWithoutEncryptionStaysSo() = assertTrue(StayEncrypted.allows(beganEncrypted = false, encryptedNow = false))
}
