// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.music

import android.content.Context
import android.util.Log
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmMusic
import io.github.oneandonlybaka.kiolauncher.assist.HaException
import io.github.oneandonlybaka.kiolauncher.assist.HaFailure
import io.github.oneandonlybaka.kiolauncher.assist.HaSocket
import io.github.oneandonlybaka.kiolauncher.data.HomeAccess
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.data.Settings
import io.github.oneandonlybaka.kiolauncher.data.text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.File

/** Why the list of stations and playlists could not be fetched. */
enum class MusicProblem { NoPlayer, NoAddress, NoToken, Unreachable, BadCertificate, BadToken, NoMusicAssistant }

/**
 * The radio stations and playlists of Music Assistant's library, for choosing what an alarm plays.
 * Fetched through Home Assistant (service `music_assistant.get_library`) and kept in a file, so the
 * list is there without a connection too.
 */
class MusicLibrary(context: Context, private val settings: Settings, private val secrets: Secrets) {
    private val file = File(context.filesDir, "music.json")
    private val _items = MutableStateFlow(runCatching { MusicJson.decode(file.readText()) }.getOrDefault(emptyList()))
    val items: StateFlow<List<AlarmMusic>> = _items

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading

    private val _problem = MutableStateFlow<MusicProblem?>(null)
    val problem: StateFlow<MusicProblem?> = _problem

    /** Whether music can be used at all: it needs the tablet's player and the way into Home Assistant. */
    suspend fun configured(): Boolean =
        HaPlayer.isEntity(settings.config.first().playerEntity.trim()) && secrets.haToken.value.isNotEmpty()

    suspend fun refresh() {
        if (_loading.value) return
        _loading.value = true
        try {
            _problem.value = withContext(Dispatchers.IO) { fetch() }
        } finally {
            _loading.value = false
        }
    }

    /**
     * What Home Assistant may choose from: nothing without a player or without access, and nothing
     * while it may not change settings, for then the names have no business on the broker.
     */
    val offered: Flow<List<AlarmMusic>> = combine(items, settings.config, secrets.haToken) { items, config, token ->
        if (config.remoteConfig && HaPlayer.isEntity(config.playerEntity.trim()) && token.isNotEmpty()) items else emptyList()
    }.distinctUntilChanged()

    /** Fetches the list again and again, for Home Assistant offers it too; at once when the access changes. */
    suspend fun keepCurrent() {
        combine(settings.config, secrets.haToken) { config, token -> listOf(config.remoteConfig, config.playerEntity, HomeAccess.of(config, token)) }
            .distinctUntilChanged()
            .collectLatest {
                while (settings.config.first().remoteConfig && configured()) {
                    refresh()
                    // Asking again with a refused token could get the tablet banned by Home Assistant.
                    if (_problem.value == MusicProblem.BadToken) break
                    delay(if (_problem.value == null) REFRESH_MS else RETRY_MS)
                }
            }
    }

    private suspend fun fetch(): MusicProblem? {
        val config = settings.config.first()
        if (!HaPlayer.isEntity(config.playerEntity.trim())) return MusicProblem.NoPlayer
        val socket = try {
            HaSocket.connect(HomeAccess.of(config, secrets.haToken.value))
        } catch (e: HaException) {
            return problemOf(e.failure)
        }
        try {
            val entry = musicAssistantEntry(socket) ?: return MusicProblem.NoMusicAssistant
            val found = ArrayList<AlarmMusic>()
            for (type in listOf(AlarmMusic.RADIO, AlarmMusic.PLAYLIST)) {
                val answer = library(socket, entry, type) ?: return MusicProblem.Unreachable
                if ((answer["success"] as? JsonPrimitive)?.content != "true") {
                    Log.d(TAG, "get_library $type: $answer")
                    return MusicProblem.NoMusicAssistant
                }
                found += MusicJson.parseLibrary(answer, type)
            }
            _items.value = found
            runCatching { file.writeText(MusicJson.encode(found)) }
            return null
        } finally {
            socket.close()
        }
    }

    private fun problemOf(failure: HaFailure) = when (failure) {
        HaFailure.NoAddress, HaFailure.Plain -> MusicProblem.NoAddress
        HaFailure.NoToken -> MusicProblem.NoToken
        HaFailure.Unreachable -> MusicProblem.Unreachable
        HaFailure.BadCertificate -> MusicProblem.BadCertificate
        HaFailure.BadToken -> MusicProblem.BadToken
    }

    /** The id under which Home Assistant keeps its Music Assistant integration; null if it has none. */
    private suspend fun musicAssistantEntry(socket: HaSocket): String? {
        val entries = socket.call("config_entries/get") { put("domain", "music_assistant") }
        return (entries?.get("result") as? JsonArray)
            ?.firstNotNullOfOrNull { ((it as? JsonObject)?.get("entry_id") as? JsonPrimitive)?.content }
    }

    /** Home Assistant's answer to asking for the library's items of one [type]; null if none came. */
    private suspend fun library(socket: HaSocket, entry: String, type: String): JsonObject? =
        socket.call("call_service", LIBRARY_TIMEOUT_MS) {
            put("domain", "music_assistant")
            put("service", "get_library")
            putJsonObject("service_data") {
                put("config_entry_id", entry)
                put("media_type", type)
                put("limit", MAX_PER_TYPE)
            }
            put("return_response", true)
        }

    companion object {
        private const val TAG = "KioMusic"
        private const val REFRESH_MS = 6 * 60 * 60_000L
        private const val RETRY_MS = 5 * 60_000L
        private const val MAX_PER_TYPE = 500
        private const val LIBRARY_TIMEOUT_MS = 20_000L
    }
}

object MusicJson {
    /** The items in the answer to `music_assistant.get_library`. */
    fun parseLibrary(answer: JsonObject, type: String): List<AlarmMusic> {
        val items = (((answer["result"] as? JsonObject)?.get("response") as? JsonObject)?.get("items") as? JsonArray) ?: return emptyList()
        return items.mapNotNull { item ->
            val entry = item as? JsonObject ?: return@mapNotNull null
            val uri = entry.text("uri")?.takeIf { it.isNotEmpty() && it.length <= AlarmMusic.MAX_URI } ?: return@mapNotNull null
            AlarmMusic(uri, entry.text("name")?.take(AlarmMusic.MAX_NAME)?.ifEmpty { null } ?: uri, type)
        }
    }

    fun encode(items: List<AlarmMusic>): String = buildJsonArray {
        items.forEach {
            add(buildJsonObject {
                put("uri", it.uri)
                put("name", it.name)
                put("type", it.type)
            })
        }
    }.toString()

    fun decode(text: String): List<AlarmMusic> = (Json.parseToJsonElement(text) as JsonArray).mapNotNull { item ->
        val stored = item as? JsonObject ?: return@mapNotNull null
        fun field(key: String) = (stored[key] as? JsonPrimitive)?.content
        val type = field("type")?.takeIf { it in AlarmMusic.TYPES } ?: return@mapNotNull null
        AlarmMusic(field("uri") ?: return@mapNotNull null, field("name").orEmpty(), type)
    }
}
