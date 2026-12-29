// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import io.github.oneandonlybaka.kiolauncher.data.DashboardUrl
import java.net.URI

/** What is to be seen on the panel, as Home Assistant is told. */
enum class ShownPage(val id: String) {
    Dashboard("dashboard"),
    Apps("apps"),
    Clock("clock"),

    /** Another page of the launcher: settings, alarms, all apps. */
    Other("other"),

    /** Another app is in front. */
    App("app"),
    Off("off"),
}

/** The launcher's page, and the view its dashboard has open, whether or not that is in front. */
data class ShownInside(val page: ShownPage = ShownPage.Other, val view: String = "") {
    /** The page as somebody in front of the panel sees it. */
    fun seen(displayOn: Boolean, launcherInFront: Boolean): ShownPage = when {
        !displayOn -> ShownPage.Off
        !launcherInFront -> ShownPage.App
        else -> page
    }

    companion object {
        /** Home Assistant takes no longer state. */
        private const val MAX_VIEW = 255

        /** Sign-in, and addresses that let in whoever knows them. */
        private val PRIVATE = listOf("/auth/", "/api/")
        private val STROKES = Regex("/{2,}")

        /**
         * The view that [address] stands for: its path, if it is a page of the dashboard's server.
         * Never what follows the path, and nothing of the sign-in: Home Assistant hands codes
         * around there that let somebody in.
         */
        fun view(address: String, dashboardUrl: String): String {
            if (!DashboardUrl.sameServer(address, dashboardUrl)) return ""
            val uri = runCatching { URI(address) }.getOrNull() ?: return ""
            val path = uri.rawPath.orEmpty()
            // As a lenient server would read it, `%61` as `a` and several strokes as one: the check must not be easier to pass than the server.
            val read = uri.path.orEmpty().replace(STROKES, "/") + "/"
            return if (path.length > MAX_VIEW || PRIVATE.any(read::startsWith)) "" else path
        }
    }
}
