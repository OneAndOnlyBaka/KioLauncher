// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.settings

import io.github.oneandonlybaka.kiolauncher.device.ControlTier
import io.github.oneandonlybaka.kiolauncher.mqtt.MqttStatus
import io.github.oneandonlybaka.kiolauncher.sip.PhoneStatus
import io.github.oneandonlybaka.kiolauncher.ui.home.DeviceStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsPartsTest {
    private val deviceInOrder = DeviceStatus(ControlTier.Accessibility, canSetBrightness = true)

    @Test
    fun nothingNeedsAttentionWhenAllIsWell() {
        val sections = sectionsNeedingAttention(
            MqttStatus.Connected, plaintext = false, deviceInOrder, phoneEnabled = true, PhoneStatus.Ready, phoneNeedsSetup = false,
        )
        assertEquals(emptySet<Section>(), sections)
    }

    @Test
    fun failedBrokerMarksConnection() {
        val sections = sectionsNeedingAttention(
            MqttStatus.Failed("refused"), plaintext = false, deviceInOrder, phoneEnabled = false, PhoneStatus.Off, phoneNeedsSetup = false,
        )
        assertEquals(setOf(Section.Connection), sections)
    }

    @Test
    fun unencryptedConnectionsMarkConnection() {
        val sections = sectionsNeedingAttention(
            MqttStatus.Connected, plaintext = true, deviceInOrder, phoneEnabled = false, PhoneStatus.Off, phoneNeedsSetup = false,
        )
        assertEquals(setOf(Section.Connection), sections)
    }

    @Test
    fun missingRightsOrSecureSystemLockMarkDevice() {
        val troubled = listOf(
            DeviceStatus(ControlTier.None, canSetBrightness = true),
            DeviceStatus(ControlTier.DeviceOwner, canSetBrightness = false),
            DeviceStatus(ControlTier.Accessibility, canSetBrightness = true, systemLockSecure = true),
        )
        for (device in troubled) {
            val sections = sectionsNeedingAttention(
                MqttStatus.Off, plaintext = false, device, phoneEnabled = false, PhoneStatus.Off, phoneNeedsSetup = false,
            )
            assertEquals(setOf(Section.Device), sections)
        }
    }

    @Test
    fun phoneTroubleCountsOnlyWhileThePhoneIsOn() {
        val failed = PhoneStatus.Failed("no route")
        val on = sectionsNeedingAttention(MqttStatus.Off, plaintext = false, deviceInOrder, phoneEnabled = true, failed, phoneNeedsSetup = false)
        val off = sectionsNeedingAttention(MqttStatus.Off, plaintext = false, deviceInOrder, phoneEnabled = false, failed, phoneNeedsSetup = true)
        assertEquals(setOf(Section.Phone), on)
        assertEquals(emptySet<Section>(), off)
        val needsSetup = sectionsNeedingAttention(
            MqttStatus.Off, plaintext = false, deviceInOrder, phoneEnabled = true, PhoneStatus.Ready, phoneNeedsSetup = true,
        )
        assertEquals(setOf(Section.Phone), needsSetup)
    }

    @Test
    fun theTelephoneIsOfferedOnlyWithItsApp() {
        assertEquals(Section.entries, sectionsShown(phoneInstalled = true))
        assertEquals(Section.entries - Section.Phone, sectionsShown(phoneInstalled = false))
    }

    @Test
    fun numberFieldTakesSixDigits() {
        assertEquals("123456", ShortInput.Number.accepted("12a 34-5678"))
        assertEquals("", ShortInput.Number.accepted("abc"))
    }

    @Test
    fun timeFieldTakesDigitsAndColon() {
        assertEquals("22:30", ShortInput.Time.accepted("22:30h"))
        assertEquals("6:150", ShortInput.Time.accepted(" 6:15 00"))
    }

    @Test
    fun fieldsTakeNoDigitsOfOtherScripts() {
        // Arabic-Indic, Devanagari and full-width digits: digits to Unicode, but no stored time or number is written with them.
        assertEquals("", ShortInput.Number.accepted("\u0661\u0662\u0969\uFF14"))
        assertEquals(":", ShortInput.Time.accepted("\u0662\u0662:\u0660\u0660"))
        assertEquals("2:30", ShortInput.Time.accepted("\u06622:3\uFF100"))
    }

    @Test
    fun plainFieldTakesEverything() {
        assertEquals(" Küche 1 ", ShortInput.Plain.accepted(" Küche 1 "))
    }

    @Test
    fun aLockThatHoldsTheLauncherOnlyMarksTheLock() {
        val bare = DeviceStatus(ControlTier.None, canSetBrightness = true)
        val sections = sectionsNeedingAttention(
            MqttStatus.Connected, plaintext = false, bare, phoneEnabled = false, PhoneStatus.Off, phoneNeedsSetup = false, lockInUse = true,
        )
        assertEquals(setOf(Section.Device, Section.Lock), sections)
        val unused = sectionsNeedingAttention(
            MqttStatus.Connected, plaintext = false, bare, phoneEnabled = false, PhoneStatus.Off, phoneNeedsSetup = false, lockInUse = false,
        )
        assertEquals(setOf(Section.Device), unused)
    }
}
