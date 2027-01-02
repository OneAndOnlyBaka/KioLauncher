// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.apps

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.drawable.Drawable
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/** An installed icon pack: an app that brings icons for other apps. */
data class IconPack(val packageName: String, val label: String)

/**
 * Icon packs in the format most launchers understand (an `appfilter.xml` that names a drawable
 * per app). The launcher ships no icons of other apps itself; a pack such as Arcticons from
 * F-Droid gives all tiles one look.
 */
class IconPacks(context: Context) {
    private val pm = context.applicationContext.packageManager

    fun installed(): List<IconPack> = THEME_ACTIONS
        .flatMap { pm.queryIntentActivities(Intent(it), 0) }
        .map { it.activityInfo.packageName }
        .distinct()
        .mapNotNull { name ->
            runCatching { IconPack(name, pm.getApplicationLabel(pm.getApplicationInfo(name, 0)).toString()) }.getOrNull()
        }
        .sortedBy { it.label.lowercase() }

    /** The icons of one pack, ready to look up; null if the pack is not installed or cannot be read. */
    fun open(packageName: String): Icons? = runCatching {
        val resources = pm.getResourcesForApplication(packageName)
        val id = resources.getIdentifier("appfilter", "xml", packageName)
        val names = if (id != 0) {
            resources.getXml(id).use { parse(it) }
        } else {
            resources.assets.open("appfilter.xml").use { stream ->
                val parser = XmlPullParserFactory.newInstance().newPullParser()
                parser.setInput(stream, null)
                parse(parser)
            }
        }
        Icons(packageName, resources, names)
    }.getOrNull()

    class Icons internal constructor(
        private val pack: String,
        private val resources: Resources,
        private val names: Map<String, String>,
    ) {
        /** The pack's icon for [component], or for any activity of its app; null if the pack has none. */
        fun icon(component: ComponentName): Drawable? {
            return drawable(names[key(component.packageName, component.className)] ?: names[component.packageName] ?: return null)
        }

        /** The pack's icon for the app [packageName], which need not be installed; null if the pack has none. */
        fun icon(packageName: String): Drawable? = drawable(names[packageName] ?: return null)

        private fun drawable(name: String): Drawable? {
            val id = resources.getIdentifier(name, "drawable", pack)
            if (id == 0) return null
            return runCatching { resources.getDrawable(id, null) }.getOrNull()
        }
    }

    companion object {
        private val THEME_ACTIONS = listOf("org.adw.launcher.THEMES", "com.novalauncher.THEME", "org.adw.ActivityStarter.THEMES")

        private fun key(packageName: String, className: String) = "$packageName/$className"

        /** `ComponentInfo{com.example/com.example.Main}` to package and class; null for anything else. */
        fun component(text: String): Pair<String, String>? {
            val whole = text.trim()
            if (!whole.startsWith("ComponentInfo{") || !whole.endsWith("}")) return null
            val inner = whole.removePrefix("ComponentInfo{").removeSuffix("}")
            val slash = inner.indexOf('/')
            if (slash <= 0 || slash == inner.length - 1) return null
            val packageName = inner.substring(0, slash)
            val className = inner.substring(slash + 1)
            return packageName to if (className.startsWith(".")) packageName + className else className
        }

        /** Reads the `<item component=… drawable=…/>` entries: by activity, and by app for the first activity named. */
        fun parse(parser: XmlPullParser): Map<String, String> {
            val names = HashMap<String, String>()
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "item") {
                    val target = parser.getAttributeValue(null, "component")?.let(::component)
                    val drawable = parser.getAttributeValue(null, "drawable")
                    if (target != null && !drawable.isNullOrBlank()) {
                        names.putIfAbsent(key(target.first, target.second), drawable)
                        names.putIfAbsent(target.first, drawable)
                    }
                }
                event = parser.next()
            }
            return names
        }
    }
}
