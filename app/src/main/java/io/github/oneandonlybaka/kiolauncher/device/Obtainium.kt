// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.device

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Obtainium installs apps from their release pages and tells of updates. The launcher asks nobody for updates itself;
 * it only opens its own page there.
 */
object Obtainium {
    /** From its release page, and from F-Droid. */
    private val PACKAGES = listOf("dev.imranr.obtainium", "dev.imranr.obtainium.fdroid")

    private fun installed(context: Context): String? =
        PACKAGES.firstOrNull { runCatching { context.packageManager.getPackageInfo(it, 0) }.isSuccess }

    fun isInstalled(context: Context): Boolean = installed(context) != null

    /** Opens the launcher's page in Obtainium. Where the launcher has not been added to it, Obtainium says so. */
    fun open(context: Context): Boolean {
        val target = installed(context) ?: return false
        val page = Uri.parse("obtainium://open?id=${context.packageName}")
        return runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, page).setPackage(target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
    }
}
