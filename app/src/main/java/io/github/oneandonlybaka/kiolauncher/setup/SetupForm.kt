// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import androidx.annotation.StringRes
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.assist.wake.WakeWord
import io.github.oneandonlybaka.kiolauncher.data.ClockColor
import io.github.oneandonlybaka.kiolauncher.data.ClockStyle
import io.github.oneandonlybaka.kiolauncher.data.ColorTheme
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.ConfigJson
import io.github.oneandonlybaka.kiolauncher.data.DashboardUrl
import io.github.oneandonlybaka.kiolauncher.data.Mode
import io.github.oneandonlybaka.kiolauncher.data.Plaintext
import io.github.oneandonlybaka.kiolauncher.data.RestDisplay
import io.github.oneandonlybaka.kiolauncher.media.DoorCameraAddress
import io.github.oneandonlybaka.kiolauncher.mqtt.CertPin
import io.github.oneandonlybaka.kiolauncher.sip.PhoneCert
import io.github.oneandonlybaka.kiolauncher.sip.PhoneCertificate
import io.github.oneandonlybaka.kiolauncher.mqtt.SignatureSetup
import io.github.oneandonlybaka.kiolauncher.mqtt.Topics
import io.github.oneandonlybaka.kiolauncher.sip.CallTarget
import io.github.oneandonlybaka.kiolauncher.sip.DoorStation
import io.github.oneandonlybaka.kiolauncher.ui.settings.clockColorLabel
import io.github.oneandonlybaka.kiolauncher.ui.settings.clockStyleLabel
import io.github.oneandonlybaka.kiolauncher.ui.settings.colorThemeLabel
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/** The areas of the settings, as on the tablet; each is a page with a form of its own. */
internal enum class SetupSection(val path: String, @param:StringRes val title: Int) {
    Connection("/connection", R.string.settings_connection),
    Home("/home", R.string.settings_home),
    Rest("/rest", R.string.rest_screen),
    Display("/display", R.string.settings_display),
    Lock("/lock", R.string.settings_lock),
    Sound("/sound", R.string.settings_sound),
    Phone("/phone", R.string.phone),
    Device("/device", R.string.settings_device);

    companion object {
        /** The areas the page offers: as on the tablet, the telephone only while its app is installed. */
        fun shown(phoneInstalled: Boolean): List<SetupSection> = entries.filter { it != Phone || phoneInstalled }
    }
}

/** What there is to choose from on this tablet. A setting for something it does not have is not offered. */
data class SetupOffer(
    /** Address and title. */
    val tones: List<Pair<String, String>> = emptyList(),
    /** Package and name. */
    val iconPacks: List<Pair<String, String>> = emptyList(),
    /** Key and name of every entity that can be kept from Home Assistant. */
    val sensors: List<Pair<String, String>> = emptyList(),
    val hasLight: Boolean = false,
    val hasProximity: Boolean = false,
    val hasCamera: Boolean = false,
    val hasPattern: Boolean = false,
    /** Whether the telephone app is installed. */
    val hasPhone: Boolean = false,
    /** Whether the intercom works on this tablet. */
    val hasIntercom: Boolean = false,
    /** Fingerprint of the certificate the broker shows, if it is one nobody has accepted. */
    val brokerCertificate: String? = null,
    /** The certificate over which signing in at the telephone system fails. */
    val phoneCertificate: PhoneCertificate? = null,
    val hasMicrophonePermission: Boolean = true,
    val hasCameraPermission: Boolean = true,
) {
    /** Whether something is switched on that Android does not allow yet. Only somebody at the tablet can. */
    fun lacksPermission(config: Config) =
        (config.assistEnabled || config.sipEnabled || config.intercomEnabled) && !hasMicrophonePermission || config.motionEnabled && !hasCameraPermission
}

/** A text of the launcher, or one that comes from the tablet, such as the name of a sound. */
internal data class Caption(@param:StringRes val id: Int = 0, val args: List<Any> = emptyList(), val plain: String? = null)

internal enum class FieldKind { Text, Url, Number, Time, Lines, Switch, Choice, Secret }

/** A line of a page: a heading, an explanation or something to enter. */
internal sealed interface SetupRow

internal class Heading(@param:StringRes val text: Int) : SetupRow

internal class Note(val text: Caption) : SetupRow

/** What lies between this and [FoldEnd] is folded away behind [text], unless it is [open]. */
internal class FoldStart(val text: Caption, val open: Boolean) : SetupRow

internal data object FoldEnd : SetupRow

