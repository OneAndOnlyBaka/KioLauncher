// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import android.content.Context
import android.text.format.DateFormat
import io.github.oneandonlybaka.kiolauncher.R
import java.text.DateFormatSymbols
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * How times and dates are written on the panel: by Android's setting for 12 or 24 hours and by
 * the language of the system. Figures are always the Western ones: the clocks that draw their
 * digits themselves know no others, and the rest of the panel should not differ from them.
 */
object TimeFormat {
    private const val HALF_DAY = 12

    /** Android's "use 24-hour format", or what the language is used to where that is not set. */
    @Volatile
    var is24 = true
        private set

    /**
     * The language dates and weekdays are written in: the system's, where the launcher has its
     * texts in that language; otherwise the language of the texts shown instead (English), with
     * the system's country, so that the order of day and month stays what the country is used to.
     */
    @Volatile
    var locale: Locale = Locale.getDefault()
        private set

    fun refresh(context: Context) {
        is24 = DateFormat.is24HourFormat(context)
        val system = context.resources.configuration.locales[0]
        val texts = context.getString(R.string.ui_language)
        locale = if (system.language == Locale.forLanguageTag(texts).language) {
            system
        } else {
            Locale.Builder().setLanguage(texts).setRegion(system.country).build()
        }
    }

    private fun twelve(hour: Int) = if (hour % HALF_DAY == 0) HALF_DAY else hour % HALF_DAY

    /** "19:58", or "7:58" where the day has twice twelve hours. */
    fun digits(hour: Int, minute: Int): String =
        if (is24) "%02d:%02d".format(Locale.ROOT, hour, minute) else "%d:%02d".format(Locale.ROOT, twelve(hour), minute)

    /** "AM" or "PM" in the system's language; empty with 24 hours. */
    fun suffix(hour: Int): String =
        if (is24) "" else DateFormatSymbols.getInstance(locale).amPmStrings.getOrNull(if (hour < HALF_DAY) 0 else 1).orEmpty()

    /** "19:58" or "7:58 PM". */
    fun text(hour: Int, minute: Int): String = suffix(hour).let { if (it.isEmpty()) digits(hour, minute) else digits(hour, minute) + " " + it }

    /**
     * A date written the way the system's language orders it. [skeleton] names the parts wanted,
     * e.g. `ddMMyyyy` or `EEEdMMM`; [fallback] is a pattern for the case that this fails.
     */
    fun date(skeleton: String, fallback: String): DateTimeFormatter {
        val locale = locale
        return runCatching { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale) }
            .getOrElse { DateTimeFormatter.ofPattern(fallback, locale) }
    }
}
