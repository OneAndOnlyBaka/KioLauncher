// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.data

/**
 * What would cross the network readable for anybody in it. None of it does until somebody has
 * allowed it at the tablet or on the setup page ([Config.allowPlain]).
 */
enum class Plaintext {
    Broker, HomeAssistant, Dashboard;

    companion object {
        /** Whether [url] names a server that would be spoken to without encryption. */
        fun isPlain(url: String): Boolean = url.isNotBlank() && !url.trim().startsWith("https://", ignoreCase = true)

        /** [config] as it is to be read if nobody was asked yet: what it uses is allowed, and the defaults are today's. */
        fun fromBefore(config: Config): Config {
            val defaults = Config()
            val current = if (config.mqttHost.isBlank()) config.copy(mqttPort = defaults.mqttPort, mqttTls = defaults.mqttTls) else config
            return current.copy(allowPlain = wanted(current).isNotEmpty())
        }

        /** What the servers in [config] would be sent readable, whether it is allowed or not. */
        fun wanted(config: Config): Set<Plaintext> = buildSet {
            if (config.mqttHost.isNotBlank() && !config.mqttTls) add(Broker)
            if (isPlain(config.haUrl)) add(HomeAssistant)
            if (isPlain(config.dashboardUrl) || isPlain(config.restDashboardUrl)) add(Dashboard)
        }
    }
}

/**
 * The way into Home Assistant: its address and the token. Everything that sends the token takes both
 * from here, so that it cannot go to an address it may not go to: then there is no token in it.
 */
class HomeAccess private constructor(val url: String, val token: String, val withheld: Boolean) {
    override fun equals(other: Any?) = other is HomeAccess && url == other.url && token == other.token && withheld == other.withheld
    override fun hashCode() = 31 * url.hashCode() + token.hashCode()

    companion object {
        fun of(config: Config, token: String): HomeAccess {
            val withheld = !config.allowPlain && Plaintext.isPlain(config.haUrl)
            return HomeAccess(config.haUrl.trim().trimEnd('/'), if (withheld) "" else token, withheld)
        }
    }
}
