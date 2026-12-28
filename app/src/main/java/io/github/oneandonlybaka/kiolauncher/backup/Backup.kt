// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.backup

import io.github.oneandonlybaka.kiolauncher.alarm.Alarm
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmJson
import io.github.oneandonlybaka.kiolauncher.assist.wake.WakeWord
import io.github.oneandonlybaka.kiolauncher.data.BackgroundSpec
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.ConfigJson
import io.github.oneandonlybaka.kiolauncher.data.DashboardUrl
import io.github.oneandonlybaka.kiolauncher.data.textOrNull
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
enum class Forgotten { MqttPassword, HaToken, SipPassword }

/**
 * Settings and alarms as one JSON file, to put them back or on another tablet. Passwords, the
 * access token, the pattern and the accepted broker certificate are not in it, nor is
 * where the photos come from: a folder or uploaded photos are only on one tablet.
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
                put("mqtt_user", config.mqttUser)
                put("remote_config", config.remoteConfig)
                put("lock_remote_unlock", config.lockRemoteUnlock)
                put("sip_enabled", config.sipEnabled)
                put("sip_server", config.sipServer)
                put("sip_user", config.sipUser)
                put("sip_transport", config.sipTransport)
                put("sip_answer_locked", config.sipAnswerLocked)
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
            alarms = AlarmJson.decodeList((root["alarms"] as? JsonArray ?: return null).toString()),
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
        val shared = ConfigJson.apply(current, JsonObject(content.settings - BY_HAND).toString())
        val fields = Fields(shared.config, content.settings + content.local)
        if (replaces) fields.identity()
        fields.addresses()
        fields.telephone()
        fields.permissions()
        // Without an address of its own Home Assistant is where the dashboard is, and there the token goes.
        val config = fields.config.let { it.copy(haUrl = DashboardUrl.homeAssistant(it.haUrl, it.dashboardUrl, current)) }
        val home = DashboardUrl.origin(current.haUrl)
        val sameBroker = config.mqttHost == current.mqttHost && config.mqttPort == current.mqttPort && (config.mqttTls || !current.mqttTls)
        val sameHome = home.isNotEmpty() && DashboardUrl.origin(config.haUrl).equals(home, ignoreCase = true)
        val samePhone = config.sipServer == current.sipServer && config.sipTransport == current.sipTransport
        return Result(
            // A certificate was accepted for one broker; another one has to show its own.
            config = if (sameBroker && config.mqttTls) config else config.copy(mqttCertPin = ""),
            skipped = (shared.errors.map { it.substringAfter('\'', it).substringBefore('\'').take(MAX_KEY) } + fields.skipped).take(MAX_SKIPPED),
            forget = buildSet {
                if (!sameBroker) add(Forgotten.MqttPassword)
                if (!sameHome) add(Forgotten.HaToken)
                if (!samePhone) add(Forgotten.SipPassword)
            },
        )
    }

    /** The servers [content] brings that [current] does not know: passwords typed in afterwards go there. */
    fun newServers(current: Config, content: Content): List<String> =
        servers(apply(current, content, replaces = false).config) - servers(current).toSet()

    private fun servers(config: Config): List<String> = (
        listOf(config.haUrl, config.dashboardUrl, config.restDashboardUrl).map(DashboardUrl::origin) + config.mqttHost + config.sipServer
    ).filter { it.isNotEmpty() }.distinct()

    /** How deep lists and objects lie in each other; brackets in texts do not count. */
    private fun depth(text: String): Int {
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
        }

        fun addresses() {
            take("mqtt_host") { value -> host(value)?.let { copy(mqttHost = it) } }
            take("mqtt_port") { value -> (value as? JsonPrimitive)?.intOrNull?.takeIf { it in PORTS }?.let { copy(mqttPort = it) } }
            take("mqtt_tls") { value -> bool(value)?.let { copy(mqttTls = it) } }
            take("mqtt_user") { value -> line(value)?.let { copy(mqttUser = it) } }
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
            take("sip_enabled") { value -> bool(value)?.let { copy(sipEnabled = it) } }
            take("sip_server") { value -> host(value)?.let { copy(sipServer = it) } }
            take("sip_user") { value ->
                line(value)?.takeIf { user -> user.length <= MAX_NAME && user.none { it.isWhitespace() || it == '@' || it == ':' } }?.let { copy(sipUser = it) }
            }
            take("sip_transport") { value -> value.textOrNull()?.takeIf { it in TRANSPORTS }?.let { copy(sipTransport = it) } }
            take("sip_answer_locked") { value -> bool(value)?.let { copy(sipAnswerLocked = it) } }
            take("sip_door_number") { value -> line(value)?.let { copy(sipDoorNumber = it) } }
            take("sip_door_buttons") { value ->
                (value as? JsonArray)?.map { line(it) ?: return@take null }?.takeIf { it.size <= MAX_BUTTONS }?.let { copy(sipDoorButtons = it) }
            }
        }

        /** What gives Home Assistant power over the tablet can be taken away by a file, but not given. */
        fun permissions() {
            take("remote_config") { value -> bool(value)?.let { copy(remoteConfig = remoteConfig && it) } }
            take("lock_remote_unlock") { value -> bool(value)?.let { copy(lockRemoteUnlock = lockRemoteUnlock && it) } }
            take("sip_remote_calls") { value -> bool(value)?.let { copy(sipRemoteCalls = sipRemoteCalls && it) } }
            take("assist_wake_word_model") { value ->
                // One that sends the microphone to Home Assistant all the time is chosen by hand.
                WakeWord.entries.firstOrNull { it.id == value.textOrNull() }?.takeIf { it.onDevice || it == assistWakeWordModel }?.let { copy(assistWakeWordModel = it) }
            }
        }

        private fun bool(value: JsonElement): Boolean? = (value as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull

        private fun line(value: JsonElement): String? =
            value.textOrNull()?.trim()?.takeIf { text -> text.length <= MAX_LINE && text.none { it.isISOControl() } }

        private fun host(value: JsonElement): String? = line(value)?.takeIf { text -> text.none { it.isWhitespace() || it == '/' } }

        private fun address(value: JsonElement): String? = line(value)?.let(DashboardUrl::normalize)
    }

    private const val MARK = "kiolauncher_backup"
    private const val VERSION = 1

    /** In the shared part, but Home Assistant may not set them, or not freely. */
    private val BY_HAND = setOf(
        "device_name", "dashboard_url", "rest_dashboard_url", "ha_url", "background",
        "sip_door_number", "sip_door_buttons", "assist_wake_word_model",
    )
    private val TRANSPORTS = setOf("udp", "tcp", "tls")
    private val PORTS = 1..65535
    private const val MAX_LINE = 2_000
    private const val MAX_NAME = 64
    private const val MAX_DEPTH = 20
    private const val MAX_KEY = 40
    private const val MAX_SKIPPED = 10
    private const val MAX_BUTTONS = 50
    private val pretty = Json { prettyPrint = true }
}
