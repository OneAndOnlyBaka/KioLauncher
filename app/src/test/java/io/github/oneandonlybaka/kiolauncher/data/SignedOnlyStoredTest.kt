// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignedOnlyStoredTest {
    @Test fun aNewInstallationAsksForSignedCommands() = assertTrue(signedOnlyStored(null, hasDeviceId = false))

    @Test fun anInstallationFromBeforeSignaturesGoesOnWithout() = assertFalse(signedOnlyStored(null, hasDeviceId = true))

    @Test fun aStoredSwitchCounts() {
        assertTrue(signedOnlyStored(true, hasDeviceId = true))
        assertFalse(signedOnlyStored(false, hasDeviceId = true))
        assertFalse(signedOnlyStored(false, hasDeviceId = false))
    }

    @Test fun otherTopicsAskForAnotherCheck() {
        val checked = Config(deviceId = "test1", signatureChecked = true)
        assertTrue(checked.copy(deviceName = "Hall", mqttHost = "other").doubtingSignature(checked).signatureChecked)
        assertFalse(checked.copy(mqttTopic = "hall").doubtingSignature(checked).signatureChecked)
        assertFalse(checked.copy(deviceId = "test2").doubtingSignature(checked).signatureChecked)
    }
}
