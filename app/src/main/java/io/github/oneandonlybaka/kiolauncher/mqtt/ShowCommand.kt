// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import io.github.oneandonlybaka.kiolauncher.data.textOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import java.net.URI

/** What Home Assistant can put in front on the panel. */
enum class ShowPage(val id: String) {
    Dashboard("dashboard"),
    Apps("apps"),
    Clock("clock"),

    /** Whatever was showing before the last page was put in front. */
    Back("back"),
}

/**
 * "Show this now", sent by Home Assistant: either just the page (`dashboard`, `apps`, `clock`)
 * or JSON such as `{"page":"dashboard","path":"/lovelace/door"}` to open one view of the dashboard.
 */
data class ShowCommand(val page: ShowPage, val path: String? = null) {
    companion object {
        private const val MAX_PATH = 500

        fun parse(payload: String): ShowCommand? {
            val text = payload.trim()
            if (!text.startsWith("{")) return page(text)?.let { ShowCommand(it) }
            val json = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
            // A template writes null where it has nothing to say; anything else that is no text is a mistake, not the dashboard.
            val page = when (val value = json["page"]) {
                null, JsonNull -> ShowPage.Dashboard
                else -> page(value.textOrNull() ?: return null) ?: return null
            }
            val path = when (val value = json["path"]) {
                null, JsonNull -> null
                else -> (value.textOrNull() ?: return null).trim().takeIf { it.isNotEmpty() }?.let { if (validPath(it)) it else return null }
            }
            if (path != null && page != ShowPage.Dashboard) return null
            return ShowCommand(page, path)
        }

        /** The value of the "Dashboard view" text entity: a path, or nothing for the configured dashboard. */
        fun view(value: String): ShowCommand? {
            val path = value.trim()
            return when {
                path.isEmpty() -> ShowCommand(ShowPage.Dashboard)
                validPath(path) -> ShowCommand(ShowPage.Dashboard, path)
                else -> null
            }
        }

        private fun page(id: String) = ShowPage.entries.firstOrNull { it.id == id.trim().lowercase() }

        /** Only a path on the dashboard's own server: no other host can be slipped in. */
        private fun validPath(path: String) =
            path.length <= MAX_PATH && path.startsWith("/") && !path.startsWith("//") &&
                path.none { it == '\\' || it.isWhitespace() || it.isISOControl() }

        /** The address to load: the configured dashboard, or [path] on the same server. */
        fun url(dashboardUrl: String, path: String?): String {
            if (path == null || dashboardUrl.isEmpty()) return dashboardUrl
            val base = runCatching { URI(dashboardUrl) }.getOrNull() ?: return dashboardUrl
            if (base.scheme == null || base.rawAuthority == null) return dashboardUrl
            return "${base.scheme}://${base.rawAuthority}$path"
        }
    }
}
