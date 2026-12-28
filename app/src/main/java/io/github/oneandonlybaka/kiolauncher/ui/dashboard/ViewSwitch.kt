// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.dashboard

import io.github.oneandonlybaka.kiolauncher.data.DashboardUrl
import io.github.oneandonlybaka.kiolauncher.mqtt.ShownInside
import java.net.URI
import kotlinx.serialization.json.JsonPrimitive

/**
 * Changes the view of a Home Assistant page that is open already, the way its own links do it:
 * the address is changed and the page is told. Loading the address would start Home Assistant's
 * whole interface anew, which takes a tablet seconds.
 *
 * Home Assistant promises nothing about this way, so [CHECK] asks the page where it thinks it is.
 */
internal object ViewSwitch {
    /** What to run in the page at [shown] to get to [wanted]; null if that page has to be loaded. */
    fun script(wanted: String, shown: String): String? {
        val origin = DashboardUrl.origin(wanted)
        if (origin.isEmpty() || !origin.equals(DashboardUrl.origin(shown), ignoreCase = true)) return null
        // Not out of the sign-in, and not to it.
        if (ShownInside.view(shown, wanted).isEmpty() || ShownInside.view(wanted, shown).isEmpty()) return null
        val uri = URI(wanted)
        val target = uri.rawPath + uri.rawQuery?.let { "?$it" }.orEmpty()
        if (target.startsWith("//")) return null
        // As a JSON text the address stays a text, whatever characters are in it.
        return """
            (function () {
              if (!document.querySelector('home-assistant')) return false;
              history.pushState(null, '', ${JsonPrimitive(target)});
              window.dispatchEvent(new CustomEvent('location-changed', { detail: { replace: false } }));
              return true;
            })()
        """.trimIndent()
    }

    /** True if Home Assistant's interface is at the address the page has. */
    val CHECK = """
        (function () {
          try {
            var main = document.querySelector('home-assistant').shadowRoot.querySelector('home-assistant-main');
            return main.route.prefix + main.route.path === location.pathname;
          } catch (e) { return false; }
        })()
    """.trimIndent()
}
