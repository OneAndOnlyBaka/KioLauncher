// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import android.content.Context
import io.github.oneandonlybaka.kiolauncher.R

/** The names of entities in the language of the tablet. */
internal interface Names {
    /** Null for an entity without a translated name. */
    fun of(key: String): String?
    fun alarm(name: String): String
    fun alarmSound(name: String): String
}

/**
 * What the entities are called in Home Assistant: the words of the tablet's language. Their ids
 * there are built from the English names in [Discovery] and stay the same in every language.
 */
internal class EntityNames(private val context: Context) : Names {
    override fun of(key: String): String? {
        NAMES[key]?.let { return context.getString(it) }
        val line = key.removePrefix(Keys.CLOCK_LINE_PREFIX).toIntOrNull()?.takeIf { key == Keys.clockLine(it) } ?: return null
        return context.getString(R.string.entity_clock_line, line)
    }

    override fun alarm(name: String): String = context.getString(R.string.entity_alarm, name)

    override fun alarmSound(name: String): String = context.getString(R.string.entity_alarm_sound, name)

    companion object {
        internal val NAMES = mapOf(
            Keys.MODE to R.string.entity_mode,
            Keys.DASHBOARD_URL to R.string.entity_dashboard_url,
            Keys.RELOAD_DASHBOARD to R.string.entity_reload_dashboard,
            Keys.ANNOUNCE to R.string.entity_announce,
            Keys.DASHBOARD_VIEW to R.string.entity_dashboard_view,
            "show_dashboard" to R.string.entity_show_dashboard,
            "show_apps" to R.string.entity_show_apps,
            "show_clock" to R.string.entity_show_clock,
            "show_back" to R.string.entity_show_back,
            Keys.PAGE to R.string.entity_page,
            Keys.BACKGROUND to R.string.entity_background,
            Keys.RELOAD_BACKGROUND to R.string.entity_reload_background,
            Keys.LOCK to R.string.entity_lock,
            Keys.CHECK_SIGNATURE to R.string.entity_check_signature,
            Keys.SIGNATURE to R.string.entity_signature,
            Keys.NIGHT to R.string.entity_night_mode,
            Keys.WEATHER_ENTITY to R.string.entity_weather_entity,
            Keys.PLAYER_ENTITY to R.string.entity_player_entity,
            Keys.CLOCK_STYLE to R.string.entity_clock_style,
            Keys.CLOCK_COLOR to R.string.entity_clock_color,
            Keys.FOREST_COLOR to R.string.entity_forest_color,
            Keys.COLOR_THEME to R.string.entity_color_theme,
            Keys.REST_DISPLAY to R.string.entity_rest_display,
            Keys.SCREEN_TIMEOUT to R.string.entity_screen_timeout,
            Keys.IDLE_DIM to R.string.entity_idle_dim,
            Keys.IDLE_REST to R.string.entity_idle_rest,
            Keys.AUDIO_PLAYING to R.string.entity_audio_playing,
            Keys.PLAYER_START to R.string.entity_player_start,
            Keys.PLAYER_STOP to R.string.entity_player_stop,
            Keys.ASSIST to R.string.entity_assist,
            Keys.ASSIST_STATE to R.string.entity_assist_state,
            Keys.CALL to R.string.entity_call,
            Keys.CALLER to R.string.entity_caller,
            Keys.CALL_OTHER to R.string.entity_call_other,
            Keys.PHONE to R.string.entity_phone,
            Keys.CALL_ANSWER to R.string.entity_call_answer,
            Keys.CALL_HANG_UP to R.string.entity_call_hang_up,
            Keys.INTERCOM to R.string.entity_intercom,
            Keys.INTERCOM_EVENT to R.string.entity_intercom_event,
            Keys.NEXT_ALARM to R.string.entity_next_alarm,
            Keys.ALARMS_PAUSED to R.string.entity_alarms_paused,
            Keys.ALARM_EVENT to R.string.entity_alarm_event,
            Keys.TIMERS_ACTIVE to R.string.entity_timers_active,
            Keys.NEXT_TIMER to R.string.entity_next_timer,
            Keys.TIMER_EVENT to R.string.entity_timer_event,
            Keys.SLEEP_TIMER to R.string.entity_sleep_timer,
            Keys.NOTIFY_RESPONSE to R.string.entity_notify_response,
            Keys.BATTERY to R.string.entity_battery,
            Keys.CHARGING to R.string.entity_charging,
            Keys.POWER_SOURCE to R.string.entity_power_source,
            Keys.BATTERY_TEMPERATURE to R.string.entity_battery_temperature,
            Keys.BATTERY_HEALTH to R.string.entity_battery_health,
            Keys.DISPLAY to R.string.entity_display,
            "volume_media" to R.string.entity_volume_media,
            "volume_alarm" to R.string.entity_volume_alarm,
            "volume_notification" to R.string.entity_volume_notification,
            Keys.LAST_TOUCH to R.string.entity_last_touch,
            Keys.ACCESSIBILITY to R.string.entity_accessibility,
            Keys.ILLUMINANCE to R.string.entity_illuminance,
            Keys.PROXIMITY to R.string.entity_proximity,
            Keys.MOTION to R.string.entity_motion,
            Keys.TEMPERATURE to R.string.entity_temperature,
            Keys.HUMIDITY to R.string.entity_humidity,
            Keys.PRESSURE to R.string.entity_pressure,
            Keys.WIFI_SIGNAL to R.string.entity_wifi_signal,
            Keys.IP_ADDRESS to R.string.entity_ip_address,
            Keys.STORAGE_FREE to R.string.entity_storage_free,
            Keys.MEMORY_FREE to R.string.entity_memory_free,
            Keys.LAST_BOOT to R.string.entity_last_boot,
            Keys.VERSION to R.string.entity_version,
            Keys.FOREGROUND_APP to R.string.entity_foreground_app,
        )
    }
}
