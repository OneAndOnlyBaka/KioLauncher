// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import io.github.oneandonlybaka.kiolauncher.intercom.IntercomEvent
import io.github.oneandonlybaka.kiolauncher.data.ClockColor
import io.github.oneandonlybaka.kiolauncher.data.ClockStyle
import io.github.oneandonlybaka.kiolauncher.data.ColorTheme
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.Mode
import io.github.oneandonlybaka.kiolauncher.data.RestDisplay
import io.github.oneandonlybaka.kiolauncher.sleep.SleepTimer
import java.text.Normalizer
import java.util.Locale
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** What Home Assistant shows as the device. */
data class DeviceInfo(
    val id: String,
    val name: String,
    val manufacturer: String,
    val model: String,
    val swVersion: String,
)

/** Which optional hardware sensors this tablet has. Entities are only announced for those. */
data class SensorCaps(
    val light: Boolean = false,
    val proximity: Boolean = false,
    val temperature: Boolean = false,
    val humidity: Boolean = false,
    val pressure: Boolean = false,
    /** A front camera that can be watched for movement. */
    val motion: Boolean = false,
)

/** Builds the Home Assistant MQTT discovery messages (topic to JSON payload, to be retained). */
object Discovery {
    const val PREFIX = "homeassistant"

    /** Longest text Home Assistant may send for an address or a background. */
    private const val MAX_TEXT = 255

    fun messages(
        topics: Topics,
        device: DeviceInfo,
        caps: SensorCaps,
        player: Boolean = false,
        /** Keys of sensors the user does not want in Home Assistant; they are announced as removed. */
        hidden: Set<String> = emptySet(),
        /** If given, receives key and name of every sensor that can be hidden. */
        catalog: MutableList<Pair<String, String>>? = null,
        /** The name of an entity in the tablet's language, by its key; null keeps the English one. */
        translate: (String) -> String? = { null },
        /** Whether Home Assistant has a key to sign with: then there is a button to try it and a sensor for the answer. */
        signature: Boolean = false,
        /** Whether everything Home Assistant sends is to be signed, see [SignatureFile]. */
        signed: Boolean = false,
        /** Whether the entities of [Keys.SIGNED_STATES] believe the tablet's signature only. */
        signedStates: Boolean = false,
    ): List<Pair<String, String>> = Entities(topics, device, hidden, catalog, translate, signed, signedStates).apply {
        dashboard()
        announcements()
        pageSwitching()
        background()
        lock()
        nightMode()
        clockLines()
        linkedEntities()
        appearance()
        idleTimes()
        music(player)
        voiceAssistant()
        telephone()
        intercom()
        alarmsAndTimers()
        messageResponse()
        power()
        display()
        volumes()
        activity()
        environment(caps)
        diagnostics()
        signature(signature)
    }.messages

    /** Key and name of every sensor this tablet offers, for switching single ones off in the settings. */
    fun catalog(caps: SensorCaps, player: Boolean, translate: (String) -> String? = { null }): List<Pair<String, String>> {
        val found = ArrayList<Pair<String, String>>()
        messages(Topics("catalog"), DeviceInfo("catalog", "", "", "", ""), caps, player, catalog = found, translate = translate)
        return found
    }

    /**
     * The sensors whose values stay on the tablet: those switched off in the settings, and "Motion"
     * while nobody watches the camera. Controls are not among them, whatever [hidden] says: Home
     * Assistant could not show them without their state.
     */
    fun withheld(hidden: Set<String>, motionEnabled: Boolean): Set<String> =
        (if (motionEnabled) hidden else hidden + Keys.MOTION) intersect sensorKeys

    private val sensorKeys: Set<String> by lazy {
        val everything = SensorCaps(light = true, proximity = true, temperature = true, humidity = true, pressure = true, motion = true)
        catalog(everything, player = true).map { it.first }.toSet()
    }

