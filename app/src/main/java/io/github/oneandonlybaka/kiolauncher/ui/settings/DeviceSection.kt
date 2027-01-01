// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.device.AppNotifications
import io.github.oneandonlybaka.kiolauncher.device.ControlTier
import io.github.oneandonlybaka.kiolauncher.device.Obtainium
import io.github.oneandonlybaka.kiolauncher.ui.about.BuildConfigVersion
import io.github.oneandonlybaka.kiolauncher.ui.home.DeviceStatus

private val MOTION_SENSITIVITIES = listOf(1, 2, 3)

/**
 * What the launcher may do on this tablet, what it tells Home Assistant about it, and about the app.
 *
 * @param sensors key and name of every entity that can be kept from Home Assistant.
 */
@Composable
internal fun DeviceSection(
    form: SettingsFormState,
    device: DeviceStatus,
    sensors: List<Pair<String, String>>,
    hasFrontCamera: Boolean,
    onRemoveDeviceOwner: () -> Unit,
    backup: @Composable () -> Unit,
) {
    SectionTitle(stringResource(R.string.device_control))
    ControlTierRows(device.tier, onRemoveDeviceOwner)
    NotificationAccess(form)
    SystemLock(device.systemLockSecure)
    BrightnessPermission(device.canSetBrightness)

    SectionTitle(stringResource(R.string.sensors))
    Hint(stringResource(R.string.sensors_hint))
    val hidden = form.hiddenEntities
    for ((key, name) in sensors) {
        SwitchRow(name, key !in hidden) { form.showEntity(key, it) }
    }

    if (hasFrontCamera) {
        SectionTitle(stringResource(R.string.motion))
        Hint(stringResource(R.string.motion_hint))
        MotionDetection(form)
    }

    backup()

    SectionTitle(stringResource(R.string.about))
    val context = LocalContext.current
    Hint(stringResource(R.string.about_hint, BuildConfigVersion.name(context)))
    val updates = Obtainium.isInstalled(context)
    if (updates) Hint(stringResource(R.string.updates_hint))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (updates) OutlinedButton(onClick = { Obtainium.open(context) }) { Text(stringResource(R.string.updates_open)) }
        OutlinedButton(onClick = { form.showLicenses = true }) { Text(stringResource(R.string.licenses)) }
    }
}

@Composable
private fun ControlTierRows(tier: ControlTier, onRemoveDeviceOwner: () -> Unit) {
    val context = LocalContext.current
    Hint(
        stringResource(
            when (tier) {
                ControlTier.DeviceOwner -> R.string.tier_device_owner
                ControlTier.Accessibility -> R.string.tier_accessibility
                ControlTier.None -> R.string.tier_none
            },
        ),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (tier == ControlTier.None) {
            OutlinedButton(onClick = {
                context.startActivity(Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS))
            }) { Text(stringResource(R.string.open_accessibility)) }
        }
        if (tier == ControlTier.DeviceOwner) {
            OutlinedButton(onClick = onRemoveDeviceOwner) { Text(stringResource(R.string.remove_device_owner)) }
        }
    }
}

@Composable
private fun NotificationAccess(form: SettingsFormState) {
    val context = LocalContext.current
    // Other apps' notifications: Android lets the launcher see them only after the user has said so.
    val access by AppNotifications.connected.collectAsStateWithLifecycle()
    SwitchRowWithHint(
        stringResource(R.string.app_notifications),
        stringResource(if (access) R.string.app_notifications_hint else R.string.app_notifications_no_access),
        form.appNotifications,
    ) { form.appNotifications = it }
    SwitchRowWithHint(
        stringResource(R.string.pause_video),
        stringResource(if (access) R.string.pause_video_hint else R.string.app_notifications_no_access),
        form.pauseVideoOnLeave,
    ) { form.pauseVideoOnLeave = it }
    if ((form.appNotifications || form.pauseVideoOnLeave) && !access) {
        OutlinedButton(onClick = {
            runCatching { context.startActivity(Intent(AndroidSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        }) { Text(stringResource(R.string.open_notification_access)) }
    }
}

@Composable
private fun SystemLock(secure: Boolean) {
    val context = LocalContext.current
    Hint(stringResource(if (secure) R.string.system_lock_secure else R.string.system_lock_open))
    if (secure) {
        OutlinedButton(onClick = {
            runCatching { context.startActivity(Intent(AndroidSettings.ACTION_SECURITY_SETTINGS)) }
        }) { Text(stringResource(R.string.system_lock_settings)) }
    }
}

@Composable
private fun BrightnessPermission(allowed: Boolean) {
    val context = LocalContext.current
    Hint(stringResource(if (allowed) R.string.brightness_allowed else R.string.brightness_not_allowed))
    if (!allowed) {
        OutlinedButton(onClick = {
            context.startActivity(
                Intent(AndroidSettings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")),
            )
        }) { Text(stringResource(R.string.allow_brightness)) }
    }
}

@Composable
private fun MotionDetection(form: SettingsFormState) {
    SwitchRow(stringResource(R.string.motion_enabled), form.motionEnabled) { form.motionEnabled = it }
    if (form.motionEnabled) {
        Choice(MOTION_SENSITIVITIES, form.motionSensitivity, { form.motionSensitivity = it }) {
            stringResource(
                when (it) {
                    1 -> R.string.motion_low
                    3 -> R.string.motion_high
                    else -> R.string.motion_medium
                },
            )
        }
    }
}
