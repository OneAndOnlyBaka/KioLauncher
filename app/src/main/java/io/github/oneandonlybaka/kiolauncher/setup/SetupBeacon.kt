// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log

/**
 * Tells the network that the setup page is on, so that Home Assistant offers the tablet by itself. It says where,
 * the tablet's id and the version of the interface, nothing else. Without it, in another network for one, somebody
 * types the address.
 */
internal class SetupBeacon(private val context: Context) {
    private var listener: NsdManager.RegistrationListener? = null

    @Synchronized
    fun start(deviceId: String, port: Int) {
        stop()
        val info = NsdServiceInfo().apply {
            serviceName = "KioLauncher $deviceId"
            serviceType = TYPE
            setPort(port)
            setAttribute("id", deviceId)
            setAttribute("api", SetupApi.VERSION.toString())
        }
        val fresh = Listener()
        runCatching { manager().registerService(info, NsdManager.PROTOCOL_DNS_SD, fresh) }
            .onSuccess { listener = fresh }
            .onFailure { Log.w(TAG, "the setup page is not announced", it) }
    }

    @Synchronized
    fun stop() {
        listener?.let { runCatching { manager().unregisterService(it) } }
        listener = null
    }

    private fun manager() = context.getSystemService(NsdManager::class.java)

    private class Listener : NsdManager.RegistrationListener {
        override fun onServiceRegistered(info: NsdServiceInfo) = Unit
        override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
        override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) = Unit
        override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) {
            Log.w(TAG, "the setup page is not announced: $error")
        }
    }

    private companion object {
        const val TYPE = "_kiolauncher._tcp"
        const val TAG = "SetupBeacon"
    }
}