/**
 * @param options for a [FieldKind.Choice]: each value with what it is called.
 * @param range the numbers that can be entered, for the browser to keep to.
 * @param read what the field shows; a switch that is on shows [ON], one that is off nothing.
 * @param write the settings with what was entered, or null if that cannot be taken.
 */
internal class SetupField(
    val name: String,
    val label: Caption,
    val kind: FieldKind,
    val hint: Caption? = null,
    val options: List<Pair<String, Caption>> = emptyList(),
    val range: IntRange? = null,
    val read: (Config) -> String = { "" },
    val write: (Config, String) -> Config? = { config, _ -> config },
) : SetupRow

/**
 * All settings of the launcher as the setup page offers them. The page is written from this list
 * and what comes back is read with it, so the two cannot differ. Whatever Home Assistant may set as
 * well is checked by the same rules ([ConfigJson]); the rest has its rules here.
 */
internal object SetupForm {
    const val ON = "on"
    const val MQTT_PASSWORD = "mqtt_password"
    const val HA_TOKEN = "ha_token"
    const val SIP_PASSWORD = "sip_password"
    const val DOOR_CAMERA_PASSWORD = "door_camera_password"

    /** The field for the password of the camera at the door in place [slot]. */
    fun doorCameraPassword(slot: Int) = if (slot == 1) DOOR_CAMERA_PASSWORD else "door${slot}_camera_password"

    /** What the page never sends back to the browser. */
    val SECRETS = setOf(MQTT_PASSWORD, HA_TOKEN, SIP_PASSWORD) + (1..DoorStation.MAX).map(::doorCameraPassword)
    private const val BRIGHTNESS_MIN = "auto_brightness_min"
    private const val BRIGHTNESS_MAX = "auto_brightness_max"

    private val SIP_TRANSPORTS = listOf("udp", "tcp", "tls")
    internal const val MAX_NAME = 64
    internal const val MAX_HOST = 255
    internal const val MAX_USER = 255
    private const val MAX_PASSWORD = 1024
    private const val MAX_TOKEN = 4096
    private const val MAX_LINE = 2_000
    private const val MAX_LINES = 50
    private const val CLOCK_LINES = 3
    private val PORTS = 1..65535
    private val PERCENT = 0..100
    private val SECONDS = 0..Config.MAX_IDLE_SECONDS
    private val FINGERPRINT = Regex("[0-9A-F]{2}(:[0-9A-F]{2}){31}")

    /**
     * [errors] names the fields that cannot be taken; then nothing is to be saved. [secrets] holds
     * those that were typed; an empty field keeps what is stored.
     */
    class Result(val config: Config, val secrets: Map<String, String>, val errors: Set<String>)

    /** Name of the hidden field that tells that the switch [name] was on the page. */
    fun shownMark(name: String) = "$name-shown"

    /** Puts what was [sent] for [section] into [current]. Settings of other sections are left alone. */
    fun apply(section: SetupSection, current: Config, sent: Map<String, String>, offer: SetupOffer): Result {
        val errors = LinkedHashSet<String>()
        val secrets = LinkedHashMap<String, String>()
        var config = current
        for (field in rows(section, current, offer).filterIsInstance<SetupField>()) {
            // Browsers leave out a switch that is off. One that was not on the page at all, because the tablet
            // has it only since then, keeps its value: so does the lock if the pattern was drawn meanwhile.
            val value = sent[field.name] ?: if (shownMark(field.name) in sent) "" else continue
            if (field.kind == FieldKind.Secret) {
                // Taken as typed, apart from the line ends a paste may bring along.
                val secret = value.trim('\r', '\n').let { if (field.name == HA_TOKEN) it.trim() else it }
                if (secret.length > (if (field.name == HA_TOKEN) MAX_TOKEN else MAX_PASSWORD)) errors += field.name
                else if (secret.isNotEmpty()) secrets[field.name] = secret
                continue
            }
            val allowed = field.kind != FieldKind.Choice || field.options.any { it.first == value }
            val next = if (allowed) field.write(config, value.trim()) else null
            if (next == null) errors += field.name else config = next
        }
        // Asked only where the two were on the page: a tablet without the sensor shows neither, whatever is stored.
        val limits = rows(section, current, offer).any { it is SetupField && it.name == BRIGHTNESS_MAX } && (BRIGHTNESS_MIN in sent || BRIGHTNESS_MAX in sent)
        if (limits && config.autoBrightnessMax < config.autoBrightnessMin) errors += BRIGHTNESS_MAX
        return if (errors.isEmpty()) Result(settled(current, config), secrets, errors) else Result(current, emptyMap(), errors)
    }

