// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.music

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import io.github.oneandonlybaka.kiolauncher.data.Settings
import io.github.oneandonlybaka.kiolauncher.device.KioAccessibilityService
import io.github.oneandonlybaka.kiolauncher.device.KioNotificationListener
import io.github.oneandonlybaka.kiolauncher.player.Squeezelite
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Pauses a film when its app is left for the launcher; music goes on. Needs notification access,
 * as [AppPlayback] does, and like there nothing about what plays is kept.
 */
class VideoPause(
    context: Context,
    private val settings: Settings,
    private val launcherInFront: Flow<Boolean>,
    private val scope: CoroutineScope,
) {
    private val context = context.applicationContext
    private val manager = this.context.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(this.context, KioNotificationListener::class.java)

    /** The apps that were in front since the launcher was. */
    private val seen = ConcurrentHashMap.newKeySet<String>()

    fun cameToFront(packageName: String) {
        if (packageName != context.packageName) seen += packageName
    }

    fun start() {
        scope.launch(Dispatchers.Default) {
            launcherInFront.collectLatest { inFront ->
                if (!inFront) return@collectLatest
                // A film somebody started again in its small window is not paused a second time. Without the
                // accessibility service nobody says which app was in front, and every film counts as left.
                val left = if (KioAccessibilityService.connected.value) seen.toSet() else null
                if (!settings.config.first().pauseVideoOnLeave) {
                    seen.clear()
                    return@collectLatest
                }
                // Many apps pause by themselves.
                delay(SETTLE_MS)
                films(left).forEach { film -> runCatching { AppPlayback.press(film, PlaybackCommand.Pause) } }
                // Some do not listen to the key.
                delay(AGAIN_MS)
                films(left).forEach { film -> runCatching { film.transportControls.pause() } }
                // Only now: on the way to the front the launcher can come and go, and what was cut short starts over.
                left?.let(seen::removeAll)
            }
        }
    }

    private fun films(left: Set<String>?): List<MediaController> =
        // Without notification access this throws.
        runCatching { manager.getActiveSessions(listener) }.getOrDefault(emptyList()).filter {
            (left == null || it.packageName in left) && it.packageName != Squeezelite.PACKAGE &&
                runCatching { playsHere(it) && isFilm(facts(it)) }.getOrDefault(false)
        }

    /** Not on a television the app only controls. */
    private fun playsHere(controller: MediaController): Boolean =
        controller.playbackState?.let { AppPlayback.isPlaying(it.state) } == true &&
            controller.playbackInfo?.playbackType != MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE

    private fun facts(controller: MediaController): Facts {
        val packages = context.packageManager
        val name = controller.packageName
        val info = packages.getPackageInfo(name, PackageManager.GET_ACTIVITIES)
        val browser = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER).setPackage(name)
        return Facts(
            category = info.applicationInfo?.category ?: ApplicationInfo.CATEGORY_UNDEFINED,
            content = controller.playbackInfo?.audioAttributes?.contentType ?: AudioAttributes.CONTENT_TYPE_UNKNOWN,
            hasAlbum = !controller.metadata?.getText(MediaMetadata.METADATA_KEY_ALBUM).isNullOrBlank(),
            smallWindow = info.activities.orEmpty().any { it.flags and SUPPORTS_PICTURE_IN_PICTURE != 0 },
            browser = packages.resolveActivity(browser, 0) != null,
        )
    }

    /**
     * What tells a film from music.
     *
     * @param category what the app says it is, one of [ApplicationInfo]'s categories.
     * @param content what its session says it plays, one of [AudioAttributes]' content types.
     * @param smallWindow whether the app can go on in a small window (picture in picture).
     */
    data class Facts(val category: Int, val content: Int, val hasAlbum: Boolean, val smallWindow: Boolean, val browser: Boolean)

    companion object {
        /**
         * Few apps say what they are. What the others that show films have in common is the small
         * window, which a music player has no use for. Browsers have it too, but may as well play
         * music, and pause a film that is out of sight by themselves.
         */
        fun isFilm(facts: Facts): Boolean = when {
            facts.browser -> false
            facts.category == ApplicationInfo.CATEGORY_VIDEO || facts.content == AudioAttributes.CONTENT_TYPE_MOVIE -> true
            facts.category == ApplicationInfo.CATEGORY_AUDIO || facts.content in SOUND_ONLY || facts.hasAlbum -> false
            else -> facts.smallWindow
        }

        private val SOUND_ONLY = setOf(AudioAttributes.CONTENT_TYPE_MUSIC, AudioAttributes.CONTENT_TYPE_SPEECH)

        /** ActivityInfo.FLAG_SUPPORTS_PICTURE_IN_PICTURE, which Android sets but does not name for apps. */
        private const val SUPPORTS_PICTURE_IN_PICTURE = 0x400000
        private const val SETTLE_MS = 500L
        private const val AGAIN_MS = 1_500L
    }
}
