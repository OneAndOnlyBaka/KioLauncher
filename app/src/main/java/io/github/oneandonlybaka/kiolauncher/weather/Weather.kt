// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.weather

import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.assist.HaException
import io.github.oneandonlybaka.kiolauncher.assist.HaTemplate
import io.github.oneandonlybaka.kiolauncher.data.HomeAccess
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.data.Settings
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

/** The weather right now, as a weather entity of Home Assistant tells it. */
data class WeatherNow(val condition: String, val temperature: Double?, val unit: String) {
    /** "7 °C", "7,5 °C"; null if Home Assistant gave no temperature. */
    fun temperatureText(locale: Locale = Locale.getDefault()): String? {
        val value = temperature?.takeIf { it.isFinite() } ?: return null
        // Western figures everywhere, as on the clocks; only the decimal comma follows the language.
        val comma = DecimalFormatSymbols.getInstance(locale).decimalSeparator.let { it == ',' || it == '\u066B' }
        // Just below zero rounds to "-0.0", which is no temperature anybody reads.
        val plain = String.format(Locale.ROOT, "%.1f", value).removeSuffix("0").trimEnd('.').let { if (it == "-0") "0" else it }
        val number = if (comma) plain.replace('.', ',') else plain
        return if (unit.isBlank()) "$number°" else "$number $unit"
    }
}

/**
 * Weather for the big clock, from a weather entity in Home Assistant. Asked only while the clock
 * is showing; Home Assistant then tells of every change by itself.
 */
class Weather(
    private val settings: Settings,
    private val secrets: Secrets,
    private val wanted: Flow<Boolean>,
    private val scope: CoroutineScope,
) {
    private val _now = MutableStateFlow<WeatherNow?>(null)
    val now: StateFlow<WeatherNow?> = _now

    private data class Source(val entity: String, val home: HomeAccess)

    fun start() {
        scope.launch(Dispatchers.IO) {
            val source = combine(settings.config, secrets.haToken, wanted) { config, token, wanted ->
                val entity = config.weatherEntity.trim()
                if (!wanted || !isEntity(entity) || token.isBlank()) null
                else Source(entity, HomeAccess.of(config, token))
            }.distinctUntilChanged()
            source.collectLatest { from ->
                _now.value = null
                if (from == null) return@collectLatest
                while (isActive) {
                    try {
                        watch(from)
                    } catch (e: HaException) {
                        // Not reachable or not allowed: the clock simply shows no weather.
                    }
                    _now.value = null
                    delay(RETRY_MS)
                }
            }
        }
    }

    private suspend fun watch(source: Source) {
        val e = source.entity
        val template = "{{ [states('$e'), state_attr('$e', 'temperature'), state_attr('$e', 'temperature_unit')] | to_json }}"
        HaTemplate.watch(source.home, template) { _now.value = parse(it) }
    }

    companion object {
        private const val RETRY_MS = 30_000L
        private val ENTITY = Regex("weather\\.[a-z0-9_]{1,80}")

        fun isEntity(id: String) = ENTITY.matches(id)

        /** Condition, temperature and unit from what Home Assistant rendered; null while the entity has nothing to say. */
        fun parse(result: JsonElement): WeatherNow? {
            val (condition, temperature, unit) = HaTemplate.texts(result, size = 3) ?: return null
            if (condition.isEmpty() || condition == "unavailable" || condition == "unknown") return null
            return WeatherNow(condition, temperature.toDoubleOrNull(), unit)
        }

        /** The words for one of Home Assistant's weather conditions; null for one this launcher does not know. */
        fun conditionText(condition: String): Int? = when (condition) {
            "clear-night" -> R.string.weather_clear_night
            "cloudy" -> R.string.weather_cloudy
            "exceptional" -> R.string.weather_exceptional
            "fog" -> R.string.weather_fog
            "hail" -> R.string.weather_hail
            "lightning" -> R.string.weather_lightning
            "lightning-rainy" -> R.string.weather_lightning_rainy
            "partlycloudy" -> R.string.weather_partlycloudy
            "pouring" -> R.string.weather_pouring
            "rainy" -> R.string.weather_rainy
            "snowy" -> R.string.weather_snowy
            "snowy-rainy" -> R.string.weather_snowy_rainy
            "sunny" -> R.string.weather_sunny
            "windy", "windy-variant" -> R.string.weather_windy
            else -> null
        }
    }
}
