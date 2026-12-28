// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.player

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.net.Uri

/**
 * The Squeezelite app from F-Droid turns the tablet into a player for Music Assistant (or Lyrion
 * Music Server). The launcher does not contain a player of its own; it only starts and stops that
 * app's player service through the commands the app offers for this purpose.
 * Player name and server are set in the Squeezelite app itself.
 */
object Squeezelite {
    const val PACKAGE = "org.lyrion.squeezelite"
    private const val RECEIVER = "$PACKAGE.CommandReceiver"
    private const val SERVICE = "$PACKAGE.PlayerService"
    private const val ACTION_START = "$PACKAGE.START"
    private const val ACTION_STOP = "$PACKAGE.STOP"

    fun isInstalled(context: Context): Boolean =
        runCatching { context.packageManager.getPackageInfo(PACKAGE, 0) }.isSuccess

    /**
     * Whether Squeezelite may show its notification. Up to at least version 0.10.1 its player only
     * becomes a foreground service when it may; without that Android ends it after a short while.
     */
    fun notificationsAllowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.packageManager.checkPermission(Manifest.permission.POST_NOTIFICATIONS, PACKAGE) == PackageManager.PERMISSION_GRANTED

    /**
     * Starts the player service directly. Android only lets an app start a foreground service while
     * it is entitled to (in front, drawing over other apps, accessibility service, device owner);
     * the launcher is, whereas Squeezelite woken by a broadcast in the background is not and would crash.
     * The broadcast is only the fallback.
     */
    fun start(context: Context): Boolean {
        // Without its notification the player never becomes a foreground service: it would play
        // for some twenty seconds and then be killed by Android. Better not to start it at all.
        if (!isInstalled(context) || !notificationsAllowed(context)) return false
        val direct = runCatching {
            context.startForegroundService(Intent().setComponent(ComponentName(PACKAGE, SERVICE)))
        }.getOrNull() != null
        return direct || send(context, ACTION_START)
    }

    fun stop(context: Context) = send(context, ACTION_STOP)

    private fun send(context: Context, action: String): Boolean {
        if (!isInstalled(context)) return false
        return runCatching {
            context.sendBroadcast(Intent(action).setComponent(ComponentName(PACKAGE, RECEIVER)))
        }.isSuccess
    }

    /** Opens the app itself, e.g. to set the player name. */
    fun open(context: Context): Boolean = runCatching {
        context.startActivity(context.packageManager.getLaunchIntentForPackage(PACKAGE)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess

    /** Opens the app's page in F-Droid (or another installed store), else in the browser. */
    fun openStore(context: Context) {
        for (link in listOf("market://details?id=$PACKAGE", "https://f-droid.org/packages/$PACKAGE/")) {
            val done = runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
            if (done) return
        }
    }
}
