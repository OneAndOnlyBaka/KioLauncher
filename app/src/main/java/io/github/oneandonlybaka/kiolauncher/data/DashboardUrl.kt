// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.data

import java.net.URI

/** Addresses of the dashboard and of Home Assistant: making them loadable, and who may change them. */
object DashboardUrl {
    private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")
    private val WEB = Regex("^https?:", RegexOption.IGNORE_CASE)

    /**
     * The server part of an address, read strictly: a name of ASCII letters, digits, `-`, `_` and `.`
     * (containers are named with `_`) or an IPv6 address in brackets, and a port if there is one. A name
     * and password may stand before it, for a proxy that asks for them, but only in characters that
     * end no server name for anybody and with a single `@`. So every reader of addresses, the page view
     * and the client for Home Assistant among them, finds the same server in what passes here.
     */
    private val AUTHORITY = Regex("(?:[A-Za-z0-9._~!\$&'()*+,;=%:-]*@)?((?:[A-Za-z0-9_-]+\\.)*[A-Za-z0-9_-]+\\.?|\\[[0-9A-Fa-f:.]+])(?::([0-9]{1,5}))?")
    private val PORTS = 1..65535

    /** As long as a line of a backup or of the setup page may be. */
    private const val MAX_LENGTH = 2_000

    /** Of name, password, server and port. Bounds what [AUTHORITY] has to look through. */
    private const val MAX_AUTHORITY = 1_000
    private val IPV4 = Regex("(?:(?:25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9]?[0-9])\\.){3}(?:25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9]?[0-9])")

    private class Server(val scheme: String, val host: String, val port: Int?)

    /** Scheme, host and port of [url]; null if it does not name a server in the strict form. */
    private fun server(url: String): Server? {
        // Refuses what is no address at all: spaces, control characters, a backslash, an unfinished IPv6 address.
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val scheme = uri.scheme ?: return null
        val authority = uri.rawAuthority?.takeIf { it.length <= MAX_AUTHORITY } ?: return null
        val (host, port) = AUTHORITY.matchEntire(authority)?.destructured ?: return null
        // A page view takes a name that ends in a number for an address made of numbers (`0x7f.1`, `192.0.2`), a resolver may not.
        val last = host.trimEnd('.').substringAfterLast('.')
        val numbers = last.all { it in '0'..'9' } || last.startsWith("0x", ignoreCase = true)
        if (numbers && !host.startsWith("[") && !IPV4.matches(host)) return null
        // An empty port, 0 and what is above the last one are read differently by different readers.
        return Server(scheme, host, if (port.isEmpty()) null else port.toInt().takeIf { it in PORTS } ?: return null)
    }

    /**
     * Turns user input into a loadable URL. Adds "http://" if the scheme is missing.
     * Returns "" for blank input and null if the input is not a usable http(s) URL.
     */
    fun normalize(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return ""
        // Only at the beginning: `ha.example/redirect?to=http://…` has none of its own.
        // `https:/ha.example` is a slip of the finger, not a server called `https`: said so, instead of loading something else.
        if (WEB.containsMatchIn(trimmed) && !SCHEME.containsMatchIn(trimmed)) return null
        val withScheme = if (SCHEME.containsMatchIn(trimmed)) trimmed else "http://$trimmed"
        if (withScheme.length > MAX_LENGTH) return null
        val scheme = server(withScheme)?.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        return withScheme
    }

    /**
     * `http://host:8123/lovelace/x` to `http://host:8123`; "" if there is none. The usual port of
     * `http` and `https` is left out, so that `http://host:80` and `http://host` are one server
     * to everything that compares the result.
     */
    fun origin(url: String): String {
        val server = server(url) ?: return ""
        val usual = when (server.scheme.lowercase()) {
            "http" -> 80
            "https" -> 443
            else -> null
        }
        return "${server.scheme}://${server.host}" + server.port?.takeIf { it != usual }?.let { ":$it" }.orEmpty()
    }

    /**
     * Whether both addresses name the same server by scheme, host and port. Two that name none are
     * the same only if they are the same text: what cannot be read is not known to be one server.
     */
    fun sameOrigin(a: String, b: String): Boolean {
        val first = origin(a)
        return if (first.isEmpty()) origin(b).isEmpty() && a.trim() == b.trim() else first.equals(origin(b), ignoreCase = true)
    }

    /** The name and password written before the server, as they are written; null if there are none. */
    private fun login(url: String): String? =
        runCatching { URI(url).rawAuthority }.getOrNull()?.substringBeforeLast('@', "")?.takeIf { it.isNotEmpty() }

    /** [shown] with the name and password of [asked], if it is on the same server and has none: a page does not tell what it was opened with. */
    fun withLoginOf(asked: String, shown: String): String {
        val login = login(asked) ?: return shown
        if (login(shown) != null || !sameOrigin(asked, shown)) return shown
        return shown.replaceFirst("://", "://$login@")
    }

    /** Whether both addresses sign in under the same name and password, or both without. */
    fun sameLogin(a: String, b: String): Boolean = login(a) == login(b)

    /** Whether both addresses are on the same host, whatever the port, path or scheme. */
    fun sameHost(a: String, b: String): Boolean {
        val first = server(a)?.host ?: return false
        val second = server(b)?.host ?: return false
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
    private fun port(url: String): Int? = server(url)?.let { it.port.takeIf { port -> port != (if (it.scheme.equals("https", ignoreCase = true)) 443 else 80) } }

    /**
     * Whether a dashboard address that arrived over MQTT may be taken; [rest] says whether it is
     * for the rest screen. Home Assistant may choose the page, not the server: an address is taken
     * if it is on a server that the dashboard, the rest dashboard or Home Assistant already point
     * to. A tablet with no address at all takes the first one, so that it can be set up from
     * afar; after that the server stays. An address may be emptied only while another one still
     * names the server, or emptying and setting anew would be a way around this. Otherwise
     * whoever reaches the broker could put a page of their own on the panel that looks like the
     * login of Home Assistant.
     *
     * A name and password in the address are taken only if they are stored already: another one would sign the
     * panel in as somebody else, or have it try passwords.
     */
    fun remoteAllowed(wanted: String, config: Config, rest: Boolean): Boolean {
        val (ownUrl, otherUrl) = if (rest) config.restDashboardUrl to config.dashboardUrl else config.dashboardUrl to config.restDashboardUrl
        val others = listOf(otherUrl, config.haUrl).map(::origin).filter { it.isNotEmpty() }
        val own = origin(ownUrl)
        // An address that is stored but names no server in the strict form is not "no address": the first one from outside would get in.
        if (wanted.isEmpty()) return others.isNotEmpty() || ownUrl.isBlank()
        val known = if (own.isEmpty()) others else others + own
        val login = login(wanted)
        if (known.isEmpty()) return login == null && listOf(ownUrl, otherUrl, config.haUrl).all { it.isBlank() }
        val loginKnown = login == null || listOf(ownUrl, otherUrl).any { login(it) == login && sameOrigin(it, wanted) }
        return loginKnown && known.any { it.equals(origin(wanted), ignoreCase = true) }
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
        // A stored dashboard that names no server in the strict form may be this one, written in another way.
        val unread = listOf(before.dashboardUrl, before.restDashboardUrl).any { it.isNotBlank() && origin(it).isEmpty() }
        val fromOutside = unread || sameHost(server, before.dashboardUrl) || sameHost(server, before.restDashboardUrl)
        return if (origin(before.haUrl).equals(server, ignoreCase = true) || !fromOutside) server else ""
    }
}
