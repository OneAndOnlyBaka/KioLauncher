// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.music

import android.content.Context
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * What plays on the tablet, whichever app it comes from, and the way to pause it or skip. Nothing
 * of it is kept or passed on, and nobody is asked while no one looks at [current].
 */
class PlaybackControl(context: Context, settings: Settings, secrets: Secrets, scope: CoroutineScope) {
    private val apps = AppPlayback(context)
    private val home = HomePlayback(settings, secrets, scope)
    private var shown: String? = null

    val current: StateFlow<Playback?> = combine(apps.all, home.current) { others, own ->
        Playback.choose(others + listOfNotNull(own), shown).also { shown = it?.id ?: shown }
    }.stateIn(scope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), null)

    fun send(playback: Playback, command: PlaybackCommand) {
        if (playback.id == HomePlayback.ID) home.send(command) else apps.send(playback.id, command)
    }
}
