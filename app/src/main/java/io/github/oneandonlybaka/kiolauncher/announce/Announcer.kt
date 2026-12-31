// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.announce

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.util.Log
import io.github.oneandonlybaka.kiolauncher.assist.HaException
import io.github.oneandonlybaka.kiolauncher.assist.HaSocket
import io.github.oneandonlybaka.kiolauncher.assist.MusicDuck
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.HomeAccess
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.data.Settings
import io.github.oneandonlybaka.kiolauncher.data.text
import io.github.oneandonlybaka.kiolauncher.music.HaPlayer
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import io.github.oneandonlybaka.kiolauncher.assist.StayEncrypted.stayEncrypted
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Speaks and plays what Home Assistant sends, one after the other. The tablet needs no speech
 * engine of its own: the sentence is spoken by Home Assistant's, the one the voice assistant uses,
 * and played here. Music from the tablet's player gets quieter meanwhile.
 */
class Announcer(
    context: Context,
    private val settings: Settings,
    private val secrets: Secrets,
    private val scope: CoroutineScope,
    private val onWake: () -> Unit,
    /** Whether somebody is talking with the voice assistant right now. */
    private val assistantListens: () -> Boolean,
    /** Whether the intercom rings or somebody speaks over it. */
    private val intercomBusy: () -> Boolean,
    /** What went wrong with an announcement; empty if it was heard. */
    private val onResult: (Announcement, String) -> Unit,
) {
    private val cache = context.applicationContext.cacheDir
    private val audio = context.applicationContext.getSystemService(AudioManager::class.java)
    private val queue = Channel<Announcement>(capacity = 8)
    private var current: Job? = null

    private val _playing = MutableStateFlow(false)

    /** Whether a sound or a sentence is coming out of the speaker right now. */
    val playing: StateFlow<Boolean> = _playing

    fun start() {
        scope.launch {
            for (item in queue) {
                val job = launch { onResult(item, runCatching { play(item) }.getOrElse(::problemOf)) }
                current = job
                job.join()
            }
        }
    }

    private fun problemOf(error: Throwable) = if (error is CancellationException) STOPPED else error.message ?: "failed"

    fun handle(item: Announcement) {
        if (item.stop) {
            // Drops what was still waiting.
            while (true) {
                val dropped = queue.tryReceive().getOrNull() ?: break
                if (dropped.id.isNotEmpty()) onResult(dropped, STOPPED)
            }
            current?.cancel()
            if (item.message.isEmpty() && item.url.isEmpty()) return
        }
        if (queue.trySend(item).isFailure) onResult(item, "too many announcements waiting")
    }

    /** Returns what went wrong, or an empty text. */
    private suspend fun play(item: Announcement): String {
        if (item.wake) onWake()
        val config = settings.config.first()
        val home = HomeAccess.of(config, secrets.haToken.value)
        // The connection is needed for the voice and to turn the music down; a plain sound plays without it.
        val socket = try {
            HaSocket.connect(home)
        } catch (e: HaException) {
            if (item.message.isNotEmpty()) return "no connection to Home Assistant for the speech: ${e.failure}"
            null
        }
        val volumeBefore = item.volume?.let(::setMediaVolume)
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(ATTRIBUTES).build()
        val duck = socket?.let { MusicDuck(HaPlayer(it, config.playerEntity.trim())) }
        try {
            // Asked for first: the voice takes a moment, and the chime should not wait for it.
            val speech = if (item.message.isEmpty() || socket == null) null else speechUrl(socket, home, config, item)
            if (item.message.isNotEmpty() && speech == null && item.url.isEmpty()) return NO_SPEECH
            // What is played here must not be taken for what somebody says to the assistant: a message could
            // otherwise speak a command into a conversation. So it waits for the conversation, though not for ever.
            withTimeoutOrNull(ASSISTANT_WAIT_MS) { while (assistantListens() || intercomBusy()) delay(ASSISTANT_POLL_MS) }
            // Longer than that is a long conversation: what was to be said is old by its end, and would be heard at the other end now.
            if (intercomBusy()) return "the intercom is in use"
            _playing.value = true
            audio.requestAudioFocus(focus)
            duck?.lower()
            return playSoundAndSpeech(item, home, speech)
        } finally {
            _playing.value = false
            withContext(NonCancellable) {
                audio.abandonAudioFocusRequest(focus)
                volumeBefore?.let { audio.setStreamVolume(AudioManager.STREAM_MUSIC, it, 0) }
                duck?.restore()
                socket?.close()
            }
        }
    }

    /** Sets the media volume to [percent] and returns what it was. */
    private fun setMediaVolume(percent: Int): Int {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        return audio.getStreamVolume(AudioManager.STREAM_MUSIC).also {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(percent * max / 100f), 0)
        }
    }

    /** The sound first, then the sentence. Returns what went wrong, or an empty text. */
    private suspend fun playSoundAndSpeech(item: Announcement, home: HomeAccess, speech: String?): String {
        var problem = ""
        if (item.url.isNotEmpty()) {
            // The token goes along only to Home Assistant itself, never to another server, and there only for its sounds.
            val soundToken = home.token.takeIf { Announcement.tokenAllowed(item.url) && it.isNotEmpty() }
            if (!playUrl(Announcement.resolve(home.url, item.url), soundToken)) problem = "the sound could not be played"
        }
        if (item.message.isNotEmpty()) {
            if (speech == null) problem = NO_SPEECH
            else if (!playUrl(speech, null)) problem = "the speech could not be played"
        }
        return problem
    }

    private class Voice(val engine: String, val language: String, val voice: String)

    /** Has Home Assistant speak the sentence and returns where the sound can be fetched. */
    private suspend fun speechUrl(socket: HaSocket, home: HomeAccess, config: Config, item: Announcement): String? {
        val voice = if (item.engine.isEmpty()) assistantVoice(socket, config, item.language) else Voice(item.engine, item.language, "")
        if (voice.engine.isEmpty()) return null
        val body = buildJsonObject {
            put("engine_id", voice.engine)
            put("message", item.message)
            if (voice.language.isNotEmpty()) put("language", voice.language)
            if (voice.voice.isNotEmpty()) put("options", buildJsonObject { put("voice", voice.voice) })
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url(home.url + "/api/tts_get_url")
                    .header("Authorization", "Bearer ${home.token}")
                    .post(body.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.d(TAG, "tts_get_url: ${response.code}")
                        return@use null
                    }
                    val json = Json.parseToJsonElement(response.body.string()) as? JsonObject
                    // The path, taken from the address the tablet itself reaches Home Assistant at.
                    (json?.get("path") as? JsonPrimitive)?.content?.let { home.url + it }
                        ?: (json?.get("url") as? JsonPrimitive)?.content
                }
            }.getOrNull()
        }
    }

    /** The voice of the assistant: of the pipeline chosen in the settings, or of the preferred one. [language] wins over the pipeline's. */
    private suspend fun assistantVoice(socket: HaSocket, config: Config, language: String): Voice {
        val pipeline = socket.call("assist_pipeline/pipeline/get") {
            if (config.assistPipeline.isNotBlank()) put("pipeline_id", config.assistPipeline.trim())
        }?.get("result") as? JsonObject
        fun text(key: String) = pipeline?.text(key).orEmpty()
        return Voice(text("tts_engine"), language.ifEmpty { text("tts_language") }, text("tts_voice"))
    }

    /**
     * Fetches the sound, then plays it to the end; false if that did not work. Fetched first because
     * the system's player waits half a minute on an address that does not answer, and cannot be stopped meanwhile.
     */
    private suspend fun playUrl(url: String, token: String?): Boolean {
        val file = File(cache, "announce-${System.nanoTime()}")
        if (!fetch(url, token, file)) {
            file.delete()
            currentCoroutineContext().ensureActive()
            return false
        }
        return try {
            playFile(file)
        } finally {
            file.delete()
        }
    }

    /** Stores what is at [url] in [file]; false if it could not be had or is too big. */
    private suspend fun fetch(url: String, token: String?, file: File): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(url).apply { if (token != null) header("Authorization", "Bearer $token") }.build()
            // With the token no redirect is followed: it would carry the token to a path that was not checked.
            (if (token != null) direct else client).newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("answer ${response.code}")
                val source = response.body.byteStream()
                file.outputStream().use { out ->
                    val buffer = ByteArray(FETCH_BUFFER_BYTES)
                    var total = 0L
                    while (true) {
                        ensureActive()
                        val read = source.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_BYTES) error("too big")
                        out.write(buffer, 0, read)
                    }
                }
            }
        }.onFailure { Log.d(TAG, "cannot fetch: ${it.message}") }.isSuccess
    }

    /** Plays the sound in [file] to its end; false if the player could not play it. */
    private suspend fun playFile(file: File): Boolean {
        val done = CompletableDeferred<Boolean>()
        val player = MediaPlayer()
        return try {
            withContext(Dispatchers.IO) {
                player.setAudioAttributes(ATTRIBUTES)
                player.setDataSource(file.path)
                player.setOnCompletionListener { done.complete(true) }
                player.setOnErrorListener { _, _, _ -> done.complete(false) }
                player.prepare()
                player.start()
            }
            withTimeoutOrNull(LIMIT_MS) { done.await() } ?: true
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.d(TAG, "cannot play: ${e.message}")
            false
        } finally {
            runCatching { player.stop() }
            player.release()
        }
    }

    companion object {
        private const val ASSISTANT_WAIT_MS = 60_000L
        private const val ASSISTANT_POLL_MS = 250L
        private const val TAG = "KioAnnounce"
        private const val LIMIT_MS = 120_000L
        private const val MAX_BYTES = 20L * 1024 * 1024
        private const val FETCH_BUFFER_BYTES = 16 * 1024
        private const val STOPPED = "stopped"
        private const val NO_SPEECH = "Home Assistant gave no speech; is a speech engine set up?"

        // The media stream: its volume is the one Home Assistant sets as "Volume media".
        private val ATTRIBUTES = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        private val client by lazy {
            OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).stayEncrypted().build()
        }
        private val direct by lazy { client.newBuilder().followRedirects(false).followSslRedirects(false).build() }
    }
}