    /** The switch that enables or disables one alarm. Alarms come and go, so these are announced one by one. */
    fun alarmSwitch(
        topics: Topics, device: DeviceInfo, alarmId: String, name: String, label: String = "Alarm $name", signed: Boolean = false,
    ): Pair<String, String> =
        message(topics, device, "switch", Keys.alarm(alarmId), "Alarm $name", label, signed) {
            put("state_topic", topics.state(Keys.alarm(alarmId)))
            put("command_topic", topics.command(Keys.alarm(alarmId)))
            put("icon", "mdi:alarm")
        }

    /** The choice what one alarm wakes with, out of the names in [options]. */
    fun alarmSound(
        topics: Topics, device: DeviceInfo, alarmId: String, name: String, label: String, options: Collection<String>, signed: Boolean = false,
    ): Pair<String, String> =
        message(topics, device, "select", Keys.wakeSound(alarmId), "Alarm $name sound", label, signed) {
            put("state_topic", topics.state(Keys.wakeSound(alarmId)))
            put("command_topic", topics.command(Keys.wakeSound(alarmId)))
            putJsonArray("options") { options.forEach { add(JsonPrimitive(it)) } }
            put("icon", "mdi:music-note")
        }

    /**
     * Where the display's light is announced. Home Assistant does not take up another kind of light for an entity it
     * has: the old one has to be taken away first, see [display][Entities.display].
     */
    fun lightTopic(topics: Topics) = "$PREFIX/light/${topics.node}/${Keys.DISPLAY}/config"

    /** Discovery topics of entities that earlier versions announced; cleared with an empty payload. */
    fun retired(topics: Topics): List<String> =
        listOf("$PREFIX/binary_sensor/${topics.node}/screen/config")

    private fun message(
        topics: Topics,
        device: DeviceInfo,
        component: String,
        key: String,
        /** The English name; the entity's id in Home Assistant is made from it. */
        name: String,
        /** What Home Assistant shows. */
        label: String,
        /** Whether what the entity sends is wrapped and signed by a template in Home Assistant. */
        signed: Boolean,
        extra: JsonObjectBuilder.() -> Unit,
    ): Pair<String, String> {
        // Not the topic's node: the entities stay the same ones when the topics are renamed.
        val identity = "kiolauncher_${device.id}"
        val payload = buildJsonObject {
            put("name", label)
            put("unique_id", "${identity}_$key")
            // Home Assistant would make the id from the name, and automations would depend on the language.
            put("default_entity_id", "$component.${slug("${device.name} $name")}")
            put("availability_topic", topics.availability)
            putJsonObject("device") {
                putJsonArray("identifiers") { add(JsonPrimitive(identity)) }
                put("name", device.name)
                put("manufacturer", device.manufacturer)
                put("model", device.model)
                put("sw_version", device.swVersion)
            }
            extra()
        }
        // Every kind of entity that sends something takes a template for it, except the light, which brings its own.
        val command = (payload["command_topic"] as? JsonPrimitive)?.content
        val whole = if (signed && command != null && TEMPLATES.none(payload::containsKey)) {
            JsonObject(payload + ("command_template" to JsonPrimitive(SignatureFile.sign(command))))
        } else {
            payload
        }
        return "$PREFIX/$component/${topics.node}/$key/config" to whole.toString()
    }

    private val TEMPLATES = setOf("command_template", "command_on_template")

