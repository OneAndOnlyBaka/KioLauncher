// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.music

import io.github.oneandonlybaka.kiolauncher.assist.HaException
import io.github.oneandonlybaka.kiolauncher.assist.HaTemplate
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.HomeAccess
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

/**
 * What the tablet's player is playing, as a line for the big clock. Home Assistant is asked, and
 * only while the clock is showing; it then tells of every change by itself.
 */
class NowPlaying(
    private val settings: Settings,
    private val secrets: Secrets,
    private val wanted: Flow<Boolean>,
    private val scope: CoroutineScope,
) {
    private val _line = MutableStateFlow<String?>(null)
    val line: StateFlow<String?> = _line

    private data class Source(val entity: String, val home: HomeAccess)

    fun start() {
        scope.launch(Dispatchers.IO) {
            val source = combine(settings.config, secrets.haToken, wanted) { config, token, wanted ->
                val entity = config.playerEntity.trim()
                if (!wanted || !config.clockShowTitle || !HaPlayer.isEntity(entity) || token.isBlank()) null
                else Source(entity, HomeAccess.of(config, token))
            }.distinctUntilChanged()
            source.collectLatest { now ->
                _line.value = null
                if (now == null) return@collectLatest
                while (isActive) {
                    try {
                        watch(now)
                    } catch (e: HaException) {
                        // Not reachable or not allowed: the clock simply shows no title.
                    }
                    _line.value = null
                    delay(RETRY_MS)
                }
            }
        }
    }

    private suspend fun watch(source: Source) {
        val e = source.entity
        val template = "{{ [states('$e'), state_attr('$e', 'media_artist'), state_attr('$e', 'media_title')] | to_json }}"
        HaTemplate.watch(source.home, template) { result ->
            _line.value = parse(result)?.let { (state, artist, title) -> format(state, artist, title) }
        }
    }

    companion object {
        private const val RETRY_MS = 30_000L

        /** State, artist and title from what Home Assistant rendered: a list, or a list written out as text. */
        fun parse(result: JsonElement): List<String>? = HaTemplate.texts(result, size = 3)

        /** Music Assistant writes "[unknown]" where a file names no artist; that becomes empty. */
        fun knownArtist(artist: String): String = artist.trim().takeUnless { it.startsWith("[") }.orEmpty()

        /** "Artist – Title" while the player plays, otherwise nothing. */
        fun format(state: String, artist: String, title: String): String? {
            if (state != "playing" || title.isBlank()) return null
            val text = listOf(knownArtist(artist), title.trim()).filter { it.isNotEmpty() }.joinToString(" – ")
            if (text.length <= Config.MAX_CLOCK_LINE) return text
            // Not cut in the middle of a sign that takes two places, of which the first alone shows as a box.
            return text.take(Config.MAX_CLOCK_LINE - 1).dropLastWhile { it.isHighSurrogate() } + "…"
        }
    }
}
