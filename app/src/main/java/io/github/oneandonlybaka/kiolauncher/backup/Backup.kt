// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.backup

import io.github.oneandonlybaka.kiolauncher.sip.CallTarget
import io.github.oneandonlybaka.kiolauncher.setup.SetupForm
import io.github.oneandonlybaka.kiolauncher.sip.DoorStation
import io.github.oneandonlybaka.kiolauncher.sip.PhoneCert
import io.github.oneandonlybaka.kiolauncher.alarm.Alarm
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmJson
import io.github.oneandonlybaka.kiolauncher.assist.wake.WakeWord
import io.github.oneandonlybaka.kiolauncher.data.BackgroundSpec
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.ConfigJson
import io.github.oneandonlybaka.kiolauncher.data.DashboardUrl
import io.github.oneandonlybaka.kiolauncher.data.Plaintext
import io.github.oneandonlybaka.kiolauncher.data.textOrNull
import io.github.oneandonlybaka.kiolauncher.media.DoorCameraAddress
import io.github.oneandonlybaka.kiolauncher.mqtt.Topics
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/** What was kept for one server and may not go to another. */
enum class Forgotten(
    /** The place of the door whose camera the password is for; 0 for what belongs to no door. */
    val door: Int = 0,
) {
    MqttPassword, HaToken, SipPassword, DoorCameraPassword(1),
    Door2CameraPassword(2), Door3CameraPassword(3), Door4CameraPassword(4), Door5CameraPassword(5), Door6CameraPassword(6);

    companion object {
        val DOORS = entries.filter { it.door > 0 }

        /** What was stored with [before] and has to go once [after] is in effect. */
        fun between(before: Config, after: Config): Set<Forgotten> = buildSet {
            // Accepting another certificate decides as well whom the password goes to.
            val newCertificate = after.mqttCertPin.isNotEmpty() && after.mqttCertPin != before.mqttCertPin
            // So does allowing what was held back until now: the password and the token would go out readable at once.
            val nowAllowed = after.allowPlain && !before.allowPlain
            if (!sameBroker(before, after) || newCertificate || nowAllowed && Plaintext.Broker in Plaintext.wanted(after)) add(MqttPassword)
            if (!DashboardUrl.sameOrigin(after.haUrl, before.haUrl) ||
                nowAllowed && Plaintext.HomeAssistant in Plaintext.wanted(after)
            ) {
                add(HaToken)
            }
            // Another way to the same server is no other server, unless it gives up the encryption.
            val lessSafe = before.sipTransport == "tls" && after.sipTransport != "tls"
            val newSystem = after.sipCert.isNotEmpty() && after.sipCert != before.sipCert
            if (before.sipServer != after.sipServer || lessSafe || newSystem) add(SipPassword)
            for (secret in DOORS) if (!DoorCameraAddress.sameServer(before.door(secret.door).camera, after.door(secret.door).camera)) add(secret)
        }

        /**
         * What has to go when the form at the tablet, which took [before] to be stored, writes [form] over [stored]. A
         * server changed in the form keeps its password: whoever is there sees both. The camera at a door does not, and
         * neither does a password that was stored for a third server in the meantime, which the form never showed.
         */
        fun byForm(before: Config, stored: Config, form: Config): Set<Forgotten> =
            between(stored, form) - (between(before, form) - between(before, stored)).filterNot { it in DOORS }.toSet()

        /** The same broker, reached no less protected than before. */
        fun sameBroker(before: Config, after: Config): Boolean =
            after.mqttHost == before.mqttHost && after.mqttPort == before.mqttPort && (after.mqttTls || !before.mqttTls)
    }
}

/**
 * Settings and alarms as one JSON file, to put them back or on another tablet. Passwords, the
 * access token, the pattern and the accepted certificates are not in it, nor is
 * where the photos come from: a folder or uploaded photos are only on one tablet. What is written
 * to a file is locked with a password, see [SealedBackup]; files from before that are still read.
 *
 * The part Home Assistant can read too is written and checked by [ConfigJson]; what is settable at
 * the tablet only stands beside it and is dealt with here.
 */
object Backup {
    class Content(val deviceId: String, val alarms: List<Alarm>, internal val settings: JsonObject, internal val local: JsonObject)