    /** What follows from one setting for another. */
    private fun settled(before: Config, now: Config): Config {
        // A certificate was accepted for one broker; another one has to show its own.
        val sameBroker = now.mqttTls && now.mqttHost == before.mqttHost && now.mqttPort == before.mqttPort
        return now.copy(
            mqttCertPin = if (sameBroker) now.mqttCertPin else "",
            sipCert = PhoneCert.kept(before, now),
            haUrl = DashboardUrl.homeAssistant(now.haUrl, now.dashboardUrl, before),
        )
    }

    fun rows(section: SetupSection, config: Config, offer: SetupOffer): List<SetupRow> = when (section) {
        SetupSection.Connection -> connection(config, offer)
        SetupSection.Home -> home(config, offer)
        SetupSection.Rest -> rest(config)
        SetupSection.Display -> display(offer)
        SetupSection.Lock -> lock(config, offer)
        SetupSection.Sound -> sound(config, offer)
        SetupSection.Phone -> phone(config, offer)
        SetupSection.Device -> device(offer)
    }

    private fun connection(config: Config, offer: SetupOffer): List<SetupRow> = buildList {
        add(Heading(R.string.mqtt))
        add(
            SetupField("mqtt_host", Caption(R.string.mqtt_host), FieldKind.Url, Caption(R.string.mqtt_host_hint), read = { it.mqttHost }) { c, text ->
                text.takeIf { it.length <= MAX_HOST && it.none { char -> char.isWhitespace() || char == '/' } }?.let { c.copy(mqttHost = it) }
            },
        )
        add(
            SetupField("mqtt_port", Caption(R.string.mqtt_port), FieldKind.Number, read = { it.mqttPort.toString() }) { c, text ->
                if (text.isEmpty()) c.copy(mqttPort = Config.DEFAULT_MQTT_PORT)
                else text.toIntOrNull()?.takeIf { it in PORTS }?.let { c.copy(mqttPort = it) }
            },
        )
        add(switch("mqtt_tls", R.string.mqtt_tls, read = { it.mqttTls }) { copy(mqttTls = it) })
        if (config.mqttTls) addAll(brokerCertificate(config.mqttCertPin, offer.brokerCertificate))
        add(
            SetupField("mqtt_user", Caption(R.string.mqtt_user), FieldKind.Text, read = { it.mqttUser }) { c, text ->
                text.takeIf { it.length <= MAX_USER }?.let { c.copy(mqttUser = it) }
            },
        )
        add(SetupField(MQTT_PASSWORD, Caption(R.string.mqtt_password), FieldKind.Secret))
        add(
            SetupField("device_name", Caption(R.string.device_name), FieldKind.Text, Caption(R.string.device_name_hint, listOf(config.deviceId)), read = { it.deviceName }) { c, text ->
                text.takeIf { it.length <= MAX_NAME }?.let { c.copy(deviceName = it) }
            },
        )
        val prefix = Caption(R.string.mqtt_topic_hint, listOf("kiolauncher/${config.deviceId}"))
        add(
            SetupField("mqtt_topic", Caption(R.string.mqtt_topic), FieldKind.Url, prefix, read = { it.mqttTopic }) { c, text ->
                text.takeIf(Topics::isValidPrefix)?.let { c.copy(mqttTopic = it) }
            },
        )
        add(switch("remote_config", R.string.remote_config, R.string.remote_config_hint, read = { it.remoteConfig }) { copy(remoteConfig = it) })
        add(Heading(R.string.ha_access))
        add(Note(Caption(R.string.ha_access_hint)))
        add(homeAssistant(config))
        add(SetupField(HA_TOKEN, Caption(R.string.assist_token), FieldKind.Secret, Caption(R.string.assist_token_hint)))
        add(Heading(R.string.plain_title))
        add(switch("allow_plain", R.string.allow_plain, R.string.allow_plain_hint, read = { it.allowPlain }) { copy(allowPlain = it) })
        add(Heading(R.string.signature_title))
        add(Note(Caption(R.string.signature_hint)))
        // Offered only where it cannot lock Home Assistant out: after it has signed once. The key itself is below the form.
        if (SignatureSetup.mayRequire(config)) {
            add(switch("signed_only", R.string.signed_only, R.string.signed_only_hint, read = { it.signedOnly }) { copy(signedOnly = SignatureSetup.required(this, it)) })
        } else {
            add(Note(Caption(R.string.signed_only_locked)))
        }
        if (!config.signedOnly) add(Note(Caption(R.string.signed_only_off)))
    }

