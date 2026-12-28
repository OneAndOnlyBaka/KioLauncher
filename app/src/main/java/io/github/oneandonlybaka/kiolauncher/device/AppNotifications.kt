// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.device

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.app.Notification
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * How many notifications each other app has waiting. Only the number is kept: who wrote and what
 * never leaves Android's own notification, so nothing private shows on a locked panel.
 */
object AppNotifications {
    /** Package name to number of waiting notifications; apps without any are not in it. */
    val counts = MutableStateFlow<Map<String, Int>>(emptyMap())

    /** Whether Android has given the launcher access to notifications. */
    val connected = MutableStateFlow(false)

    /** One notification as far as counting needs it. */
    data class Seen(val packageName: String, val ongoing: Boolean, val summary: Boolean)

    /**
     * Counts per app. Running things (music, a foreground service) are no news and are left out,
     * and so is the launcher itself. The heading of a group stands for its members; it only counts
     * where an app shows nothing but the heading.
     */
    fun tally(seen: List<Seen>, own: String): Map<String, Int> =
        seen.filter { !it.ongoing && it.packageName != own }
            .groupBy { it.packageName }
            .mapValues { (_, list) -> list.count { !it.summary }.coerceAtLeast(1) }

    /** "FluffyChat 2 · ntfy 1" for the apps in [labels] (package name to label, in their order), or null. */
    fun line(counts: Map<String, Int>, labels: List<Pair<String, String>>): String? =
        labels.mapNotNull { (name, label) -> counts[name]?.takeIf { it > 0 }?.let { "$label $it" } }
            .takeIf { it.isNotEmpty() }
            ?.joinToString(" · ")
}

/** Told by Android about every notification once the user has allowed it in the system settings. */
class KioNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        AppNotifications.connected.value = true
        refresh()
    }

    override fun onListenerDisconnected() {
        AppNotifications.connected.value = false
        AppNotifications.counts.value = emptyMap()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) = refresh()

    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refresh()

    private fun refresh() {
        // Asked anew each time: cheaper to get right than keeping a list in step with Android's.
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        AppNotifications.counts.value = AppNotifications.tally(
            active.map {
                AppNotifications.Seen(
                    it.packageName,
                    ongoing = it.isOngoing,
                    summary = it.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0,
                )
            },
            packageName,
        )
    }
}