    /** [skipped] are the keys whose value could not be used, [forget] the secrets that have to go. */
    class Result(val config: Config, val skipped: List<String>, val forget: Set<Forgotten>)

    const val MAX_LENGTH = 1_000_000

    fun encode(config: Config, alarms: List<Alarm>): String = pretty.encodeToString(
        JsonObject.serializer(),
        buildJsonObject {
            put(MARK, VERSION)
            put("settings", Json.parseToJsonElement(ConfigJson.encode(config)))
            put("tablet", buildJsonObject {
                put("device_id", config.deviceId)
                put("mqtt_topic", config.mqttTopic)
                put("mqtt_host", config.mqttHost)
                put("mqtt_port", config.mqttPort)
                put("mqtt_tls", config.mqttTls)
                put("allow_plain", config.allowPlain)
                put("mqtt_user", config.mqttUser)
                put("remote_config", config.remoteConfig)
                put("lock_remote_unlock", config.lockRemoteUnlock)
                put("sip_enabled", config.sipEnabled)
                put("sip_server", config.sipServer)
                put("sip_user", config.sipUser)
                put("sip_transport", config.sipTransport)
                put("more_doors", DoorStation.json(config.moreDoors, cameras = true))
                put("door_camera", config.doorCamera)
                put("door_camera_user", config.doorCameraUser)
                put("sip_answer_locked", config.sipAnswerLocked)
                put("intercom_enabled", config.intercomEnabled)
                put("sip_remote_calls", config.sipRemoteCalls)
            })
            put("alarms", Json.parseToJsonElement(AlarmJson.encode(alarms)))
        },
    )

    /** Null if [text] is no backup, or one of a later version. */
    fun parse(text: String): Content? {
        // Nested without end it would only break what walks through it.
        if (depth(text) > MAX_DEPTH) return null
        val root = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
        if ((root[MARK] as? JsonPrimitive)?.intOrNull !in 1..VERSION) return null
        val local = root["tablet"] as? JsonObject ?: return null
        return Content(
            deviceId = local["device_id"].textOrNull().orEmpty(),
            // A sound from a file names something on the tablet, as for the timer: never an address in the network to fetch it from.
            alarms = AlarmJson.decodeList((root["alarms"] as? JsonArray ?: return null).toString())
                .map { if (it.tone.isEmpty() || it.tone.startsWith("content://")) it else it.copy(tone = "") },
            settings = root["settings"] as? JsonObject ?: return null,
            local = local,
        )
    }

    /**
     * [current] with everything out of [content].
     *
     * @param replaces the tablet takes the place of the one the backup is from, so Home Assistant
     *   sees the same device. Otherwise it keeps its own id, name and topics.
     */
    fun apply(current: Config, content: Content, replaces: Boolean): Result {
        // Each key is judged in one place, wherever the file has it: the shared part knows nothing of the tablet's own.
        val shared = ConfigJson.apply(current, JsonObject(content.settings - BY_HAND - TABLET).toString())
        val fields = Fields(shared.config, content.settings + content.local)
        if (replaces) fields.identity()
        fields.addresses()
        fields.telephone()
        fields.permissions()
        // Without an address of its own Home Assistant is where the dashboard is, and there the token goes.
        val config = fields.config.let { it.copy(haUrl = DashboardUrl.homeAssistant(it.haUrl, it.dashboardUrl, current)) }
        return Result(
            // A certificate was accepted for one broker or telephone system; another one has to show its own.
            config = config.copy(
                mqttCertPin = if (Forgotten.sameBroker(current, config) && config.mqttTls) config.mqttCertPin else "",
                sipCert = PhoneCert.kept(current, config),
            ),
            skipped = (shared.errors.map { it.substringAfter('\'', it).substringBefore('\'').take(MAX_KEY) } + fields.skipped)
                .distinct().take(MAX_SKIPPED),
            forget = Forgotten.between(current, config),
        )
    }

    /** The servers [content] brings that [current] does not know: passwords typed in afterwards go there. */
    fun newServers(current: Config, content: Content): List<String> =
        servers(apply(current, content, replaces = false).config) - servers(current).toSet()

