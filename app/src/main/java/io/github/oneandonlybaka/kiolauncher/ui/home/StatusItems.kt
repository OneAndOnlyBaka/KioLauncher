// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.home

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.os.BatteryManager
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import io.github.oneandonlybaka.kiolauncher.R

/** What Android's status bar would show, as far as it matters on a panel. */
data class PanelStatus(val battery: Int?, val charging: Boolean, val online: Boolean) {
    /** Running on battery and nearly empty: worth showing even if the battery is otherwise hidden. */
    val batteryLow: Boolean get() = battery != null && !charging && battery <= LOW_BATTERY

    companion object {
        const val LOW_BATTERY = 15

        fun battery(level: Int, scale: Int, status: Int): Pair<Int?, Boolean> {
            val percent = if (level >= 0 && scale > 0) level * 100 / scale else null
            return percent to (status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)
        }
    }
}

@Composable
fun rememberPanelStatus(): PanelStatus {
    val context = LocalContext.current.applicationContext
    var battery by remember { mutableStateOf<Pair<Int?, Boolean>>(null to true) }
    var online by remember { mutableStateOf(true) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                battery = PanelStatus.battery(
                    intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
                    intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100),
                    intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1),
                )
            }
        }
        // Only Android itself can send this broadcast. Registered as not exported, Android up to 12 would
        // withhold the value that is waiting at registration and deliver only later changes.
        ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_EXPORTED)
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        online = connectivity.activeNetwork != null
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                online = true
            }

            override fun onLost(network: Network) {
                online = connectivity.activeNetwork != null
            }
        }
        connectivity.registerDefaultNetworkCallback(callback)
        onDispose {
            context.unregisterReceiver(receiver)
            connectivity.unregisterNetworkCallback(callback)
        }
    }
    return PanelStatus(battery.first, battery.second, online)
}

/** What is wrong, in words, for the rest screen: nothing while all is well. */
@Composable
fun statusWarnings(status: PanelStatus): List<String> = listOfNotNull(
    stringResource(R.string.status_offline).takeIf { !status.online },
    status.battery?.takeIf { status.batteryLow }?.let { stringResource(R.string.status_battery, it) },
)

/**
 * The launcher's own, sparse status: no network and a nearly empty battery always, the battery
 * level otherwise only if asked for.
 */
@Composable
fun StatusItems(status: PanelStatus, showBattery: Boolean) {
    if (!status.online) {
        Text(stringResource(R.string.status_offline), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
    }
    val level = status.battery
    if (level != null && (showBattery || status.batteryLow)) {
        Text(
            stringResource(if (status.charging) R.string.status_battery_charging else R.string.status_battery, level),
            style = MaterialTheme.typography.titleMedium,
            color = if (status.batteryLow) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
        )
    }
}
