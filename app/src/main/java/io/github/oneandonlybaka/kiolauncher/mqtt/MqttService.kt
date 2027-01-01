// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.Manifest
import android.content.pm.ServiceInfo
import android.os.IBinder
import io.github.oneandonlybaka.kiolauncher.MainActivity
import io.github.oneandonlybaka.kiolauncher.R

/**
 * Keeps the process alive in the background so the connection to Home Assistant stays up
 * while another app is in front or the display is off. The connection itself lives in [HaBridge].
 */
class MqttService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.service_channel), NotificationManager.IMPORTANCE_MIN),
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_link)
            .setContentTitle(getString(R.string.service_notification))
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        // Listening for the wake word has to go on while another app is in front or the display is off;
        // Android only allows that to a foreground service that declares the microphone.
        val microphone = intent?.getBooleanExtra(EXTRA_MICROPHONE, false) == true &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val withMicrophone = microphone && runCatching {
            startForeground(
                NOTIFICATION_ID, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        }.isSuccess
        // The same goes for the camera, which the optional motion detection watches.
        val withCamera = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
            intent?.getBooleanExtra(EXTRA_MICROPHONE, false) == true
        val base = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        val microphoneType = if (withMicrophone) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        val full = withCamera && runCatching {
            startForeground(NOTIFICATION_ID, notification, base or microphoneType or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA)
        }.isSuccess
        if (!full && !withMicrophone) startForeground(NOTIFICATION_ID, notification, base)
        return START_STICKY
    }

    companion object {
        private const val CHANNEL = "connection"
        private const val NOTIFICATION_ID = 1

        private const val EXTRA_MICROPHONE = "microphone"

        /** [microphone]: also hold microphone and camera in the background, as far as permitted; only possible when started from the visible launcher. */
        fun start(context: Context, microphone: Boolean = false) {
            context.startForegroundService(
                Intent(context, MqttService::class.java).putExtra(EXTRA_MICROPHONE, microphone),
            )
        }
    }
}

/**
 * Starts the connection after the tablet has booted, before the launcher is opened, and after an update. Android ends the
 * launcher for an update and, without the accessibility service, would start it again only when somebody presses Home.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action in STARTS) MqttService.start(context)
    }

    private companion object {
        val STARTS = setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)
    }
}
