// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.data.DashboardUrl
import io.github.oneandonlybaka.kiolauncher.ui.home.ScreenBackground

/**
 * The embedded Home Assistant dashboard.
 *
 * Horizontal swipes belong to the dashboard itself (sliders, its sidebar), so the page is not
 * swipeable as a whole. A handle on the right edge, where the tile page lies, switches pages.
 */
@Composable
fun DashboardPage(
    controller: DashboardController,
    url: String,
    onShowApps: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(ScreenBackground)
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        val error = controller.error
        when {
            url.isEmpty() -> Message(
                text = stringResource(R.string.dashboard_not_set),
                button = stringResource(R.string.settings),
                onClick = onOpenSettings,
            )

            controller.refused -> Message(
                text = stringResource(R.string.dashboard_plain, url),
                button = stringResource(R.string.settings),
                onClick = onOpenSettings,
            )

            error != null -> Message(
                text = controller.certificateProblem?.let { stringResource(it.text, DashboardUrl.origin(url)) }
                    ?: stringResource(R.string.dashboard_unreachable, url, error),
                button = stringResource(R.string.retry),
                onClick = controller::reload,
            )

            else -> DashboardView(controller, Modifier.fillMaxSize())
        }

        EdgeHandle(
            description = stringResource(R.string.show_apps),
            onActivate = onShowApps,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}

/** The controller's web view, moved to where this is placed. */
@Composable
fun DashboardView(controller: DashboardController, modifier: Modifier = Modifier) {
    // Keyed: the controller hands out a new view after the page's renderer has died.
    val view = controller.webView
    key(view) {
        AndroidView(factory = { view.also { it.detachFromParent() } }, modifier = modifier)
    }
}

@Composable
private fun Message(text: String, button: String, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(48.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onClick) { Text(button, style = MaterialTheme.typography.titleMedium) }
    }
}

/** Tap it, or drag it towards the middle of the screen, to switch to the tile page. */
@Composable
private fun EdgeHandle(description: String, onActivate: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxHeight(0.4f)
            .width(28.dp)
            .semantics { contentDescription = description }
            .clickable(role = Role.Button, onClick = onActivate)
            .pointerInput(Unit) {
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = { if (total < -SWITCH_AFTER_DP.dp.toPx()) onActivate() },
                ) { _, delta -> total += delta }
            },
        contentAlignment = Alignment.CenterEnd,
    ) {
        Box(
            Modifier
                .padding(horizontal = 6.dp)
                .width(6.dp)
                .height(72.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color.White.copy(alpha = 0.45f)),
        )
    }
}

/** How far the handle has to be dragged towards the middle before the page switches. */
private const val SWITCH_AFTER_DP = 24
