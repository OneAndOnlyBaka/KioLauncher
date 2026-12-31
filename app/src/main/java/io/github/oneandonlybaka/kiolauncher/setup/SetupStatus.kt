// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import android.content.Context
import android.os.Build
import io.github.oneandonlybaka.kiolauncher.assist.HaFailure
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.mqtt.MqttStatus
import io.github.oneandonlybaka.kiolauncher.mqtt.SignatureCheck
import io.github.oneandonlybaka.kiolauncher.photos.PhotoKind
import io.github.oneandonlybaka.kiolauncher.sip.PhoneCert
import io.github.oneandonlybaka.kiolauncher.sip.PhoneStatus
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** What the interface of the setup page tells about the tablet and its connections. */
internal object SetupStatus {
    fun json(now: Long, mqtt: MqttStatus, phone: PhoneStatus, hasKey: Boolean, config: Config, check: SignatureCheck?, offer: SetupOffer): JsonObject = buildJsonObject {
        // Signatures hold for a minute, so the clocks of both sides may not differ by more.
        put("time", now)
        putJsonObject("mqtt") {
            put("state", name(mqtt))
            if (mqtt is MqttStatus.Failed) {
                put("reason", mqtt.reason)
                mqtt.certificate?.let { put("certificate", it) }
            }
        }
        if (offer.hasPhone) putJsonObject("phone") {
            put("state", phone.id)
            if (phone is PhoneStatus.Failed) put("reason", phone.reason)
            offer.phoneCertificate?.let { put("certificate", PhoneCert.fingerprint(it.encoded)) }
        }
        putJsonObject("signature") {
            put("has_key", hasKey)
            put("required", config.signedOnly)
            put("checked", config.signatureChecked)
            check?.let { put("last", name(it)) }
            if (check is SignatureCheck.ClockOff) put("seconds", check.seconds)
        }
        // Only somebody at the tablet can give these.
        putJsonObject("permissions") {
            put("microphone", offer.hasMicrophonePermission)
            put("camera", offer.hasCameraPermission)
        }
    }

    fun about(config: Config, offer: SetupOffer, topic: String, context: Context): JsonObject = buildJsonObject {
        put("device_id", config.deviceId)
        put("name", config.deviceName)
        put("topic", topic)
        @Suppress("DEPRECATION")
        put("version", context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty())
        put("android", Build.VERSION.RELEASE)
        put("model", Build.MODEL)
        put("language", context.resources.configuration.locales[0].toLanguageTag())
        put("has_phone", offer.hasPhone)
        put("has_intercom", offer.hasIntercom)
        put("has_pattern", offer.hasPattern)
        put("photos", PhotoKind.of(config.photoFolder).name.lowercase())
    }

    private fun name(status: MqttStatus) = when (status) {
        MqttStatus.Off -> "off"
        MqttStatus.Connecting -> "connecting"
        MqttStatus.Connected -> "connected"
        MqttStatus.ConnectedOld -> "connected_old"
        MqttStatus.Unprotected -> "unprotected"
        is MqttStatus.Failed -> "failed"
    }

    private fun name(check: SignatureCheck) = when (check) {
        is SignatureCheck.Fine -> "fine"
        SignatureCheck.WrongKey -> "wrong_key"
        is SignatureCheck.ClockOff -> "clock_off"
        SignatureCheck.Unsigned -> "unsigned"
    }

    fun name(failure: HaFailure) = when (failure) {
        HaFailure.NoAddress -> "no_address"
        HaFailure.Plain -> "plain"
        HaFailure.NoToken -> "no_token"
        HaFailure.Unreachable -> "unreachable"
        HaFailure.BadCertificate -> "bad_certificate"
        HaFailure.BadToken -> "bad_token"
    }
}