    private fun servers(config: Config): List<String> = (
        listOf(config.haUrl, config.dashboardUrl, config.restDashboardUrl).map(DashboardUrl::origin) +
            config.mqttHost + config.sipServer + config.doors.map { DoorCameraAddress.server(it.camera).orEmpty() }
    ).filter { it.isNotEmpty() }.distinct()

    /** How deep lists and objects lie in each other; brackets in texts do not count. */
    internal fun depth(text: String): Int {
        var depth = 0
        var deepest = 0
        var quoted = false
        var escaped = false
        for (char in text) {
            when {
                escaped -> escaped = false
                quoted && char == '\\' -> escaped = true
                char == '"' -> quoted = !quoted
                quoted -> Unit
                char == '{' || char == '[' -> deepest = maxOf(deepest, ++depth)
                char == '}' || char == ']' -> depth--
            }
        }
        return deepest
    }

    /** Takes over one field after the other; one that is missing stays as it is. */
    private class Fields(var config: Config, private val values: Map<String, JsonElement>) {
        val skipped = ArrayList<String>()

        private fun take(key: String, change: Config.(JsonElement) -> Config?) {
            val value = values[key] ?: return
            val changed = config.change(value)
            if (changed == null) skipped += key else config = changed
        }

        fun identity() {
            take("device_id") { value -> value.textOrNull()?.takeIf(Topics::isValidDeviceId)?.let { copy(deviceId = it) } }
            take("device_name") { value -> line(value)?.takeIf { it.length <= MAX_NAME }?.let { copy(deviceName = it) } }
            take("mqtt_topic") { value -> value.textOrNull()?.takeIf(Topics::isValidPrefix)?.let { copy(mqttTopic = it) } }
            // Home Assistant goes on seeing the same device.
            take("assist_device") { value -> value.textOrNull()?.takeIf(ConfigJson::isDevice)?.let { copy(assistDevice = it) } }
        }

        fun addresses() {
            take("mqtt_host") { value -> host(value)?.let { copy(mqttHost = it) } }
            take("mqtt_port") { value -> (value as? JsonPrimitive)?.intOrNull?.takeIf { it in PORTS }?.let { copy(mqttPort = it) } }
            take("mqtt_tls") { value -> bool(value)?.let { copy(mqttTls = it) } }
            take("mqtt_user") { value -> line(value)?.takeIf { it.length <= SetupForm.MAX_USER }?.let { copy(mqttUser = it) } }
            take("dashboard_url") { value -> address(value)?.let { copy(dashboardUrl = it) } }
            take("rest_dashboard_url") { value -> address(value)?.let { copy(restDashboardUrl = it) } }
            take("ha_url") { value -> address(value)?.let { copy(haUrl = it) } }
            // The picture itself is not in the backup.
            take("background") { value ->
                value.textOrNull()?.trim()?.takeIf { BackgroundSpec.parse(it) != null && (it != BackgroundSpec.LOCAL || background == it) }
                    ?.let { copy(background = it) }
            }
        }

        fun telephone() {
            take("sip_targets") { value ->
                (value as? JsonArray)?.map { line(it) ?: return@take null }
                    ?.takeIf { lines ->
                        lines.size <= ConfigJson.MAX_CALL_TARGETS && lines.all { it.length <= ConfigJson.MAX_CALL_TARGET_LENGTH } &&
                            CallTarget.parse(lines).size == lines.size
                    }
                    ?.let { copy(sipTargets = it) }
            }
            // A sound chosen at the tablet may be a file; a message from Home Assistant may not name one, a backup may.
            take("timer_tone") { value -> line(value)?.takeIf { it.isEmpty() || it.startsWith("content://") }?.let { copy(timerTone = it) } }
            take("sip_enabled") { value -> bool(value)?.let { copy(sipEnabled = it) } }
            take("sip_server") { value -> host(value)?.takeIf { '@' !in it }?.let { copy(sipServer = it) } }
            take("sip_user") { value ->
                line(value)?.takeIf { user -> user.length <= MAX_NAME && user.none { it.isWhitespace() || it == '@' || it == ':' } }?.let { copy(sipUser = it) }
            }
            take("sip_transport") { value -> value.textOrNull()?.takeIf { it in TRANSPORTS }?.let { copy(sipTransport = it) } }
            take("sip_door_number") { value ->
                line(value)?.takeIf { DoorStation.numberValid(it) }?.let { copy(sipDoorNumber = it) }
            }
            take("sip_door_call") { value -> line(value)?.takeIf(DoorStation::numberValid)?.let { copy(sipDoorCall = it) } }
            take("sip_door_name") { value -> line(value)?.takeIf(DoorStation::nameValid)?.let { copy(sipDoorName = it) } }
            take("more_doors") { value -> DoorStation.more(value)?.let { copy(moreDoors = it) } }
            take("door_camera") { value -> line(value)?.takeIf(DoorCameraAddress::isValid)?.let { copy(doorCamera = it) } }
            take("door_camera_user") { value -> line(value)?.takeIf { it.length <= DoorCameraAddress.MAX_NAME }?.let { copy(doorCameraUser = it) } }
            take("sip_door_buttons") { value ->
                (value as? JsonArray)?.map { line(it) ?: return@take null }
                    ?.takeIf(DoorStation::buttonsValid)?.let { copy(sipDoorButtons = it) }
            }
        }

