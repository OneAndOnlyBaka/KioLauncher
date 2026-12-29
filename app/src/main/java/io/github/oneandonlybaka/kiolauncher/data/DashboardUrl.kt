// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.data

import java.net.URI

/** Addresses of the dashboard and of Home Assistant: making them loadable, and who may change them. */
object DashboardUrl {
    private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")

    /**
     * Turns user input into a loadable URL. Adds "http://" if the scheme is missing.
     * Returns "" for blank input and null if the input is not a usable http(s) URL.
     */
    fun normalize(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return ""
        // Only at the beginning: `ha.example/redirect?to=http://…` has none of its own.
        val withScheme = if (SCHEME.containsMatchIn(trimmed)) trimmed else "http://$trimmed"
        val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return null
        if (uri.host.isNullOrEmpty()) return null
        return withScheme
    }

    /** `http://host:8123/lovelace/x` to `http://host:8123`; "" if there is none. */
    fun origin(url: String): String = runCatching {
        val uri = URI(url)
        if (uri.scheme == null || uri.host == null) "" else "${uri.scheme}://${uri.host}" + if (uri.port > 0) ":${uri.port}" else ""
    }.getOrDefault("")

    /** Whether both addresses are on the same host, whatever the port, path or scheme. */
    fun sameHost(a: String, b: String): Boolean {
        val first = runCatching { URI(a).host }.getOrNull() ?: return false
        val second = runCatching { URI(b).host }.getOrNull() ?: return false
        return first.equals(second, ignoreCase = true)
    }

    /** Whether both addresses are on the same host and port; plain and encrypted on their usual ports count as one. */
    fun sameServer(a: String, b: String): Boolean = sameHost(a, b) && port(a) == port(b)

    /**
     * Whether the page at [shown] is what somebody asking for [wanted] expects to see. Home Assistant
     * turns the address of a whole dashboard into that of one of its views, so any view will do
     * where none is named.
     */
    fun isShowing(wanted: String, shown: String): Boolean {
        if (!sameServer(wanted, shown)) return false
        val asked = runCatching { URI(wanted) }.getOrNull() ?: return false
        val there = runCatching { URI(shown) }.getOrNull() ?: return false
        if (asked.rawQuery != null && asked.rawQuery != there.rawQuery) return false
        val askedPath = asked.rawPath.orEmpty().trim('/')
        val therePath = there.rawPath.orEmpty().trim('/')
        return askedPath == therePath || ('/' !in askedPath && askedPath.isNotEmpty() && therePath.startsWith("$askedPath/"))
    }

    /** The port an address names, or null if it leaves it at the usual one. */
    private fun port(url: String): Int? = runCatching {
        val uri = URI(url)
        uri.port.takeIf { it > 0 && it != (if (uri.scheme.equals("https", ignoreCase = true)) 443 else 80) }
    }.getOrNull()

    /**
     * Whether a dashboard address that arrived over MQTT may be taken; [rest] says whether it is
     * for the rest screen. Home Assistant may choose the page, not the server: an address is taken
     * if it is on a server that the dashboard, the rest dashboard or Home Assistant already point
     * to. A tablet with no address at all takes the first one, so that it can be set up from
     * afar; after that the server stays. An address may be emptied only while another one still
     * names the server, or emptying and setting anew would be a way around this. Otherwise
     * whoever reaches the broker could put a page of their own on the panel that looks like the
     * login of Home Assistant.
     */
    fun remoteAllowed(wanted: String, config: Config, rest: Boolean): Boolean {
        val (ownUrl, otherUrl) = if (rest) config.restDashboardUrl to config.dashboardUrl else config.dashboardUrl to config.restDashboardUrl
        val others = listOf(otherUrl, config.haUrl).map(::origin).filter { it.isNotEmpty() }
        val own = origin(ownUrl)
        if (wanted.isEmpty()) return others.isNotEmpty() || own.isEmpty()
        val known = if (own.isEmpty()) others else others + own
        return known.isEmpty() || known.any { it.equals(origin(wanted), ignoreCase = true) }
    }

    /**
     * The address of Home Assistant to store when somebody at the tablet or on the setup page has
     * [entered] one or left it empty: then it is the server of the [dashboard] as it is at that moment. It is
     * stored instead of looked up later, because the dashboard address can be changed over MQTT and
     * the access token must not follow it.
     *
     * For the same reason a server is not taken that the settings [before] know from a dashboard
     * only: the first one may have come over MQTT. Then the result is "", and somebody has to enter it.
     */
    fun homeAssistant(entered: String, dashboard: String, before: Config): String {
        if (entered.isNotBlank()) return entered
        val server = origin(dashboard)
        // Whatever the port: a half-deleted one must not make it look like another server.
        val fromOutside = sameHost(server, before.dashboardUrl) || sameHost(server, before.restDashboardUrl)
        return if (origin(before.haUrl).equals(server, ignoreCase = true) || !fromOutside) server else ""
    }
}