    /** The address the token goes to, with a word on what an empty one means or what is wrong with this one. */
    private fun homeAssistant(config: Config): SetupField {
        val dashboard = DashboardUrl.origin(config.dashboardUrl)
        val hint = when {
            Plaintext.isPlain(config.haUrl) -> Caption(if (config.allowPlain) R.string.assist_url_plain else R.string.plain_address_refused)
            config.haUrl.isEmpty() && dashboard.isNotEmpty() -> Caption(R.string.assist_url_confirm, listOf(dashboard))
            else -> Caption(R.string.assist_url_hint)
        }
        return address("ha_url", R.string.assist_url, hint, { it.haUrl }) { copy(haUrl = it) }
    }

    /** Why the page at [url] is not loaded, or the usual [hint]. */
    private fun plainOr(config: Config, url: String, hint: Int) =
        Caption(if (!config.allowPlain && Plaintext.isPlain(url)) R.string.plain_address_refused else hint)

    /**
     * To accept the certificate the broker shows, or to forget the accepted one. What is sent back is
     * the fingerprint that was on the page, so nobody accepts one they have not seen.
     */
    private fun brokerCertificate(accepted: String, offered: String?): List<SetupRow> = buildList {
        if (offered != null && offered != accepted) {
            add(Note(Caption(if (accepted.isEmpty()) R.string.mqtt_cert_unknown else R.string.mqtt_cert_changed, listOf(offered))))
            val choices = listOf("" to Caption(plain = "–"), offered to Caption(R.string.mqtt_cert_trust))
            add(
                SetupField("mqtt_cert", Caption(R.string.mqtt_cert_trust), FieldKind.Choice, options = choices) { c, text ->
                    if (text.isEmpty()) c else text.takeIf(FINGERPRINT::matches)?.let { c.copy(mqttCertPin = it) }
                },
            )
        } else if (accepted.isNotEmpty()) {
            add(Note(Caption(R.string.mqtt_cert_trusted, listOf(CertPin.short(accepted)))))
            add(switch("mqtt_cert_forget", R.string.mqtt_cert_forget, read = { false }) { if (it) copy(mqttCertPin = "") else this })
        }
    }

    private fun home(config: Config, offer: SetupOffer): List<SetupRow> = listOf(
        choice("mode", R.string.mode, listOf(Mode.Desk.id to Caption(R.string.mode_desk), Mode.Wall.id to Caption(R.string.mode_wall))) { it.mode.id },
        address("dashboard_url", R.string.dashboard_url, plainOr(config, config.dashboardUrl, R.string.dashboard_url_hint), { it.dashboardUrl }) { copy(dashboardUrl = it) },
        choice("color_theme", R.string.look, ColorTheme.entries.map { it.id to Caption(colorThemeLabel(it)) }) { it.colorTheme.id },
        text("accent_color", R.string.accent_color, R.string.accent_color_hint) { it.accentColor },
        choice(
            "icon_pack",
            R.string.icon_pack,
            withCurrent(listOf("" to Caption(R.string.icon_pack_none)) + offer.iconPacks.map { it.first to Caption(plain = it.second) }, config.iconPack, Caption(plain = config.iconPack)),
        ) { it.iconPack },
        Heading(R.string.background),
        text("background", R.string.background_value, R.string.background_hint) { it.background },
        number("background_dim", R.string.background_dim) { it.backgroundDim },
        number("background_blur", R.string.background_blur, range = 0..Config.MAX_BLUR) { it.backgroundBlur },
        Heading(R.string.status_bar),
        flag("hide_status_bar", R.string.status_bar_hide, R.string.status_bar_hint) { it.hideStatusBar },
        flag("show_battery", R.string.status_show_battery) { it.showBattery },
    )

