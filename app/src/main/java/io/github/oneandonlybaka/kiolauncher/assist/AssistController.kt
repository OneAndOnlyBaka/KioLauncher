// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.assist

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.util.Log
import io.github.oneandonlybaka.kiolauncher.assist.wake.LiteRtWakeWordModel
import io.github.oneandonlybaka.kiolauncher.assist.wake.WakeWord
import io.github.oneandonlybaka.kiolauncher.assist.wake.WakeWordDetector
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.DashboardUrl
import io.github.oneandonlybaka.kiolauncher.data.HomeAccess
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.data.Settings
import io.github.oneandonlybaka.kiolauncher.music.HaPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

enum class AssistPhase(val id: String) {
    Idle("idle"),
    /** Listening only for the wake word; nothing is shown. */
    WakeWord("wake_word"),
    Listening("listening"),
    Processing("processing"),
    Responding("responding"),
    Error("error"),
}

/** What went wrong, for a message in the user's language; [detail] is Home Assistant's own text if any. */
enum class AssistProblem { None, NoMicrophone, NoAddress, Plain, NoToken, Unreachable, BadCertificate, BadToken, NotUnderstood, Pipeline }

data class AssistState(
    val phase: AssistPhase = AssistPhase.Idle,
    val heard: String = "",
    val answer: String = "",
    val problem: AssistProblem = AssistProblem.None,
    val detail: String = "",
) {
    /** Whether the assistant has something to show. */
    val visible: Boolean get() = phase != AssistPhase.Idle && phase != AssistPhase.WakeWord
}

/**
 * Home Assistant's voice assistant on the tablet. The launcher only records and plays back;
 * recognising speech, understanding it and answering all happen in Home Assistant (Assist pipeline).
 *
 * Started by [trigger] (button, MQTT) or, if enabled, by the wake word. The tablet listens for that
 * itself and connects to Home Assistant only once it was spoken. With [WakeWord.HomeAssistant] the
 * microphone is streamed there continuously instead and Home Assistant does the detecting.
 */
