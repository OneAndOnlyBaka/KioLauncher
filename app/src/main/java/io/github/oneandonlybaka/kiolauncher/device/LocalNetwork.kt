// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.device

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * From Android 17 on an app reaches addresses in the home network only with a permission the user
 * grants. Without it the broker, the dashboard and the setup page are cut off without any error
 * that says so: connections simply time out.
 */
object LocalNetwork {
    const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

    /** The first Android version that knows the permission (Android 17). */
    private const val SINCE_SDK = 37

    /** True if the permission exists on this Android and has not been granted yet. */
    fun missing(context: Context): Boolean =
        Build.VERSION.SDK_INT >= SINCE_SDK && context.checkSelfPermission(PERMISSION) != PackageManager.PERMISSION_GRANTED
}