    private fun rest(config: Config): List<SetupRow> = buildList {
        val displays = listOf(RestDisplay.Clock.id to Caption(R.string.rest_clock), RestDisplay.Dashboard.id to Caption(R.string.rest_dashboard))
        add(choice("rest_display", R.string.rest_screen, displays) { it.restDisplay.id })
        add(address("rest_dashboard_url", R.string.rest_dashboard_url, plainOr(config, config.restDashboardUrl, R.string.rest_dashboard_hint), { it.restDashboardUrl }) { copy(restDashboardUrl = it) })
        add(choice("clock_style", R.string.setup_web_clock, CLOCKS) { it.clockStyle.id })
        add(choice("clock_color", R.string.setup_web_clock_color, COLORS) { it.clockColor.id })
        add(choice("forest_color", R.string.forest_color, COLORS) { it.forestColor.id })
        add(number("photo_seconds", R.string.photo_seconds, R.string.photo_web_hint, Config.PHOTO_SECONDS) { it.photoSeconds })
        add(flag("photo_captions", R.string.photo_captions, R.string.photo_captions_hint) { it.photoCaptions })
        add(number("idle_seconds", R.string.idle_seconds, R.string.idle_seconds_hint, SECONDS) { it.idleSeconds })
        add(Note(Caption(R.string.clock_lines_hint)))
        listOf(R.string.clock_line_1, R.string.clock_line_2, R.string.clock_line_3).forEachIndexed { index, label -> add(clockLine(index, label)) }
        add(flag("clock_show_title", R.string.clock_show_title, R.string.clock_show_title_hint) { it.clockShowTitle })
        add(text("weather_entity", R.string.weather_entity, R.string.weather_entity_hint) { it.weatherEntity })
    }

    private fun clockLine(index: Int, label: Int) =
        SetupField("clock_line_${index + 1}", Caption(label), FieldKind.Text, read = { it.clockLines.getOrElse(index) { "" } }) { c, text ->
            val lines = List(CLOCK_LINES) { if (it == index) text else c.clockLines.getOrElse(it) { "" } }.dropLastWhile { it.isEmpty() }
            c.with("clock_lines", array(lines))
        }

    private fun display(offer: SetupOffer): List<SetupRow> = buildList {
        add(Heading(R.string.dimming))
        if (offer.hasLight) {
            add(flag("auto_brightness", R.string.auto_brightness, R.string.auto_brightness_hint) { it.autoBrightness })
            add(number(BRIGHTNESS_MIN, R.string.auto_brightness_min) { it.autoBrightnessMin })
            add(number(BRIGHTNESS_MAX, R.string.auto_brightness_max) { it.autoBrightnessMax })
        }
        if (offer.hasProximity) add(flag("proximity_wake", R.string.proximity_wake) { it.proximityWake })
        if (offer.hasCamera) add(flag("motion_wake", R.string.motion_wake) { it.motionWake })
        add(number("idle_dim_seconds", R.string.idle_dim_seconds, range = SECONDS) { it.idleDimSeconds })
        add(number("idle_dim_brightness", R.string.idle_dim_brightness) { it.idleDimBrightness })
        add(
            SetupField(
                "screen_timeout_seconds",
                Caption(R.string.screen_timeout_seconds),
                FieldKind.Number,
                Caption(R.string.screen_timeout_hint),
                read = { it.screenTimeoutSeconds?.toString().orEmpty() },
            ) { c, text ->
                if (text.isEmpty()) c.with("screen_timeout_seconds", JsonNull)
                else text.toIntOrNull()?.let { c.with("screen_timeout_seconds", JsonPrimitive(it)) }
            },
        )
        add(flag("night_schedule", R.string.night_schedule) { it.nightSchedule })
        add(text("night_start", R.string.night_start, kind = FieldKind.Time) { it.nightStart })
        add(text("night_end", R.string.night_end, kind = FieldKind.Time) { it.nightEnd })
        add(number("night_brightness", R.string.night_brightness) { it.nightBrightness })
        add(Note(Caption(R.string.night_clock)))
        val same = listOf(SAME to Caption(R.string.night_same))
        add(choice("night_clock_style", R.string.setup_web_clock, same + CLOCKS) { it.nightClockStyle?.id ?: SAME })
        add(choice("night_clock_color", R.string.setup_web_clock_color, same + COLORS) { it.nightClockColor?.id ?: SAME })
    }

    private fun lock(config: Config, offer: SetupOffer): List<SetupRow> = buildList {
        add(Heading(R.string.pattern_lock))
        add(Note(Caption(R.string.pattern_lock_hint)))
        // The pattern itself is drawn at the tablet; without one there is nothing to switch on.
        if (offer.hasPattern) add(switch("lock_enabled", R.string.pattern_lock_use, read = { it.lockEnabled }) { copy(lockEnabled = it) })
        else add(Note(Caption(R.string.pattern_lock_none)))
        add(Note(Caption(R.string.setup_web_pattern)))
        add(flag("home_after_lock", R.string.home_after_lock, R.string.home_after_lock_hint) { it.homeAfterLock })
        add(Heading(R.string.lock_allowed))
        add(flag("timers_on_lock", R.string.timers_on_lock) { it.timersOnLock })
        add(flag("assist_when_locked", R.string.assist_when_locked) { it.assistWhenLocked })
        if (offer.hasPhone || config.intercomEnabled) add(switch("sip_answer_locked", R.string.phone_answer_locked, read = { it.sipAnswerLocked }) { copy(sipAnswerLocked = it) })
        add(switch("lock_remote_unlock", R.string.lock_remote_unlock, R.string.lock_remote_unlock_hint, { it.lockRemoteUnlock }) { copy(lockRemoteUnlock = it) })
    }

