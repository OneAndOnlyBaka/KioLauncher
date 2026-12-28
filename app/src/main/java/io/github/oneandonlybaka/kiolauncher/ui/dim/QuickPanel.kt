// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.dim

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.ui.ValueSlider
import io.github.oneandonlybaka.kiolauncher.device.Shade
import kotlin.math.roundToInt

/** The dark layer for brightness below what the panel can do. It takes no touches. */
@Composable
fun ShadeLayer(brightness: Int) {
    val alpha = Shade.alpha(brightness)
    if (alpha > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = alpha)))
}

/**
 * A strip along the top edge; dragging down from it opens the quick panel with the brightness
 * slider, the night mode switch, with [onReloadDashboard] a button that starts the dashboard over,
 * and [playback]. That comes last: it appears a moment later and must not move what is above it.
 * Place it in a full-size [Box].
 */
@Composable
fun BoxScope.QuickPanel(
    brightness: Int,
    canSetBrightness: Boolean,
    night: Boolean,
    onBrightness: (Int) -> Unit,
    onNight: (Boolean) -> Unit,
    onReloadDashboard: (() -> Unit)?,
    playback: @Composable () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    if (!open) {
        PullEdge(onPulled = { open = true }, modifier = Modifier.align(Alignment.TopCenter))
        return
    }
    BackHandler { open = false }
    Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null) { open = false })
    Column(
        Modifier
            .align(Alignment.TopCenter)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(top = 12.dp)
            .widthIn(max = 640.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(interactionSource = null, indication = null) {}
            .padding(horizontal = 28.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BrightnessRow(brightness, canSetBrightness, onBrightness)
        if (!canSetBrightness) {
            Text(stringResource(R.string.quick_brightness_denied), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                stringResource(R.string.quick_night),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = night, onCheckedChange = onNight)
        }
        if (onReloadDashboard != null) {
            OutlinedButton(
                onClick = {
                    open = false
                    onReloadDashboard()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.quick_reload_dashboard), style = MaterialTheme.typography.titleMedium) }
        }
        playback()
    }
}

/** The strip along the top edge that the panel is pulled down from. */
@Composable
private fun PullEdge(onPulled: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .height(EDGE_HEIGHT.dp)
            .pointerInput(Unit) {
                var pulled = 0f
                detectVerticalDragGestures(onDragStart = { pulled = 0f }) { _, amount ->
                    pulled += amount
                    if (pulled > OPEN_AFTER_DP.dp.toPx()) onPulled()
                }
            },
    )
}

@Composable
private fun BrightnessRow(brightness: Int, enabled: Boolean, onBrightness: (Int) -> Unit) {
    // While the finger is on the slider it shows the finger's value, not the display's slower answer.
    var dragged by remember { mutableFloatStateOf(NOT_DRAGGED) }
    val shown = if (dragged >= 0f) dragged.roundToInt() else brightness
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.quick_brightness), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        ValueSlider(
            value = shown.toFloat(),
            range = 0f..100f,
            onChange = {
                dragged = it
                onBrightness(it.roundToInt())
            },
            onFinished = { dragged = NOT_DRAGGED },
            enabled = enabled,
            modifier = Modifier.weight(1f),
        )
        Text("$shown %", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Height of the strip the panel is pulled from, and how far a finger has to pull, both in dp. */
private const val EDGE_HEIGHT = 28
private const val OPEN_AFTER_DP = 24

/** The slider's own value while no finger is on it. */
private const val NOT_DRAGGED = -1f
