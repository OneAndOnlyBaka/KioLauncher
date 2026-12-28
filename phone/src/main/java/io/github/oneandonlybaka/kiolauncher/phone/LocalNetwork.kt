// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.phone

/** The permission without which, from Android 17 on, nothing in the home network can be reached. */
internal object LocalNetwork {
    const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

    /** The first Android version that knows the permission. */
    const val SINCE_SDK = 37
}
