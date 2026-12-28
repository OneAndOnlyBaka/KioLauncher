// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui

import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/** A slider that shows [value] and nothing else: a drag only moves it once the caller took the new value over. */
@Composable
fun ValueSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onFinished: (() -> Unit)? = null,
) {
    val state = remember(range) { SliderState(value, trackRange = range) }
    state.value = value
    Slider(state = state, onValueChange = onChange, modifier = modifier, enabled = enabled, onValueChangeFinished = onFinished)
}
