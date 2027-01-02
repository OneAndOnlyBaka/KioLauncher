// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.apps

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.os.Process
import android.os.UserHandle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One launchable app. [packageName] is the stable key used for tiles. */
data class AppEntry(
    val packageName: String,
    val label: String,
    val component: ComponentName,
    val icon: ImageBitmap,
    /** Wide TV-style banner if the app ships one. */
    val banner: ImageBitmap?,
    /**
     * Background colour for the tile, derived from the icon; null with an icon from an icon pack,
     * which sits on the scheme's own tile colour.
     */
    val color: Color?,
)

/** Loads the installed, launchable apps and keeps the list current. */
class AppRepository(context: Context) {
    private val context = context.applicationContext
    private val pm: PackageManager = this.context.packageManager
    private val launcherApps = this.context.getSystemService(LauncherApps::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val loadLock = Mutex()

    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = _apps

    private val _functionIcons = MutableStateFlow<Map<BuiltIn, ImageBitmap>>(emptyMap())

    /** The icon pack's icons for what the launcher does itself; none without a pack, and none where the pack has nothing alike. */
    val functionIcons: StateFlow<Map<BuiltIn, ImageBitmap>> = _functionIcons

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = refresh()
        override fun onPackageAdded(packageName: String, user: UserHandle) = refresh()
        override fun onPackageChanged(packageName: String, user: UserHandle) = refresh()
        override fun onPackagesAvailable(names: Array<out String>, user: UserHandle, replacing: Boolean) = refresh()
        override fun onPackagesUnavailable(names: Array<out String>, user: UserHandle, replacing: Boolean) = refresh()
    }

    init {
        launcherApps.registerCallback(callback)
        refresh()
    }

    private val packs = IconPacks(context)
    @Volatile private var iconPack = ""

    /** The icon pack to draw from; empty for the apps' own icons and banners. */
    fun setIconPack(packageName: String) {
        if (packageName == iconPack) return
        iconPack = packageName
        refresh()
    }

    fun refresh() {
        scope.launch { loadLock.withLock { _apps.value = load() } }
    }

    fun close() {
        launcherApps.unregisterCallback(callback)
        scope.cancel()
    }

    /** Starts the app; returns false if it could not be launched (e.g. just uninstalled). */
    fun launch(entry: AppEntry): Boolean = try {
        context.startActivity(
            Intent(Intent.ACTION_MAIN)
                .setComponent(entry.component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
        )
        true
    } catch (e: Exception) {
        refresh()
        false
    }

    private fun load(): List<AppEntry> {
        val components = LinkedHashMap<String, ComponentName>()
        launcherApps.getActivityList(null, Process.myUserHandle()).forEach {
            components.putIfAbsent(it.componentName.packageName, it.componentName)
        }
        // Apps that only offer a TV entry point (e.g. TV builds of streaming apps).
        val leanback = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        pm.queryIntentActivities(leanback, 0).forEach {
            val info = it.activityInfo
            components.putIfAbsent(info.packageName, ComponentName(info.packageName, info.name))
        }
        components.remove(context.packageName)

        val icons = iconPack.takeIf { it.isNotEmpty() }?.let(packs::open)
        _functionIcons.value = if (icons == null) emptyMap() else BuiltIn.entries.mapNotNull { which ->
            val drawable = which.standIns.firstNotNullOfOrNull(icons::icon) ?: return@mapNotNull null
            runCatching { which to drawable.toBitmap(ICON_PX, ICON_PX).asImageBitmap() }.getOrNull()
        }.toMap()
        return components.values.mapNotNull { component ->
            runCatching { toEntry(component, icons) }.getOrNull()
        }.sortedBy { it.label.lowercase() }
    }

    private fun toEntry(component: ComponentName, icons: IconPacks.Icons?): AppEntry {
        val info = pm.getActivityInfo(component, 0)
        // With an icon pack, its icon stands for the app everywhere, so all tiles look alike.
        icons?.icon(component)?.let { drawable ->
            return AppEntry(
                packageName = component.packageName,
                label = info.loadLabel(pm).toString(),
                component = component,
                icon = drawable.toBitmap(ICON_PX, ICON_PX).asImageBitmap(),
                banner = null,
                color = null,
            )
        }
        val iconBitmap = info.loadIcon(pm).toBitmap(ICON_PX, ICON_PX)
        val banner: Drawable? = runCatching { pm.getActivityBanner(component) }.getOrNull()
            ?: runCatching { pm.getApplicationBanner(component.packageName) }.getOrNull()
        return AppEntry(
            packageName = component.packageName,
            label = info.loadLabel(pm).toString(),
            component = component,
            icon = iconBitmap.asImageBitmap(),
            banner = banner?.toBitmap(BANNER_W_PX, BANNER_H_PX)?.asImageBitmap(),
            color = tileColor(iconBitmap),
        )
    }

    /** Average colour of the opaque icon pixels, darkened so white labels stay readable. */
    private fun tileColor(icon: Bitmap): Color {
        val small = Bitmap.createScaledBitmap(icon, SAMPLE_PX, SAMPLE_PX, true)
        val pixels = IntArray(SAMPLE_PX * SAMPLE_PX)
        small.getPixels(pixels, 0, SAMPLE_PX, 0, 0, SAMPLE_PX, SAMPLE_PX)
        var red = 0L
        var green = 0L
        var blue = 0L
        var opaque = 0L
        for (pixel in pixels) {
            val alpha = pixel ushr 24
            if (alpha < 128) continue
            red += (pixel shr 16) and 0xFF
            green += (pixel shr 8) and 0xFF
            blue += pixel and 0xFF
            opaque++
        }
        if (opaque == 0L) return FALLBACK_TILE_COLOR
        // Half as bright as the icon, on a dark ground.
        val scale = 0.5f / 255f
        return Color(red / opaque * scale + 0.12f, green / opaque * scale + 0.12f, blue / opaque * scale + 0.12f)
    }

    private companion object {
        const val ICON_PX = 192
        const val BANNER_W_PX = 640
        const val BANNER_H_PX = 360

        /** Edge of the small copy of an icon from which its colour is taken. */
        const val SAMPLE_PX = 24
        val FALLBACK_TILE_COLOR = Color(0xFF2A3342)
    }
}
