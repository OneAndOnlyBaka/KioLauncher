// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.device

import android.app.admin.DeviceAdminReceiver

/**
 * Makes the launcher eligible as device owner (set once via `adb shell dpm set-device-owner`).
 * As device owner it can switch the display off cleanly and, later, pin the lock screen.
 */
class KioAdminReceiver : DeviceAdminReceiver()
