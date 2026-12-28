// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.data.ClockColor
import io.github.oneandonlybaka.kiolauncher.data.ClockStyle
import io.github.oneandonlybaka.kiolauncher.mqtt.SensorCaps

/** Brightness: by the light in the room, when nobody is there, and at night. */
@Composable
internal fun DisplaySection(form: SettingsFormState, caps: SensorCaps, hasFrontCamera: Boolean) {
    SectionTitle(stringResource(R.string.dimming))
    Hint(stringResource(R.string.dimming_hint))
    if (caps.light) AutoBrightness(form)
    if (caps.proximity) SwitchRow(stringResource(R.string.proximity_wake), form.proximityWake) { form.proximityWake = it }
    if (hasFrontCamera && form.motionEnabled) {
        SwitchRow(stringResource(R.string.motion_wake), form.motionWake) { form.motionWake = it }
    }
    IdleDimming(form)
    SwitchRow(stringResource(R.string.night_schedule), form.nightSchedule) { form.nightSchedule = it }
    NightTimes(form)
    Hint(stringResource(R.string.night_clock))
    NightClock(form)
}

@Composable
private fun AutoBrightness(form: SettingsFormState) {
    SwitchRow(stringResource(R.string.auto_brightness), form.autoBrightness) { form.autoBrightness = it }
    if (form.autoBrightness) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ShortField(
                form.autoBrightnessMin,
                { form.autoBrightnessMin = it },
                form.autoBrightnessMinNumber == null,
                R.string.auto_brightness_min,
                Modifier.weight(1f),
            )
            ShortField(
                form.autoBrightnessMax,
                { form.autoBrightnessMax = it },
                form.autoBrightnessMaxNumber == null,
                R.string.auto_brightness_max,
                Modifier.weight(1f),
            )
        }
        Hint(stringResource(R.string.auto_brightness_hint))
        if (kioApp().bridge.lux == null) Hint(stringResource(R.string.auto_brightness_no_light))
    }
}

@Composable
private fun IdleDimming(form: SettingsFormState) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ShortField(
            form.idleDimSeconds,
            { form.idleDimSeconds = it },
            form.idleDimSecondsNumber == null,
            R.string.idle_dim_seconds,
            Modifier.weight(1f),
        )
        ShortField(
            form.idleDimBrightness,
            { form.idleDimBrightness = it },
            form.idleDimBrightnessNumber == null,
            R.string.idle_dim_brightness,
            Modifier.weight(1f),
        )
    }
    ShortField(
        form.screenTimeoutSeconds,
        { form.screenTimeoutSeconds = it },
        !form.screenTimeoutValid,
        R.string.screen_timeout_seconds,
        Modifier.fillMaxWidth(),
    )
    Hint(stringResource(R.string.screen_timeout_hint))
}

@Composable
private fun NightTimes(form: SettingsFormState) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val each = Modifier.weight(1f)
        ShortField(form.nightStart, { form.nightStart = it }, form.nightStartTime == null, R.string.night_start, each, ShortInput.Time)
        ShortField(form.nightEnd, { form.nightEnd = it }, form.nightEndTime == null, R.string.night_end, each, ShortInput.Time)
        ShortField(
            form.nightBrightness,
            { form.nightBrightness = it },
            form.nightBrightnessNumber == null,
            R.string.night_brightness,
            each,
        )
    }
}

/** The clock at night; null stands for the same one as by day. */
@Composable
private fun NightClock(form: SettingsFormState) {
    Choice(listOf<ClockStyle?>(null) + ClockStyle.entries, form.nightClockStyle, { form.nightClockStyle = it }, rows = 2) {
        stringResource(it?.let(::clockStyleLabel) ?: R.string.night_same)
    }
    Choice(listOf<ClockColor?>(null) + ClockColor.entries, form.nightClockColor, { form.nightClockColor = it }) {
        stringResource(it?.let(::clockColorLabel) ?: R.string.night_same)
    }
}