    private fun sound(config: Config, offer: SetupOffer): List<SetupRow> = listOf(
        Heading(R.string.assist),
        Note(Caption(R.string.assist_hint)),
        flag("assist_enabled", R.string.assist_enable) { it.assistEnabled },
        flag("assist_wake_word", R.string.assist_wake_word) { it.assistWakeWord },
        SetupField(
            "assist_wake_word_model",
            Caption(R.string.setup_web_wake_word),
            FieldKind.Choice,
            Caption(if (config.assistWakeWordModel.onDevice) R.string.assist_wake_word_hint else R.string.assist_wake_word_remote_hint),
            WakeWord.entries.map { word -> word.id to (word.phrase?.let { Caption(plain = it) } ?: Caption(R.string.assist_wake_word_remote)) },
            // Not by the rules for Home Assistant, which may not have the room streamed to itself.
            read = { it.assistWakeWordModel.id },
        ) { c, id -> WakeWord.entries.firstOrNull { it.id == id }?.let { c.copy(assistWakeWordModel = it) } },
        flag("assist_echo_cancel", R.string.assist_echo_cancel, R.string.assist_echo_cancel_hint) { it.assistEchoCancel },
        Heading(R.string.intercom),
        Note(Caption(R.string.intercom_hint)),
        if (offer.hasIntercom || config.intercomEnabled) {
            switch("intercom_enabled", R.string.intercom_enabled, R.string.intercom_needs_signature, { it.intercomEnabled }) { copy(intercomEnabled = it) }
        } else Note(Caption(R.string.intercom_unavailable)),
        Heading(R.string.player),
        flag("player_autostart", R.string.player_autostart) { it.playerAutostart },
        text("player_entity", R.string.assist_player_entity, R.string.assist_player_entity_hint) { it.playerEntity },
        Heading(R.string.timers),
        SetupField(
            "timer_tone",
            Caption(R.string.timer_tone),
            FieldKind.Choice,
            options = withCurrent(listOf("" to Caption(R.string.tone_default)) + offer.tones.map { it.first to Caption(plain = it.second) }, config.timerTone, Caption(R.string.tone_file)),
            // Not by the rules for Home Assistant: whatever is on offer here is a sound of the tablet, wherever it lies.
            read = { it.timerTone },
        ) { c, text -> c.copy(timerTone = text) },
    )

    /** As for the broker: accepted by the fingerprint that was on the page. */
    private fun phoneCertificate(accepted: String, shown: PhoneCertificate?): List<SetupRow> = buildList {
        val fingerprint = shown?.let { PhoneCert.fingerprint(it.encoded) }.orEmpty()
        if (shown != null) add(Note(Caption(PhoneCert.explanation(shown, accepted), listOf(fingerprint))))
        if (shown != null && PhoneCert.acceptable(shown, accepted)) {
            val choices = listOf("" to Caption(plain = "–"), fingerprint to Caption(R.string.mqtt_cert_trust))
            add(
                SetupField("sip_cert", Caption(R.string.mqtt_cert_trust), FieldKind.Choice, options = choices) { c, text ->
                    if (text.isEmpty()) c else c.copy(sipCert = shown.encoded)
                },
            )
        } else if (accepted.isNotEmpty()) {
            add(Note(Caption(R.string.phone_cert_trusted, listOf(CertPin.short(PhoneCert.fingerprint(accepted))))))
            add(switch("sip_cert_forget", R.string.mqtt_cert_forget, read = { false }) { if (it) copy(sipCert = "") else this })
        }
    }

