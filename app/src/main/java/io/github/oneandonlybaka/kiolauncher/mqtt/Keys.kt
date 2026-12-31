// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

/** Entity keys; each is the last segment of the entity's state and command topic. */
object Keys {
    const val MODE = "mode"
    const val DASHBOARD_URL = "dashboard_url"
    const val RELOAD_DASHBOARD = "reload_dashboard"
    const val BACKGROUND = "background"
    const val SHOW = "show"
    const val ANNOUNCE = "announce"
    const val DASHBOARD_VIEW = "dashboard_view"
    const val RELOAD_BACKGROUND = "reload_background"

    /** Which page is in front; see [ShownPage]. */
    const val PAGE = "page"
    const val BATTERY = "battery"
    const val CHARGING = "charging"
    const val POWER_SOURCE = "power_source"
    const val BATTERY_TEMPERATURE = "battery_temperature"
    const val BATTERY_HEALTH = "battery_health"
    const val DISPLAY = "display"
    /** The button that sends a signed message to try the key, and the sensor that shows the tablet's signed answer. */
    const val CHECK_SIGNATURE = "check_signature"
    const val SIGNATURE = "signature"
    const val NOTIFY_RESPONSE = "notify_response"
    const val LOCK = "lock"
    const val NIGHT = "night_mode"
    const val LAST_TOUCH = "last_touch"
    const val ACCESSIBILITY = "accessibility"

    /** Which entities of Home Assistant are this tablet's music player and the weather below the clock. */
    const val PLAYER_ENTITY = "player_entity"
    const val WEATHER_ENTITY = "weather_entity"

    /** Free lines below the big clock, 1..[CLOCK_LINES]. */
    const val CLOCK_LINES = 3
    const val CLOCK_LINE_PREFIX = "clock_line_"
    fun clockLine(number: Int) = CLOCK_LINE_PREFIX + number
    const val CLOCK_STYLE = "clock_style"
    const val CLOCK_COLOR = "clock_color"
    const val FOREST_COLOR = "forest_color"
    const val SCREEN_TIMEOUT = "screen_timeout"
    const val IDLE_DIM = "idle_dim"
    const val IDLE_REST = "idle_rest"
    const val COLOR_THEME = "color_theme"
    const val REST_DISPLAY = "rest_display"
    const val FOREGROUND_APP = "foreground_app"
    const val PLAYER_START = "player_start"
    const val PLAYER_STOP = "player_stop"
    const val AUDIO_PLAYING = "audio_playing"
    const val ASSIST = "assist"
    const val ASSIST_STATE = "assist_state"
    const val CALL = "call"
    const val CALLER = "caller"
    const val CALL_OTHER = "call_other"
    const val PHONE = "phone"
    const val CALL_ANSWER = "call_answer"
    const val CALL_HANG_UP = "call_hang_up"

    /** What the intercom does: idle, ringing, dialing or active. */
    const val INTERCOM = "intercom"
    const val INTERCOM_EVENT = "intercom_event"
    const val NEXT_ALARM = "next_alarm"
    const val ALARMS_PAUSED = "alarms_paused_until"
    const val ALARM_EVENT = "alarm_event"
    const val TIMERS_ACTIVE = "timers_active"
    const val NEXT_TIMER = "next_timer"
    const val TIMER_EVENT = "timer_event"

    /** Minutes until everything that plays is stopped; 0 for never. */
    const val SLEEP_TIMER = "sleep_timer"

    /** Key of the switch that enables one alarm. */
    const val ALARM_PREFIX = "alarm_"
    fun alarm(id: String) = ALARM_PREFIX + id

    /** Key of the choice what one alarm wakes with. Does not begin like the switch: an id may be any word. */
    const val WAKE_SOUND_PREFIX = "wake_sound_"
    fun wakeSound(id: String) = WAKE_SOUND_PREFIX + id
    const val WIFI_SIGNAL = "wifi_signal"
    const val IP_ADDRESS = "ip_address"
    const val STORAGE_FREE = "storage_free"
    const val MEMORY_FREE = "memory_free"
    const val LAST_BOOT = "last_boot"
    const val VERSION = "version"
    const val ILLUMINANCE = "illuminance"
    const val PROXIMITY = "proximity"
    const val MOTION = "motion"
    const val TEMPERATURE = "temperature"
    const val HUMIDITY = "humidity"
    const val PRESSURE = "pressure"

    /** What an automation may open a door or switch an alarm system on: Home Assistant can make sure these come from the tablet. */
    val SIGNED_STATES = setOf(LOCK, MOTION, CALL, CALLER, CALL_OTHER, INTERCOM)
}
