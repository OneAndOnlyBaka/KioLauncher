// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sensors

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.ConnectivityManager
import android.net.wifi.WifiInfo
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import androidx.core.content.ContextCompat
import io.github.oneandonlybaka.kiolauncher.mqtt.Keys
import io.github.oneandonlybaka.kiolauncher.mqtt.SensorCaps
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/**
 * Reads the values a wall or desk panel can usefully report (power, display, environment,
 * diagnostics) and hands them to [sink] as entity key and state string.
 * Deliberately not reported: location, motion/orientation, telephony, app usage.
 */
class SensorPublisher(
    context: Context,
    private val scope: CoroutineScope,
    private val sink: (key: String, value: String) -> Unit,
) {
    private val context = context.applicationContext
    private val sensorManager = this.context.getSystemService(SensorManager::class.java)

    private val light = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)
    private val proximity = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)
    private val temperature = sensorManager.getDefaultSensor(Sensor.TYPE_AMBIENT_TEMPERATURE)
    private val humidity = sensorManager.getDefaultSensor(Sensor.TYPE_RELATIVE_HUMIDITY)
    private val pressure = sensorManager.getDefaultSensor(Sensor.TYPE_PRESSURE)

    val caps = SensorCaps(
        light = light != null,
        proximity = proximity != null,
        temperature = temperature != null,
        humidity = humidity != null,
        pressure = pressure != null,
    )

    private val broadcasts = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_BATTERY_CHANGED) onBattery(intent)
        }
    }

    private val luxSmoother = LuxSmoother()

    /** The light in the room in lux, smoothed; null until the sensor has reported light (or if there is none). */
    val lux: Float? get() = luxSmoother.value(SystemClock.elapsedRealtime())

    private val sensorListener = object : SensorEventListener {
        private var lastLux = -1f
        private var lastLuxAt = 0L
        private val lastSlowAt = HashMap<Int, Long>()

        override fun onSensorChanged(event: SensorEvent) {
            val now = SystemClock.elapsedRealtime()
            val value = event.values[0]
            when (event.sensor.type) {
                Sensor.TYPE_LIGHT -> {
                    luxSmoother.report(value, now)
                    // Report noticeable changes only, and at most every few seconds.
                    val changed = lastLux < 0 || abs(value - lastLux) > maxOf(2f, lastLux * 0.1f)
                    if (changed && now - lastLuxAt >= LIGHT_MIN_INTERVAL_MS) {
                        lastLux = value
                        lastLuxAt = now
                        sink(Keys.ILLUMINANCE, value.toInt().toString())
                    }
                }

                Sensor.TYPE_PROXIMITY ->
                    sink(Keys.PROXIMITY, if (value < event.sensor.maximumRange) "ON" else "OFF")

                else -> {
                    val key = when (event.sensor.type) {
                        Sensor.TYPE_AMBIENT_TEMPERATURE -> Keys.TEMPERATURE
                        Sensor.TYPE_RELATIVE_HUMIDITY -> Keys.HUMIDITY
                        else -> Keys.PRESSURE
                    }
                    if (now - (lastSlowAt[event.sensor.type] ?: 0L) >= SLOW_MIN_INTERVAL_MS) {
                        lastSlowAt[event.sensor.type] = now
                        sink(key, oneDecimal(value.toDouble()))
                    }
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
    }

    fun start() {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        // Only Android itself can send this broadcast. Registered as not exported, Android up to 12 would
        // withhold the value that is waiting at registration and deliver only later changes.
        ContextCompat.registerReceiver(context, broadcasts, filter, ContextCompat.RECEIVER_EXPORTED)

        sink(Keys.VERSION, context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty())
        val boot = Instant.now().minusMillis(SystemClock.elapsedRealtime()).truncatedTo(ChronoUnit.SECONDS)
        sink(Keys.LAST_BOOT, boot.toString())

        for (sensor in listOfNotNull(light, proximity, temperature, humidity, pressure)) {
            sensorManager.registerListener(sensorListener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        }

        scope.launch {
            while (isActive) {
                runCatching { publishDiagnostics() }
                delay(DIAGNOSTICS_INTERVAL_MS)
            }
        }
    }

    private fun onBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level >= 0 && scale > 0) sink(Keys.BATTERY, (level * 100 / scale).toString())

        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        sink(Keys.CHARGING, if (charging) "ON" else "OFF")

        sink(
            Keys.POWER_SOURCE,
            when (intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
                BatteryManager.BATTERY_PLUGGED_AC -> "ac"
                BatteryManager.BATTERY_PLUGGED_USB -> "usb"
                BatteryManager.BATTERY_PLUGGED_WIRELESS -> "wireless"
                BatteryManager.BATTERY_PLUGGED_DOCK -> "dock"
                else -> "battery"
            },
        )

        val tenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        if (tenths != Int.MIN_VALUE) sink(Keys.BATTERY_TEMPERATURE, oneDecimal(tenths / 10.0))

        sink(
            Keys.BATTERY_HEALTH,
            when (intent.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
                BatteryManager.BATTERY_HEALTH_GOOD -> "good"
                BatteryManager.BATTERY_HEALTH_OVERHEAT -> "overheat"
                BatteryManager.BATTERY_HEALTH_DEAD -> "dead"
                BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "over_voltage"
                BatteryManager.BATTERY_HEALTH_COLD -> "cold"
                BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "failure"
                else -> "unknown"
            },
        )
    }

    private fun publishDiagnostics() {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val network = connectivity.activeNetwork
        val wifi = connectivity.getNetworkCapabilities(network)?.transportInfo as? WifiInfo
        // The network name is not reported: Android only reveals it to apps with location access.
        if (wifi != null && wifi.rssi in -126..0) sink(Keys.WIFI_SIGNAL, wifi.rssi.toString())
        connectivity.getLinkProperties(network)?.linkAddresses
            ?.firstOrNull { it.address is Inet4Address }?.address?.hostAddress
            ?.let { sink(Keys.IP_ADDRESS, it) }

        val stat = StatFs(Environment.getDataDirectory().path)
        sink(Keys.STORAGE_FREE, oneDecimal(stat.availableBytes / 1e9))

        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        sink(Keys.MEMORY_FREE, (memory.availMem / (1024 * 1024)).toString())
    }

    private fun oneDecimal(value: Double) = String.format(Locale.ROOT, "%.1f", value)

    private companion object {
        const val LIGHT_MIN_INTERVAL_MS = 5_000L
        const val SLOW_MIN_INTERVAL_MS = 60_000L
        const val DIAGNOSTICS_INTERVAL_MS = 60_000L
    }
}