    private fun phone(config: Config, offer: SetupOffer): List<SetupRow> = listOf(
        Heading(R.string.phone),
        switch("sip_enabled", R.string.phone_enabled, read = { it.sipEnabled }) { copy(sipEnabled = it) },
        SetupField("sip_server", Caption(R.string.phone_server), FieldKind.Url, Caption(R.string.phone_server_hint), read = { it.sipServer }) { c, text ->
            text.takeIf { it.length <= MAX_HOST && it.none { char -> char.isWhitespace() || char == '/' || char == '@' } }?.let { c.copy(sipServer = it) }
        },
        SetupField("sip_user", Caption(R.string.mqtt_user), FieldKind.Text, read = { it.sipUser }) { c, text ->
            text.takeIf { it.length <= MAX_NAME && it.none { char -> char.isWhitespace() || char == '@' || char == ':' } }?.let { c.copy(sipUser = it) }
        },
        SetupField(SIP_PASSWORD, Caption(R.string.mqtt_password), FieldKind.Secret),
        SetupField(
            "sip_transport",
            Caption(R.string.setup_web_transport),
            FieldKind.Choice,
            options = SIP_TRANSPORTS.map { it to Caption(plain = it.uppercase()) },
            read = { it.sipTransport },
        ) { c, text -> c.copy(sipTransport = text) },
        *(if (config.sipTransport == "tls") phoneCertificate(config.sipCert, PhoneCert.relevant(offer.phoneCertificate, config.sipServer, config.sipCert)) else emptyList()).toTypedArray(),
        *doors(config).toTypedArray(),
        lines("sip_targets", R.string.phone_targets, R.string.phone_targets_hint, { it.sipTargets }) { entered ->
            // No more and no longer than Home Assistant may send and a backup brings back.
            entered.takeIf { it.size <= ConfigJson.MAX_CALL_TARGETS && it.all { line -> line.length <= ConfigJson.MAX_CALL_TARGET_LENGTH } && CallTarget.parse(it).size == it.size }
                ?.let { copy(sipTargets = it) }
        },
        switch("sip_remote_calls", R.string.phone_remote_calls, R.string.phone_remote_calls_hint, { it.sipRemoteCalls }) { copy(sipRemoteCalls = it) },
    )

    /** Six doors at length would bury what comes after them: beside the first one, only those that are used are unfolded. */
    private fun doors(config: Config): List<SetupRow> = buildList {
        for (slot in 1..DoorStation.MAX) {
            if (slot > 1) add(FoldStart(Caption(R.string.phone_door_title, listOf(slot)), open = !config.door(slot).isEmpty))
            addAll(door(slot))
            if (slot > 1) add(FoldEnd)
        }
    }

    private fun door(slot: Int): List<SetupRow> {
        val phone = if (slot == 1) "sip_door_" else "door${slot}_"
        val camera = if (slot == 1) "door_camera" else "door${slot}_camera"
        fun field(name: String, label: Int, kind: FieldKind, hint: Int?, read: (DoorStation) -> String, write: DoorStation.(String) -> DoorStation?) =
            SetupField(name, Caption(label), kind, hint?.let { Caption(it) }, read = { read(it.door(slot)) }) { c, text -> c.door(slot).write(text)?.let(c::withDoor) }
        return listOf(
            field("${phone}name", R.string.phone_door_name, FieldKind.Text, null, { it.name }) { text -> copy(name = text).takeIf { DoorStation.nameValid(text) } },
            field("${phone}number", R.string.phone_door_number, FieldKind.Text, R.string.phone_door_number_hint, { it.number }) { text ->
                copy(number = text).takeIf { DoorStation.numberValid(text) }
            },
            field("${phone}call", R.string.phone_door_call, FieldKind.Text, R.string.phone_door_call_hint, { it.call }) { text ->
                copy(call = text).takeIf { DoorStation.numberValid(text) }
            },
            lines("${phone}buttons", R.string.phone_door_buttons, R.string.phone_door_buttons_hint, { it.door(slot).buttons }) { entered ->
                entered.takeIf(DoorStation::buttonsValid)?.let { withDoor(door(slot).copy(buttons = it)) }
            },
            field(camera, R.string.door_camera, FieldKind.Url, R.string.door_camera_hint, { it.camera }) { text ->
                copy(camera = text).takeIf { DoorCameraAddress.isValid(text) }
            },
            field("${camera}_user", R.string.mqtt_user, FieldKind.Text, null, { it.cameraUser }) { text ->
                copy(cameraUser = text).takeIf { text.length <= DoorCameraAddress.MAX_NAME }
            },
            SetupField(doorCameraPassword(slot), Caption(R.string.mqtt_password), FieldKind.Secret),
        )
    }