        /** What gives Home Assistant power over the tablet can be taken away by a file, but not given. */
        fun permissions() {
            take("allow_plain") { value -> bool(value)?.let { copy(allowPlain = allowPlain && it) } }
            take("remote_config") { value -> bool(value)?.let { copy(remoteConfig = remoteConfig && it) } }
            take("lock_remote_unlock") { value -> bool(value)?.let { copy(lockRemoteUnlock = lockRemoteUnlock && it) } }
            take("intercom_enabled") { value -> bool(value)?.let { copy(intercomEnabled = intercomEnabled && it) } }
            take("sip_remote_calls") { value -> bool(value)?.let { copy(sipRemoteCalls = sipRemoteCalls && it) } }
            // What a locked panel still does is widened at the tablet only.
            take("sip_answer_locked") { value -> bool(value)?.let { copy(sipAnswerLocked = sipAnswerLocked && it) } }
            take("assist_wake_word_model") { value ->
                // One that sends the microphone to Home Assistant all the time is chosen by hand.
                WakeWord.entries.firstOrNull { it.id == value.textOrNull() }?.takeIf { it.onDevice || it == assistWakeWordModel }?.let { copy(assistWakeWordModel = it) }
            }
        }

        private fun bool(value: JsonElement): Boolean? = (value as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull

        private fun line(value: JsonElement): String? =
            value.textOrNull()?.trim()?.takeIf { text -> text.length <= MAX_LINE && text.none { it.isISOControl() } }

        /** As the setup page takes it: the same field must not be looser through a file. */
        private fun host(value: JsonElement): String? =
            line(value)?.takeIf { text -> text.length <= SetupForm.MAX_HOST && text.none { it.isWhitespace() || it == '/' } }

        private fun address(value: JsonElement): String? = line(value)?.let(DashboardUrl::normalize)
    }

    internal const val MARK = "kiolauncher_backup"
    private const val VERSION = 1

    /** In the shared part, but Home Assistant may not set them, or not freely. */
    private val BY_HAND = setOf(
        "device_name", "dashboard_url", "rest_dashboard_url", "ha_url", "background",
        "sip_door_number", "sip_door_name", "sip_door_call", "sip_door_buttons", "sip_more_doors", "sip_targets", "timer_tone", "assist_wake_word_model", "assist_device",
    )

    /** The part beside the shared one. */
    private val TABLET = setOf(
        "device_id", "mqtt_topic", "mqtt_host", "mqtt_port", "mqtt_tls", "allow_plain", "mqtt_user", "remote_config", "lock_remote_unlock",
        "sip_enabled", "sip_server", "sip_user", "sip_transport", "sip_answer_locked", "sip_remote_calls", "intercom_enabled",
        "door_camera", "door_camera_user", "more_doors",
    )
    private val TRANSPORTS = setOf("udp", "tcp", "tls")
    private val PORTS = 1..65535
    private const val MAX_LINE = 2_000
    private const val MAX_NAME = 64
    internal const val MAX_DEPTH = 20
    private const val MAX_KEY = 40
    private const val MAX_SKIPPED = 10
    private val pretty = Json { prettyPrint = true }
}
