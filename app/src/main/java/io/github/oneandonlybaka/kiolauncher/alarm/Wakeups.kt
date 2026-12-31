// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import io.github.oneandonlybaka.kiolauncher.KioApp
import io.github.oneandonlybaka.kiolauncher.MainActivity

/**
 * Wakes the launcher at a given time. Each slot holds one pending wake-up; setting it again replaces the
 * previous one. An interface, so that alarms and timers are tested without a tablet.
 */
fun interface Wakeups {
    /** [asAlarmClock] announces the time to the system as the next alarm (status bar icon, most reliable). */
    fun set(slot: Int, atMillis: Long?, asAlarmClock: Boolean)

    companion object {
        const val SLOT_ALARM = 1
        const val SLOT_TIMER = 2
        const val SLOT_SLEEP = 3
    }
}

/** Asks Android's alarm service, which wakes the tablet also from deep sleep. */
class AndroidWakeups(context: Context) : Wakeups {
    private val context = context.applicationContext
    private val manager = context.getSystemService(AlarmManager::class.java)

    override fun set(slot: Int, atMillis: Long?, asAlarmClock: Boolean) {
        val fire = PendingIntent.getBroadcast(
            context, slot, Intent(context, RingReceiver::class.java).setAction("io.github.oneandonlybaka.kiolauncher.RING_$slot"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        manager.cancel(fire)
        atMillis ?: return
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
        runCatching {
            when {
                !exact -> manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, fire)
                asAlarmClock -> {
                    val show = PendingIntent.getActivity(
                        context, slot, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
                    )
                    manager.setAlarmClock(AlarmManager.AlarmClockInfo(atMillis, show), fire)
                }
                else -> manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, fire)
            }
        }
    }
}

/** Called by Android when an alarm or timer is due; the centres work out what exactly. */
class RingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as KioApp
        app.alarms.check()
        app.timers.check()
        app.sleepTimer.check()
    }
}