    private fun device(offer: SetupOffer): List<SetupRow> = buildList {
        add(flag("app_notifications", R.string.app_notifications, R.string.app_notifications_hint) { it.appNotifications })
        add(flag("pause_video_on_leave", R.string.pause_video, R.string.pause_video_hint) { it.pauseVideoOnLeave })
        if (offer.hasCamera) {
            add(Heading(R.string.motion))
            add(Note(Caption(R.string.motion_hint)))
            add(flag("motion_enabled", R.string.motion_enabled) { it.motionEnabled })
            val levels = listOf("1" to R.string.motion_low, "2" to R.string.motion_medium, "3" to R.string.motion_high).map { it.first to Caption(it.second) }
            add(
                SetupField("motion_sensitivity", Caption(R.string.setup_web_sensitivity), FieldKind.Choice, options = levels, read = { it.motionSensitivity.toString() }) { c, text ->
                    text.toIntOrNull()?.let { c.with("motion_sensitivity", JsonPrimitive(it)) }
                },
            )
        }
        add(Heading(R.string.sensors))
        add(Note(Caption(R.string.sensors_hint)))
        for ((key, name) in offer.sensors) {
            add(
                SetupField("entity_$key", Caption(plain = name), FieldKind.Switch, read = { if (key in it.hiddenEntities) "" else ON }) { c, text ->
                    c.copy(hiddenEntities = if (text == ON) c.hiddenEntities - key else c.hiddenEntities + key)
                },
            )
        }
    }

    private const val SAME = "same"
    private val CLOCKS = ClockStyle.entries.map { it.id to Caption(clockStyleLabel(it)) }
    private val COLORS = ClockColor.entries.map { it.id to Caption(clockColorLabel(it)) }

    /** [options] and, if it is none of them, what is set now: an own sound, or an icon pack that was removed. */
    private fun withCurrent(options: List<Pair<String, Caption>>, current: String, name: Caption) =
        if (options.any { it.first == current }) options else options + (current to name)

    // The kinds of fields. Those without a rule of their own go by the key Home Assistant uses.

    private fun text(name: String, label: Int, hint: Int? = null, kind: FieldKind = FieldKind.Text, read: (Config) -> String) =
        SetupField(name, Caption(label), kind, hint?.let(::Caption), read = read) { c, text -> c.with(name, JsonPrimitive(text)) }

    private fun choice(name: String, label: Int, options: List<Pair<String, Caption>>, read: (Config) -> String) =
        SetupField(name, Caption(label), FieldKind.Choice, options = options, read = read) { c, text -> c.with(name, JsonPrimitive(text)) }

    private fun number(name: String, label: Int, hint: Int? = null, range: IntRange = PERCENT, read: (Config) -> Int) =
        SetupField(name, Caption(label), FieldKind.Number, hint?.let(::Caption), range = range, read = { read(it).toString() }) { c, text ->
            text.toIntOrNull()?.let { c.with(name, JsonPrimitive(it)) }
        }

    private fun flag(name: String, label: Int, hint: Int? = null, read: (Config) -> Boolean) =
        SetupField(name, Caption(label), FieldKind.Switch, hint?.let(::Caption), read = { if (read(it)) ON else "" }) { c, text ->
            c.with(name, JsonPrimitive(text == ON))
        }

    private fun switch(name: String, label: Int, hint: Int? = null, read: (Config) -> Boolean, write: Config.(Boolean) -> Config) =
        SetupField(name, Caption(label), FieldKind.Switch, hint?.let(::Caption), read = { if (read(it)) ON else "" }) { c, text -> c.write(text == ON) }

    /** An address on any server; over MQTT only those already known are allowed. */
    private fun address(name: String, label: Int, hint: Caption, read: (Config) -> String, write: Config.(String) -> Config) =
        SetupField(name, Caption(label), FieldKind.Url, hint, read = read) { c, text -> DashboardUrl.normalize(text)?.let { c.write(it) } }

    private fun lines(name: String, label: Int, hint: Int, read: (Config) -> List<String>, write: Config.(List<String>) -> Config?) =
        SetupField(name, Caption(label), FieldKind.Lines, Caption(hint), read = { read(it).joinToString("\n") }) { c, text ->
            text.lines().map { it.trim() }.filter { it.isNotEmpty() }
                .takeIf { lines -> lines.size <= MAX_LINES && lines.all { it.length <= MAX_LINE } }?.let { c.write(it) }
        }

    private fun array(texts: List<String>) = JsonArray(texts.map(::JsonPrimitive))

    /** This with [key] set to [value] by the rules for Home Assistant; null if they do not allow it. */
    private fun Config.with(key: String, value: JsonElement): Config? =
        ConfigJson.one(this, key, value)
}
