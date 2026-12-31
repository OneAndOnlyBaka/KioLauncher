// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import io.github.oneandonlybaka.kiolauncher.sip.DoorStation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Credentials that must never leave the tablet (not readable or settable via MQTT).
 * Values are encrypted with a key held in the Android Keystore.
 */
class Secrets(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("secrets", Context.MODE_PRIVATE)

    /** Held while addresses are stored together with the passwords that belong to them, wherever they come from. */
    val together = Mutex()

    private val _mqttPassword = MutableStateFlow(read(KEY_MQTT_PASSWORD))
    val mqttPassword: StateFlow<String> = _mqttPassword

    fun setMqttPassword(value: String) {
        write(KEY_MQTT_PASSWORD, value)
        _mqttPassword.value = value
    }

    private val _patternHash = MutableStateFlow(read(KEY_PATTERN))

    /** Salted hash of the unlock pattern, empty if none is set. */
    val patternHash: StateFlow<String> = _patternHash

    fun setPatternHash(value: String) {
        write(KEY_PATTERN, value)
        _patternHash.value = value
    }

    private val _recoveryHash = MutableStateFlow(read(KEY_RECOVERY))

    /** Salted hash of the password that removes a forgotten pattern, empty if none is set. */
    val recoveryHash: StateFlow<String> = _recoveryHash

    fun setRecoveryHash(value: String) {
        write(KEY_RECOVERY, value)
        _recoveryHash.value = value
    }

    private val _haToken = MutableStateFlow(read(KEY_HA_TOKEN))

    /** Long-lived access token for Home Assistant; empty if none is stored. */
    val haToken: StateFlow<String> = _haToken

    fun setHaToken(value: String) {
        write(KEY_HA_TOKEN, value)
        _haToken.value = value
    }

    private val _sipPassword = MutableStateFlow(read(KEY_SIP_PASSWORD))

    /** Password of the telephone account; empty if none is stored. */
    val sipPassword: StateFlow<String> = _sipPassword

    fun setSipPassword(value: String) {
        write(KEY_SIP_PASSWORD, value)
        _sipPassword.value = value
    }

    private val doorCameraPasswords = (1..DoorStation.MAX).associateWith { MutableStateFlow(read(doorCameraKey(it))) }

    /** Password of the camera at the door in place [slot]; empty if none is stored. */
    fun doorCameraPassword(slot: Int): StateFlow<String> = doorCameraPasswords.getValue(slot)

    fun setDoorCameraPassword(slot: Int, value: String) {
        write(doorCameraKey(slot), value)
        doorCameraPasswords.getValue(slot).value = value
    }

    /** The first door was the only one for a long time and keeps the name it had. */
    private fun doorCameraKey(slot: Int) = if (slot == 1) KEY_DOOR_CAMERA_PASSWORD else "${KEY_DOOR_CAMERA_PASSWORD}_$slot"

    private val _setupIdentity = MutableStateFlow(read(KEY_SETUP_IDENTITY))

    /** Certificate and key somebody uploaded for the setup page; empty while the tablet's own are used. */
    val setupIdentity: StateFlow<String> = _setupIdentity

    fun setSetupIdentity(value: String) {
        write(KEY_SETUP_IDENTITY, value)
        _setupIdentity.value = value
    }

    private val _signatureKey = MutableStateFlow(read(KEY_SIGNATURE))

    /** The key Home Assistant signs its commands with, see `mqtt/Signature.kt`; empty while signatures are not set up. */
    val signatureKey: StateFlow<String> = _signatureKey

    fun setSignatureKey(value: String) {
        write(KEY_SIGNATURE, value)
        _signatureKey.value = value
    }

    private fun read(name: String): String {
        val stored = prefs.getString(name, null) ?: return ""
        return runCatching {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_LEN))
            String(cipher.doFinal(bytes, IV_LEN, bytes.size - IV_LEN), Charsets.UTF_8)
        }.getOrDefault("") // key lost (e.g. restored data): the user has to enter it again
    }

    private fun write(name: String, value: String) {
        if (value.isEmpty()) {
            prefs.edit().remove(name).apply()
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val bytes = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(name, Base64.encodeToString(bytes, Base64.NO_WRAP)).apply()
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "kio-secrets"
        const val KEY_MQTT_PASSWORD = "mqtt_password"
        const val KEY_PATTERN = "pattern"
        const val KEY_RECOVERY = "pattern_recovery"
        const val KEY_HA_TOKEN = "ha_token"
        const val KEY_DOOR_CAMERA_PASSWORD = "door_camera_password"
        const val KEY_SIP_PASSWORD = "sip_password"
        const val KEY_SETUP_IDENTITY = "setup_identity"
        const val KEY_SIGNATURE = "signature_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LEN = 12
        const val TAG_BITS = 128
    }
}