    /** `Küche 2` to `kuche_2`: the characters Home Assistant allows in the id of an entity. */
    internal fun slug(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')

    /**
     * Collects the entities of one tablet in the order they are announced. The functions in the
     * first half each add one kind of entity, those in the second half one group of them.
     */
    private class Entities(
        private val topics: Topics,
        private val device: DeviceInfo,
        private val hidden: Set<String>,
        private val catalog: MutableList<Pair<String, String>>?,
        private val translate: (String) -> String?,
        private val signed: Boolean,
        private val signedStates: Boolean,
    ) {
        val messages = ArrayList<Pair<String, String>>()

        private fun entity(component: String, key: String, name: String, extra: JsonObjectBuilder.() -> Unit) {
            val label = translate(key) ?: name
            val message = message(topics, device, component, key, name, label, signed) {
                extra()
                if (signedStates && key in Keys.SIGNED_STATES) believeSignedOnly(component, key)
            }
            val hideable = component == "sensor" || component == "binary_sensor"
            if (hideable) catalog?.add(key to label)
            messages += if (hideable && key in hidden) message.first to "" else message
        }

        /** Takes the state from the signed topic. A refused message leaves the entity as it is: a lock and a binary sensor pass over an empty value, a sensor would show it. */
        private fun JsonObjectBuilder.believeSignedOnly(component: String, key: String) {
            val topic = topics.signedState(key)
            put("state_topic", topic)
            put("value_template", SignatureFile.state(topic, refused = if (component == "sensor") "this.state" else "''"))
            put("json_attributes_topic", topic)
            put("json_attributes_template", SignatureFile.stateTime(topic))
        }

        private fun sensor(
            key: String,
            name: String,
            deviceClass: String? = null,
            unit: String? = null,
            measurement: Boolean = false,
            diagnostic: Boolean = false,
            icon: String? = null,
        ) = entity("sensor", key, name) {
            put("state_topic", topics.state(key))
            deviceClass?.let { put("device_class", it) }
            unit?.let { put("unit_of_measurement", it) }
            if (measurement) put("state_class", "measurement")
            if (diagnostic) put("entity_category", "diagnostic")
            icon?.let { put("icon", it) }
        }

        private fun binary(key: String, name: String, deviceClass: String? = null, diagnostic: Boolean = false) =
            entity("binary_sensor", key, name) {
                put("state_topic", topics.state(key))
                put("payload_on", "ON")
                put("payload_off", "OFF")
                deviceClass?.let { put("device_class", it) }
                if (diagnostic) put("entity_category", "diagnostic")
            }

        private fun button(
            key: String,
            name: String,
            icon: String,
            commandTopic: String = topics.command(key),
            payload: String? = null,
            config: Boolean = false,
        ) = entity("button", key, name) {
            put("command_topic", commandTopic)
            payload?.let { put("payload_press", it) }
            if (config) put("entity_category", "config")
            put("icon", icon)
        }

        private fun text(key: String, name: String, icon: String, max: Int = MAX_TEXT, config: Boolean = false) =
            entity("text", key, name) {
                put("state_topic", topics.state(key))
                put("command_topic", topics.command(key))
                put("max", max)
                if (config) put("entity_category", "config")
                put("icon", icon)
            }

        private fun select(key: String, name: String, icon: String, options: List<String>) = entity("select", key, name) {
            put("state_topic", topics.state(key))
            put("command_topic", topics.command(key))
            putJsonArray("options") { options.forEach { add(JsonPrimitive(it)) } }
            put("entity_category", "config")
            put("icon", icon)
        }

        /** A time without a touch in seconds; 0 = never. */
        private fun seconds(key: String, name: String, icon: String) = entity("number", key, name) {
            put("state_topic", topics.state(key))
            put("command_topic", topics.command(key))
            put("min", 0)
            put("max", Config.MAX_IDLE_SECONDS)
            put("step", 1)
            put("mode", "box")
            put("unit_of_measurement", "s")
            put("entity_category", "config")
            put("icon", icon)
        }

        private fun percentSlider(key: String, name: String, icon: String) = entity("number", key, name) {
            put("state_topic", topics.state(key))
            put("command_topic", topics.command(key))
            put("min", 0)
            put("max", 100)
            put("step", 1)
            put("unit_of_measurement", "%")
            put("mode", "slider")
            put("icon", icon)
        }

        private fun event(key: String, name: String, stateTopic: String, icon: String, types: List<String>) =
            entity("event", key, name) {
                put("state_topic", stateTopic)
                putJsonArray("event_types") { types.forEach { add(JsonPrimitive(it)) } }
                put("icon", icon)
            }

        fun dashboard() {
            select(Keys.MODE, "Mode", "mdi:tablet-dashboard", Mode.entries.map { it.id })
            text(Keys.DASHBOARD_URL, "Dashboard URL", "mdi:link-variant", config = true)
            button(Keys.RELOAD_DASHBOARD, "Reload dashboard", "mdi:reload")
        }

        /** notify.send_message to this entity is spoken on the panel. */
        fun announcements() = entity("notify", Keys.ANNOUNCE, "Announce") {
            put("command_topic", topics.announce)
            put("icon", "mdi:bullhorn")
        }

        fun pageSwitching() {
            // A view of the dashboard, e.g. /lovelace/door: setting it shows that view on the panel.
            text(Keys.DASHBOARD_VIEW, "Dashboard view", "mdi:view-dashboard-edit")
            sensor(Keys.PAGE, "Page shown", icon = "mdi:tablet-dashboard")
            // Puts a page in front, e.g. the dashboard when the doorbell rings.
            for ((page, name, icon) in listOf(
                Triple(ShowPage.Dashboard, "Show dashboard", "mdi:view-dashboard"),
                Triple(ShowPage.Apps, "Show apps", "mdi:apps"),
                Triple(ShowPage.Clock, "Show clock", "mdi:clock-outline"),
                Triple(ShowPage.Back, "Show previous", "mdi:undo-variant"),
            )) {
                button("${Keys.SHOW}_${page.id}", name, icon, commandTopic = topics.command(Keys.SHOW), payload = page.id)
            }
        }

        fun background() {
            text(Keys.BACKGROUND, "Background", "mdi:image", config = true)
            button(Keys.RELOAD_BACKGROUND, "Reload background", "mdi:image-refresh", config = true)
        }

        /** The launcher's own pattern lock. */
        fun lock() = entity("lock", Keys.LOCK, "Lock") {
            put("state_topic", topics.state(Keys.LOCK))
            put("command_topic", topics.command(Keys.LOCK))
            put("payload_lock", "LOCK")
            put("payload_unlock", "UNLOCK")
            put("state_locked", "LOCKED")
            put("state_unlocked", "UNLOCKED")
        }

        fun nightMode() = entity("switch", Keys.NIGHT, "Night mode") {
            put("state_topic", topics.state(Keys.NIGHT))
            put("command_topic", topics.command(Keys.NIGHT))
            put("icon", "mdi:weather-night")
        }

        fun clockLines() {
            for (number in 1..Keys.CLOCK_LINES) {
                text(Keys.clockLine(number), "Clock line $number", "mdi:text-short", max = Config.MAX_CLOCK_LINE)
            }
        }

        /** What the launcher uses out of Home Assistant itself. */
        fun linkedEntities() {
            text(Keys.WEATHER_ENTITY, "Weather entity", "mdi:weather-partly-cloudy", config = true)
            text(Keys.PLAYER_ENTITY, "Music player entity", "mdi:speaker", config = true)
        }

        fun appearance() {
            select(Keys.CLOCK_STYLE, "Clock style", "mdi:clock-digital", ClockStyle.entries.map { it.id })
            select(Keys.CLOCK_COLOR, "Clock colour", "mdi:palette", ClockColor.entries.map { it.id })
            select(Keys.FOREST_COLOR, "Forest colour", "mdi:pine-tree", ClockColor.entries.map { it.id })
            select(Keys.COLOR_THEME, "Colour scheme", "mdi:palette-swatch", ColorTheme.entries.map { it.id })
            select(Keys.REST_DISPLAY, "Rest screen", "mdi:sleep", RestDisplay.entries.map { it.id })
        }

        /** Times without a touch: display off, dimming, rest screen. */
        fun idleTimes() {
            seconds(Keys.SCREEN_TIMEOUT, "Display timeout", "mdi:monitor-off")
            seconds(Keys.IDLE_DIM, "Dim after", "mdi:brightness-4")
            seconds(Keys.IDLE_REST, "Rest screen after", "mdi:sleep")
        }

        /** Whether the tablet is playing, and the Squeezelite app's player service if that app is installed. */
        fun music(player: Boolean) {
            binary(Keys.AUDIO_PLAYING, "Audio playing", deviceClass = "sound")
            if (player) {
                button(Keys.PLAYER_START, "Start music player", "mdi:speaker-play")
                button(Keys.PLAYER_STOP, "Stop music player", "mdi:speaker-off")
            }
        }

        /** Start listening (e.g. from a push button), and what the assistant is doing. */
        fun voiceAssistant() {
            button(Keys.ASSIST, "Start voice assistant", "mdi:microphone")
            sensor(Keys.ASSIST_STATE, "Voice assistant", icon = "mdi:account-voice")
        }

        /** The built-in telephone: what the line is doing, who is calling, and buttons to take or end a call. */
        fun telephone() {
            sensor(Keys.CALL, "Call", icon = "mdi:phone")
            sensor(Keys.CALLER, "Caller", icon = "mdi:account-voice")
            sensor(Keys.CALL_OTHER, "Second call", icon = "mdi:phone-plus")
            sensor(Keys.PHONE, "Telephone line", diagnostic = true, icon = "mdi:phone-settings")
            button(Keys.CALL_ANSWER, "Answer call", "mdi:phone", commandTopic = topics.callCommand, payload = "answer")
            button(Keys.CALL_HANG_UP, "Hang up", "mdi:phone-hangup", commandTopic = topics.callCommand, payload = "hangup")
        }

        fun intercom() {
            sensor(Keys.INTERCOM, "Intercom", icon = "mdi:phone-in-talk")
            event(Keys.INTERCOM_EVENT, "Intercom event", topics.intercomEvent, "mdi:doorbell", IntercomEvent.TYPES)
        }

        fun alarmsAndTimers() {
            sensor(Keys.NEXT_ALARM, "Next alarm", deviceClass = "timestamp", icon = "mdi:alarm")
            sensor(Keys.ALARMS_PAUSED, "Alarms paused until", deviceClass = "date", icon = "mdi:alarm-off")
            event(Keys.ALARM_EVENT, "Alarm", topics.alarmEvent, "mdi:alarm-bell", listOf("ringing", "unanswered", "snoozed", "dismissed"))
            entity("sensor", Keys.TIMERS_ACTIVE, "Active timers") {
                put("state_topic", topics.state(Keys.TIMERS_ACTIVE))
                put("json_attributes_topic", topics.timers)
                put("icon", "mdi:timer-outline")
            }
            sensor(Keys.NEXT_TIMER, "Next timer", deviceClass = "timestamp", icon = "mdi:timer-sand")
            event(
                Keys.TIMER_EVENT, "Timer", topics.timerEvent, "mdi:timer-alert-outline",
                listOf("started", "paused", "resumed", "extended", "finished", "stopped", "cancelled"),
            )
            entity("number", Keys.SLEEP_TIMER, "Sleep timer") {
                put("state_topic", topics.state(Keys.SLEEP_TIMER))
                put("command_topic", topics.command(Keys.SLEEP_TIMER))
                put("min", 0)
                put("max", SleepTimer.MAX_MINUTES)
                put("step", 1)
                put("mode", "box")
                put("unit_of_measurement", "min")
                put("icon", "mdi:power-sleep")
            }
        }

        /** Fires whenever a message is answered, dismissed, times out or has to make room for newer ones. */
        fun messageResponse() = event(
            Keys.NOTIFY_RESPONSE, "Message response", topics.notifyResponse, "mdi:message-reply-text",
            listOf("action", "dismissed", "timeout", "dropped"),
        )

        fun power() {
            sensor(Keys.BATTERY, "Battery", deviceClass = "battery", unit = "%", measurement = true)
            binary(Keys.CHARGING, "Charging", deviceClass = "battery_charging")
            sensor(Keys.POWER_SOURCE, "Power source", diagnostic = true, icon = "mdi:power-plug")
            sensor(Keys.BATTERY_TEMPERATURE, "Battery temperature", "temperature", "°C", measurement = true, diagnostic = true)
            sensor(Keys.BATTERY_HEALTH, "Battery health", diagnostic = true, icon = "mdi:battery-heart-variant")
        }

        /** The display as a light: on/off and brightness in percent. */
        fun display() = entity("light", Keys.DISPLAY, "Display") {
            val command = topics.command(Keys.DISPLAY)
            put("state_topic", topics.state(Keys.DISPLAY))
            put("command_topic", command)
            if (signed) {
                // The JSON kind of light sends its command as it is; only this kind lets a template write it.
                put("schema", "template")
                put("command_on_template", SignatureFile.light(command, on = true))
                put("command_off_template", SignatureFile.light(command, on = false))
                put("state_template", "{{ value_json.state | lower }}")
                put("brightness_template", "{{ (value_json.brightness * 2.55) | round | int }}")
            } else {
                put("schema", "json")
                put("brightness", true)
                put("brightness_scale", 100)
                putJsonArray("supported_color_modes") { add(JsonPrimitive("brightness")) }
            }
            put("icon", "mdi:tablet")
        }

        /**
         * The button that has Home Assistant send a signed message, and the sensor that shows whether the tablet's signed
         * answer fits. Both are signed whether or not the rest is: with them the key is tried before it is needed.
         * Without a key there is neither.
         */
        fun signature(present: Boolean) {
            if (!present) return
            val check = message(
                topics, device, "button", Keys.CHECK_SIGNATURE, "Check signature",
                translate(Keys.CHECK_SIGNATURE) ?: "Check signature", signed = true,
            ) {
                put("command_topic", topics.command(Keys.CHECK_SIGNATURE))
                put("entity_category", "diagnostic")
                put("icon", "mdi:shield-key")
            }
            val result = message(
                topics, device, "sensor", Keys.SIGNATURE, "Signature", translate(Keys.SIGNATURE) ?: "Signature", signed = false,
            ) {
                put("state_topic", topics.state(Keys.SIGNATURE))
                put("value_template", SignatureFile.verified(topics.state(Keys.SIGNATURE)))
                put("entity_category", "diagnostic")
                put("icon", "mdi:shield-check")
            }
            messages += listOf(check, result)
        }

        fun volumes() {
            percentSlider("volume_media", "Media volume", "mdi:volume-high")
            percentSlider("volume_alarm", "Alarm volume", "mdi:alarm-note")
            percentSlider("volume_notification", "Notification volume", "mdi:bell-ring")
        }

        fun activity() {
            sensor(Keys.LAST_TOUCH, "Last touch", deviceClass = "timestamp", icon = "mdi:gesture-tap")
            binary(Keys.ACCESSIBILITY, "Accessibility service", deviceClass = "running", diagnostic = true)
        }

        /** Sensors of the room, only where the hardware exists. */
        fun environment(caps: SensorCaps) {
            if (caps.light) sensor(Keys.ILLUMINANCE, "Illuminance", "illuminance", "lx", measurement = true)
            if (caps.proximity) binary(Keys.PROXIMITY, "Proximity", deviceClass = "occupancy")
            if (caps.motion) binary(Keys.MOTION, "Motion", deviceClass = "motion")
            if (caps.temperature) sensor(Keys.TEMPERATURE, "Temperature", "temperature", "°C", measurement = true)
            if (caps.humidity) sensor(Keys.HUMIDITY, "Humidity", "humidity", "%", measurement = true)
            if (caps.pressure) sensor(Keys.PRESSURE, "Pressure", "atmospheric_pressure", "hPa", measurement = true)
        }

        fun diagnostics() {
            sensor(Keys.WIFI_SIGNAL, "Wi-Fi signal", "signal_strength", "dBm", measurement = true, diagnostic = true)
            sensor(Keys.IP_ADDRESS, "IP address", diagnostic = true, icon = "mdi:ip-network")
            sensor(Keys.STORAGE_FREE, "Free storage", "data_size", "GB", measurement = true, diagnostic = true)
            sensor(Keys.MEMORY_FREE, "Free memory", "data_size", "MB", measurement = true, diagnostic = true)
            sensor(Keys.LAST_BOOT, "Last boot", deviceClass = "timestamp", diagnostic = true)
            sensor(Keys.VERSION, "Launcher version", diagnostic = true, icon = "mdi:tag")
            sensor(Keys.FOREGROUND_APP, "Foreground app", diagnostic = true, icon = "mdi:application")
        }
    }
}