class AssistController(
    context: Context,
    private val scope: CoroutineScope,
    private val settings: Settings,
    private val secrets: Secrets,
    private val locked: StateFlow<Boolean>,
    /**
     * The tablet itself is making itself heard: an announcement, an alarm, a timer. The assistant does not wait for its
     * word meanwhile, and Home Assistant cannot start it: what comes out of the tablet's own speaker is not somebody
     * speaking to it, and a message that has the tablet say a sentence must not be able to give it an order that way.
     */
    private val ownSound: StateFlow<Boolean>,
    /** The same without the fading and without delay, for a start that Home Assistant asks for. */
    private val soundsNow: () -> Boolean,
) {
    private val context = context.applicationContext
    private val audio = context.getSystemService(AudioManager::class.java)
    private val _state = MutableStateFlow(AssistState())
    val state: StateFlow<AssistState> = _state

    /** What is going on now, be it waiting for the wake word or a conversation. Changed under [sessionLock] only. */
    @Volatile private var session: Job? = null
    private val sessionLock = Any()

    /** Whether [session] is still waiting for the wake word, also while it connects for that. */
    @Volatile private var waiting = false
    @Volatile private var latest: Config? = null
    private var wakeLoop: Job? = null

    val hasMicrophone: Boolean
        get() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun start() {
        scope.launch { settings.config.collect { latest = it } }
        // A conversation that is open when the tablet begins to sound ends there, however it began: one opened by
        // Home Assistant a moment before an alarm's music would otherwise take the music for what was said.
        scope.launch {
            ownSound.collect { sounding ->
                if (sounding && !waiting) {
                    session?.cancelAndJoin()
                    _state.value = resting()
                }
            }
        }
        scope.launch {
            combine(settings.config, secrets.haToken, locked, ownSound) { config, token, isLocked, sounding ->
                val wanted =
                    config.assistEnabled && config.assistWakeWord && token.isNotEmpty() && (!isLocked || config.assistWhenLocked) && !sounding
                // The others only restart the waiting, so that it never goes on with an old word or address.
                wanted to listOf(config.assistEchoCancel, config.assistWakeWordModel, HomeAccess.of(config, token))
            }.distinctUntilChanged().collect { (wanted, _) ->
                wakeLoop?.cancelAndJoin()
                if (waiting) {
                    // Release the microphone, and stop a pipeline that waits for the wake word.
                    session?.cancelAndJoin()
                    if (!wanted) _state.value = AssistState()
                }
                wakeLoop = if (wanted) scope.launch { wakeWordLoop() } else null
            }
        }
    }

    /**
     * Starts listening right away. Returns false if the assistant is off or not allowed right now.
     * [remote]: asked for by Home Assistant, not by a touch; that is not followed while the tablet itself sounds.
     */
    fun trigger(remote: Boolean = false): Boolean {
        val config = latest ?: return false
        if (!config.assistEnabled) return false
        if (!allowedNow()) return false
        if (remote && (ownSound.value || soundsNow())) return false
        if (_state.value.visible && _state.value.phase != AssistPhase.Error) return true
        launchSession { converse(config) }
        return true
    }

    /** Whether the lock lets the assistant be used at this moment. */
    private fun allowedNow() = !locked.value || latest?.assistWhenLocked == true

    /** Stops listening or talking and puts the assistant away. */
    fun cancel() {
        val running = session
        scope.launch {
            running?.cancelAndJoin()
            _state.value = resting()
        }
    }

    /** What the assistant shows when nothing is going on: waiting for the wake word if that is switched on. */
    private fun resting() = AssistState(if (wakeLoop?.isActive == true) AssistPhase.WakeWord else AssistPhase.Idle)

    /** Replaces what is going on by [block]. To wait for the wake word only when nothing is going on. */
    private fun launchSession(toWait: Boolean = false, block: suspend () -> Unit) = synchronized(sessionLock) {
        val previous = session
        if (toWait && previous?.isActive == true) return
        waiting = toWait
        session = scope.launch {
            previous?.cancelAndJoin()
            block()
        }
    }

    /** Waits for the wake word again after every conversation, for as long as that is wanted. */
    private suspend fun wakeWordLoop() {
        var failures = 0
        while (scope.isActive) {
            // A conversation started by the button has the microphone; wait for it to finish.
            session?.join()
            val config = settings.config.first()
            var ok = true
            launchSession(toWait = true) {
                ok = if (config.assistWakeWordModel.onDevice) waitOnDevice(config) else converse(config, remoteWakeWord = true)
            }
            // Also ends when the button takes over; then the next round waits for that conversation.
            session?.join()
            failures = if (ok) 0 else failures + 1
            // No microphone, or Home Assistant not reachable or without a wake word engine:
            // try again, but not in a tight loop.
            if (!ok) delay((WAKE_RETRY_STEP_MS * failures).coerceAtMost(WAKE_RETRY_MAX_MS))
        }
    }

    /**
     * Listens for the wake word on the tablet and holds the conversation that follows. Nothing leaves
     * the tablet before the word was heard. Returns false if listening was not possible.
     */
    private suspend fun waitOnDevice(config: Config): Boolean {
        if (!hasMicrophone) return fail(AssistProblem.NoMicrophone, quiet = true)
        _state.value = AssistState(AssistPhase.WakeWord)
        val recording = Recording(context, scope, config.assistEchoCancel)
        try {
            val rest = withContext(Dispatchers.Default) { awaitWakeWord(recording, config.assistWakeWordModel) }
                ?: return fail(AssistProblem.NoMicrophone, quiet = true)
            Log.d(TAG, "wake word heard")
            waiting = false
            _state.value = AssistState(AssistPhase.Listening)
            // Not the settings from when the waiting began, which may be days ago.
            converse(settings.config.first(), called = Called(config.assistWakeWordModel, recording, rest))
            return true
        } finally {
            recording.close()
        }
    }

    /** Returns what was recorded after the wake word in the same piece, or null if the recording ended without it. */
    private suspend fun awaitWakeWord(recording: Recording, word: WakeWord): ByteArray? {
        val detector = try {
            WakeWordDetector(LiteRtWakeWordModel(context, word), word.cutoff)
        } catch (e: RuntimeException) {
            Log.w(TAG, "wake word model does not load", e)
            return null
        } catch (e: UnsatisfiedLinkError) {
            Log.w(TAG, "no wake word detection for this processor", e)
            return null
        }
        detector.use {
            for (chunk in recording.chunks) {
                val samples = ShortArray(chunk.size / Recording.BYTES_PER_SAMPLE, chunk::sample)
                val end = it.listen(samples)
                if (end >= 0) return chunk.copyOfRange(end * Recording.BYTES_PER_SAMPLE, chunk.size)
            }
        }
        return null
    }

    /** The assistant was called by [word]; [recording] goes on, and [rest] is what came before its next piece. */
    private class Called(val word: WakeWord, val recording: Recording, val rest: ByteArray)

    /**
     * One exchange, and further ones for as long as Home Assistant asks a question back.
     * Returns whether everything worked as far as the tablet is concerned.
     *
     * With [remoteWakeWord] Home Assistant first waits for its wake word; [called] is set when the
     * tablet has heard one.
     */
    private suspend fun converse(config: Config, remoteWakeWord: Boolean = false, called: Called? = null): Boolean {
        if (!hasMicrophone) return fail(AssistProblem.NoMicrophone, quiet = remoteWakeWord)
        val home = HomeAccess.of(config, secrets.haToken.value)
        val socket = try {
            HaSocket.connect(home)
        } catch (e: HaException) {
            Log.d(TAG, "no connection: ${e.failure} ${e.message}")
            called?.recording?.close()
            return fail(problemOf(e.failure), quiet = remoteWakeWord)
        }
        // The panel may have been locked while the connection was made.
        if (!allowedNow()) {
            socket.close()
            _state.value = resting()
            return true
        }
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).build())
            .build()
        var focused = false
        val duck = MusicDuck(HaPlayer(socket, config.playerEntity.trim()))
        var ducking: Job? = null
        try {
            var conversation: String? = null
            var first = true
            while (true) {
                val result = runPipeline(socket, home.url, config, remoteWakeWord && first, called.takeIf { first }, conversation) {
                    // Music gets quieter from the moment the assistant is addressed.
                    if (!focused) focused = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                    // Squeezelite ignores the audio focus; its volume is lowered through Home Assistant instead.
                    if (ducking == null) ducking = scope.launch { duck.lower() }
                }
                first = false
                if (result == null) return false
                if (!result.continueConversation) break
                conversation = result.conversationId
            }
            if (_state.value.phase != AssistPhase.Error) {
                // Leave the answer readable for a moment if nothing was spoken.
                if (_state.value.visible) delay(ANSWER_LINGER_MS)
                _state.value = resting()
            }
            return true
        } finally {
            if (focused) audio.abandonAudioFocusRequest(focus)
            // Also when the conversation was cancelled: the music must not stay quiet.
            withContext(NonCancellable) {
                ducking?.join()
                duck.restore()
            }
            socket.close()
        }
    }

    private fun problemOf(failure: HaFailure) = when (failure) {
        HaFailure.NoAddress -> AssistProblem.NoAddress
        HaFailure.Plain -> AssistProblem.Plain
        HaFailure.NoToken -> AssistProblem.NoToken
        HaFailure.Unreachable -> AssistProblem.Unreachable
        HaFailure.BadCertificate -> AssistProblem.BadCertificate
        HaFailure.BadToken -> AssistProblem.BadToken
    }

    /** Runs one pipeline to its end and plays what it says. Null if it failed; the failure is on show by then. */
    private suspend fun runPipeline(
        socket: HaSocket,
        base: String,
        config: Config,
        wakeWord: Boolean,
        called: Called?,
        conversation: String?,
        onAddressed: () -> Unit,
    ): AssistEvent.Answer? {
        _state.value = if (wakeWord) AssistState(AssistPhase.WakeWord) else AssistState(AssistPhase.Listening)
        if (!wakeWord) onAddressed()
        val events = startPipeline(socket, config, wakeWord, called?.word?.phrase, conversation)
        val run = PipelineRun(socket, config, wakeWord, called, onAddressed)
        try {
            for (message in events) {
                val event = AssistEvents.parse(message) ?: continue
                // Never the audio or the token; only which step the pipeline is at.
                Log.d(TAG, if (event is AssistEvent.Failed) "pipeline error ${event.code}: ${event.message}" else event.javaClass.simpleName)
                when (run.handle(event)) {
                    Step.Continue -> Unit
                    Step.Ended -> break
                    // The wake word pipeline simply ran out of time, or another device in the room was
                    // called by the same words and answers: not an error.
                    Step.RanOut -> return AssistEvent.Answer("", null, false)
                    Step.Failed -> return null
                }
            }
        } finally {
            run.microphone?.cancelAndJoin()
            socket.release(events)
        }
        val answer = run.answer
        if (answer == null) {
            // The connection went away in the middle.
            fail(AssistProblem.Unreachable, quiet = wakeWord && _state.value.phase == AssistPhase.WakeWord)
            return null
        }
        run.speech?.let { named ->
            // Not the address: it may carry the name of what was said.
            SpeechAddress.of(base, config.allowPlain, named)?.let { play(it) } ?: Log.d(TAG, "the spoken answer is at no address that is played")
        }
        return answer
    }

    private fun startPipeline(socket: HaSocket, config: Config, wakeWord: Boolean, phrase: String?, conversation: String?) =
        socket.command("assist_pipeline/run") {
            put("start_stage", if (wakeWord) "wake_word" else "stt")
            put("end_stage", "tts")
            putJsonObject("input") {
                put("sample_rate", Recording.SAMPLE_RATE)
                // 0: wait for the wake word for as long as the pipeline runs
                if (wakeWord) put("timeout", 0)
                // Lets Home Assistant answer only once when several devices heard it.
                phrase?.let { put("wake_word_phrase", it) }
            }
            if (config.assistPipeline.isNotBlank()) put("pipeline", config.assistPipeline)
            // Tells Home Assistant which room "the light" is in, and which device a spoken timer runs on.
            if (config.assistDevice.isNotEmpty()) put("device_id", config.assistDevice)
            conversation?.let { put("conversation_id", it) }
            put("timeout", if (wakeWord) WAKE_RUN_SECONDS else RUN_SECONDS)
        }

    /** How a pipeline goes on after one of its events. */
    private enum class Step { Continue, Ended, RanOut, Failed }

    /** What one pipeline has brought so far, and what each of its events does to the assistant. */
    private inner class PipelineRun(
        private val socket: HaSocket,
        private val config: Config,
        private val wakeWord: Boolean,
        private val called: Called?,
        private val onAddressed: () -> Unit,
    ) {
        var microphone: Job? = null
            private set
        var answer: AssistEvent.Answer? = null
            private set
        var speech: String? = null
            private set

        suspend fun handle(event: AssistEvent): Step {
            when (event) {
                is AssistEvent.RunStart -> event.handlerId?.let { id ->
                    microphone = scope.launch(Dispatchers.IO) { streamMicrophone(socket, id, config.assistEchoCancel, called) }
                }
                AssistEvent.WakeWordStart -> Unit
                AssistEvent.WakeWordDetected -> {
                    waiting = false
                    onAddressed()
                    _state.value = AssistState(AssistPhase.Listening)
                }
                AssistEvent.SttStart -> if (!wakeWord) _state.value = AssistState(AssistPhase.Listening)
                AssistEvent.SpeechEnded -> {
                    microphone?.cancelAndJoin()
                    _state.value = _state.value.copy(phase = AssistPhase.Processing)
                }
                is AssistEvent.Heard -> {
                    microphone?.cancelAndJoin()
                    _state.value = AssistState(AssistPhase.Processing, heard = event.text)
                }
                is AssistEvent.Answer -> {
                    answer = event
                    _state.value = _state.value.copy(phase = AssistPhase.Responding, answer = event.text)
                }
                is AssistEvent.Speech -> speech = event.url
                AssistEvent.RunEnd -> return Step.Ended
                is AssistEvent.Failed -> return failed(event)
            }
            return Step.Continue
        }

        private suspend fun failed(event: AssistEvent.Failed): Step {
            // Nothing more is sent while the error is on show.
            microphone?.cancelAndJoin()
            if (wakeWord && event.code in QUIET_CODES || event.code == ANSWERED_ELSEWHERE) return Step.RanOut
            fail(
                if (event.code in NOT_UNDERSTOOD_CODES) AssistProblem.NotUnderstood else AssistProblem.Pipeline,
                detail = event.message,
                quiet = wakeWord && _state.value.phase == AssistPhase.WakeWord,
            )
            return Step.Failed
        }
    }

    /**
     * Sends microphone audio until cancelled, then tells Home Assistant it is over. After a wake word
     * it goes on with the recording that heard it.
     */
    private suspend fun streamMicrophone(socket: HaSocket, handlerId: Int, echoCancel: Boolean, called: Called?) {
        val recording = called?.recording ?: Recording(context, scope, echoCancel)
        try {
            if (called != null && called.rest.isNotEmpty()) socket.sendAudio(handlerId, called.rest, called.rest.size)
            for (chunk in recording.chunks) {
                if (!socket.sendAudio(handlerId, chunk, chunk.size)) break
            }
        } finally {
            recording.close()
            // A frame with nothing but the handler id marks the end of the audio.
            socket.sendAudio(handlerId, ByteArray(0), 0)
        }
    }

    /** Plays the spoken answer and returns when it is over. */
    private suspend fun play(url: String) {
        val done = CompletableDeferred<Unit>()
        val player = MediaPlayer()
        try {
            withContext(Dispatchers.IO) {
                player.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                player.setDataSource(url)
                player.setOnCompletionListener { done.complete(Unit) }
                player.setOnErrorListener { _, _, _ -> done.complete(Unit) }
                player.prepare()
                player.start()
            }
            withTimeoutOrNull(SPEECH_LIMIT_MS) { done.await() }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            // Could not be played: the written answer stays on screen a little longer instead.
            delay(ANSWER_LINGER_MS)
        } finally {
            runCatching { player.stop() }
            player.release()
        }
    }

    private suspend fun fail(problem: AssistProblem, detail: String = "", quiet: Boolean = false): Boolean {
        if (quiet) {
            _state.value = resting()
            return false
        }
        _state.value = AssistState(AssistPhase.Error, heard = _state.value.heard, problem = problem, detail = detail)
        delay(ERROR_LINGER_MS)
        if (_state.value.phase == AssistPhase.Error) {
            _state.value = resting()
        }
        return false
    }

    companion object {
        private const val TAG = "KioAssist"
        private const val RUN_SECONDS = 60
        private const val WAKE_RUN_SECONDS = 3600
        private const val WAKE_RETRY_STEP_MS = 5_000L
        private const val WAKE_RETRY_MAX_MS = 60_000L
        private const val ANSWER_LINGER_MS = 3_500L
        private const val ERROR_LINGER_MS = 6_000L
        private const val SPEECH_LIMIT_MS = 120_000L
        private const val ANSWERED_ELSEWHERE = "duplicate_wake_up_detected"
        private val QUIET_CODES = setOf("timeout", "wake-word-timeout")
        private val NOT_UNDERSTOOD_CODES = setOf("stt-no-text-recognized", "stt-stream-failed")

        fun origin(url: String): String = DashboardUrl.origin(url)
    }
}
