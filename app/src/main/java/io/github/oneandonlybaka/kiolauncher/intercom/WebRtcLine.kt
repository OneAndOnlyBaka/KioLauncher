// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.intercom

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import io.github.oneandonlybaka.kiolauncher.media.Tile
import io.github.oneandonlybaka.kiolauncher.assist.HaSocket
import io.github.oneandonlybaka.kiolauncher.data.text
import io.github.oneandonlybaka.kiolauncher.media.HaMedia
import io.github.oneandonlybaka.kiolauncher.media.IceServers
import io.github.oneandonlybaka.kiolauncher.media.ask
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.Logging
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.RtpTransceiver.RtpTransceiverDirection
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule

/**
 * Speaks over WebRTC: with a door through its camera in Home Assistant, with another panel directly. A library does
 * that and not the system's web view, which plays the cameras: only the library takes the tablet's own loudspeaker out
 * of what the microphone hears, on tablets whose own echo canceller does nothing.
 */
class WebRtcLine(context: Context, private val media: HaMedia) : TalkLine {
    private val context = context.applicationContext
    private val audio = this.context.getSystemService(AudioManager::class.java)

    /** What the cameras show while one speaks through them, by [Partner.connection]. */
    private val pictures = MutableStateFlow<Map<String, TalkPicture>>(emptyMap())

    /** Waits for the conversation to bring its picture. */
    fun tile(who: Partner) = Tile("talk:${who.connection}", who.name) { context, _, show -> pictures.mapNotNull { it[who.connection] }.first().show(context, show) }

    private val hasMicrophone get() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    override suspend fun talk(
        partner: Partner,
        gate: StateFlow<Gate>,
        received: ReceiveChannel<TalkDescription>,
        send: (TalkDescription) -> Unit,
        onSound: (TalkSound) -> Unit,
    ): Unit = withContext(Dispatchers.Default) {
        if (!available) throw IOException("no library for this processor")
        withEngine { engine ->
            val camera = partner.camera
            if (camera != null) throughCamera(engine, partner.connection, camera, mayTalk = partner.speaker == null, gate, onSound) else withPanel(engine, partner.outgoing, gate, received, send, onSound)
        }
    }

    /** Who was called makes the offer, who called answers it: the microphone there was opened by a touch as well. */
    private suspend fun withPanel(
        engine: Engine,
        caller: Boolean,
        gate: StateFlow<Gate>,
        received: ReceiveChannel<TalkDescription>,
        send: (TalkDescription) -> Unit,
        onSound: (TalkSound) -> Unit,
    ): Nothing = Session(engine, PeerConnection.RTCConfiguration(emptyList()), speaking = hasMicrophone, picture = null).use { session ->
        if (caller) {
            session.take(SessionDescription.Type.OFFER, received.receive().sdp)
            send(TalkDescription(TalkDescription.Kind.Answer, session.describe(SessionDescription.Type.ANSWER)))
        } else {
            session.prepare(video = false)
            send(TalkDescription(TalkDescription.Kind.Offer, session.describe(SessionDescription.Type.OFFER)))
            session.take(SessionDescription.Type.ANSWER, received.receive().sdp)
        }
        session.hold(gate, onSound)
    }

    private suspend fun throughCamera(engine: Engine, id: String, entity: String, mayTalk: Boolean, gate: StateFlow<Gate>, onSound: (TalkSound) -> Unit): Nothing {
        val socket = media.connect()
        try {
            val abilities = socket.ask("camera/capabilities", entity)
            val live = (abilities["frontend_stream_types"] as? JsonArray).orEmpty().any { (it as? JsonPrimitive)?.content == "web_rtc" }
            if (!live) {
                // Its picture goes on as before; there is only no sound to it.
                onSound(TalkSound.None)
                awaitCancellation()
            }
            val speaking = (abilities["two_way_audio"] as? JsonPrimitive)?.booleanOrNull == true && mayTalk && hasMicrophone
            val client = socket.ask("camera/webrtc/get_client_config", entity)
            val picture = TalkPicture(engine.egl.eglBaseContext)
            try {
                Session(engine, configuration(IceServers.needed(client["configuration"])), speaking, picture).use { session ->
                    session.prepare(video = true)
                    client.text("dataChannel")?.let(session::addDataChannel)
                    pictures.update { it + (id to picture) }
                    coroutineScope {
                        launch { agree(socket, entity, session) }
                        session.hold(gate, onSound)
                    }
                }
            } finally {
                pictures.update { it - id }
            }
        } finally {
            socket.close()
        }
    }

    /** Offers the camera the conversation through Home Assistant, and passes on what comes back until it is over. */
    private suspend fun agree(socket: HaSocket, entity: String, session: Session) {
        val offer = session.describe(SessionDescription.Type.OFFER)
        val answers = socket.command("camera/webrtc/offer") {
            put("entity_id", entity)
            put("offer", offer)
        }
        for (answer in answers) {
            if ((answer["success"] as? JsonPrimitive)?.content == "false") throw IOException("offer refused")
            val event = answer["event"] as? JsonObject ?: continue
            when (event.text("type")) {
                "answer" -> session.take(SessionDescription.Type.ANSWER, event.text("answer").orEmpty())
                "candidate" -> (event["candidate"] as? JsonObject)?.let(session::addCandidate)
                "error" -> throw IOException("the camera refused")
            }
        }
        throw IOException("Home Assistant is gone")
    }

    private fun configuration(given: JsonObject): PeerConnection.RTCConfiguration {
        val servers = (given["iceServers"] as? JsonArray).orEmpty().mapNotNull { server ->
            val fields = server as? JsonObject ?: return@mapNotNull null
            val urls = (fields["urls"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
            if (urls.isEmpty()) return@mapNotNull null
            PeerConnection.IceServer.builder(urls).setUsername(fields.text("username").orEmpty()).setPassword(fields.text("credential").orEmpty()).createIceServer()
        }
        return PeerConnection.RTCConfiguration(servers)
    }

    /**
     * What all connections share: one microphone, and one loudspeaker that plays them mixed. It has to be shared, as the
     * library takes out of the microphone only what it has played itself.
     */
    private inner class Engine {
        val egl: EglBase = EglBase.create()
        private val module = JavaAudioDeviceModule.builder(context)
            .setUseHardwareAcousticEchoCanceler(false)
            .setUseHardwareNoiseSuppressor(false)
            .setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
            .createAudioDeviceModule()
        val factory: PeerConnectionFactory = PeerConnectionFactory.builder()
            .setAudioDeviceModule(module)
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
            .createPeerConnectionFactory()
        private val speech = lazy { factory.createAudioSource(SPEECH) }
        private val modeBefore = audio.mode
        var users = 0

        init {
            audio.mode = AudioManager.MODE_IN_COMMUNICATION
            loud(true)
        }

        fun microphone(): AudioTrack = factory.createAudioTrack("microphone-${UUID.randomUUID()}", speech.value)

        /** After the connections: the library ends the launcher over the other order. */
        fun close() {
            if (speech.isInitialized()) speech.value.dispose()
            factory.dispose()
            module.release()
            egl.release()
            loud(false)
            audio.mode = modeBefore
        }
    }

    private val engineLock = Any()
    private var engine: Engine? = null

    /** The engine is there from the first connection to the last. */
    private suspend fun <T> withEngine(block: suspend (Engine) -> T): T {
        val shared = synchronized(engineLock) { (engine ?: Engine().also { engine = it }).also { it.users++ } }
        try {
            return block(shared)
        } finally {
            synchronized(engineLock) {
                if (--shared.users == 0) {
                    engine = null
                    shared.close()
                }
            }
        }
    }

    /** One connection with everything that belongs to it. Without [speaking] the microphone is never touched. */
    private inner class Session(
        engine: Engine,
        configuration: PeerConnection.RTCConfiguration,
        private val speaking: Boolean,
        private val picture: TalkPicture?,
    ) : PeerConnection.Observer {
        private val gathered = CompletableDeferred<Unit>()
        private val connected = CompletableDeferred<Unit>()
        private val lost = CompletableDeferred<Nothing>()
        private val early = ArrayList<IceCandidate>()
        private var agreed = false

        /** The voice of the other side, once there is one. */
        private val voice = MutableStateFlow<AudioTrack?>(null)
        private val microphone: AudioTrack? = if (speaking) engine.microphone().also { it.setEnabled(false) } else null
        private val connection: PeerConnection = run {
            configuration.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            engine.factory.createPeerConnection(configuration, this) ?: throw IOException("no connection to be had")
        }

        suspend fun <T> use(block: suspend (Session) -> T): T {
            try {
                return block(this)
            } finally {
                connection.dispose()
                microphone?.dispose()
            }
        }

        /** What this side wants to hear, see and say, for an offer. */
        fun prepare(video: Boolean) {
            if (video) connection.addTransceiver(MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO, receiving)
            if (microphone != null) connection.addTransceiver(microphone) else connection.addTransceiver(MediaStreamTrack.MediaType.MEDIA_TYPE_AUDIO, receiving)
        }

        fun addDataChannel(name: String) {
            connection.createDataChannel(name, DataChannel.Init())
        }

        /** This side's part, complete with the addresses it can be reached at. */
        suspend fun describe(type: SessionDescription.Type): String {
            if (type == SessionDescription.Type.ANSWER && microphone != null) connection.addTrack(microphone)
            val made = CompletableDeferred<SessionDescription>()
            val observer = object : Done() {
                override fun onCreateSuccess(description: SessionDescription) { made.complete(description) }
                override fun onCreateFailure(error: String?) { made.completeExceptionally(IOException("no description")) }
            }
            if (type == SessionDescription.Type.OFFER) connection.createOffer(observer, MediaConstraints()) else connection.createAnswer(observer, MediaConstraints())
            val description = made.await()
            Done().also { connection.setLocalDescription(it, description) }.await()
            // A relay that does not answer must not hold up what works without it.
            withTimeoutOrNull(GATHER_LIMIT_MS) { gathered.await() }
            return connection.localDescription?.description ?: throw IOException("no description")
        }

        suspend fun take(type: SessionDescription.Type, sdp: String) {
            Done().also { connection.setRemoteDescription(it, SessionDescription(type, sdp)) }.await()
            synchronized(early) {
                agreed = true
                early.forEach(connection::addIceCandidate)
                early.clear()
            }
        }

        fun addCandidate(candidate: JsonObject) {
            val line = (candidate["sdpMLineIndex"] as? JsonPrimitive)?.intOrNull ?: 0
            val parsed = IceCandidate(candidate.text("sdpMid").orEmpty(), line, candidate.text("candidate").orEmpty())
            synchronized(early) { if (agreed) connection.addIceCandidate(parsed) else early.add(parsed) }
        }

        /** Speaks and listens until the connection is lost. */
        suspend fun hold(gate: StateFlow<Gate>, onSound: (TalkSound) -> Unit): Nothing = coroutineScope {
            launch { gate.collect { microphone?.setEnabled(it.microphone) } }
            launch { combine(gate, voice.filterNotNull()) { open, voice -> voice.setVolume(if (open.speaker) 1.0 else 0.0) }.collect() }
            launch {
                connected.await()
                onSound(if (speaking) TalkSound.Both else TalkSound.ListenOnly)
            }
            lost.await()
        }

        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
            when (state) {
                PeerConnection.IceConnectionState.CONNECTED, PeerConnection.IceConnectionState.COMPLETED -> connected.complete(Unit)
                PeerConnection.IceConnectionState.FAILED -> lost.completeExceptionally(IOException("the connection broke off"))
                else -> Unit
            }
        }

        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {
            if (state == PeerConnection.IceGatheringState.COMPLETE) gathered.complete(Unit)
        }

        override fun onAddTrack(receiver: RtpReceiver, streams: Array<out MediaStream>) {
            val track = receiver.track()
            if (track is VideoTrack && picture != null) track.addSink(picture)
            if (track is AudioTrack) voice.value = track
        }

        override fun onSignalingChange(state: PeerConnection.SignalingState) = Unit
        override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
        override fun onIceCandidate(candidate: IceCandidate) = Unit
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) = Unit
        override fun onAddStream(stream: MediaStream) = Unit
        override fun onRemoveStream(stream: MediaStream) = Unit
        override fun onDataChannel(channel: DataChannel) = Unit
        override fun onRenegotiationNeeded() = Unit
    }

    /** A tablet has no earpiece, but Android may think of one, or of headphones it once knew. */
    private fun loud(on: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (!on) return audio.clearCommunicationDevice()
            audio.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.let(audio::setCommunicationDevice)
        } else {
            @Suppress("DEPRECATION")
            audio.isSpeakerphoneOn = on
        }
    }

    private open class Done : SdpObserver {
        private val done = CompletableDeferred<Unit>()
        suspend fun await() = done.await()
        override fun onCreateSuccess(description: SessionDescription) = Unit
        override fun onCreateFailure(error: String?) = Unit
        override fun onSetSuccess() { done.complete(Unit) }

        /** Its text would name addresses. */
        override fun onSetFailure(error: String?) { done.completeExceptionally(IOException("a description that does not fit")) }
    }

    /** Whether the library is there for this tablet's processor; loads it the first time. */
    val available: Boolean by lazy {
        try {
            // The library would write the tablet's address to the system's log.
            val silent = PeerConnectionFactory.InitializationOptions.builder(this.context).setInjectableLogger({ _, _, _ -> }, Logging.Severity.LS_NONE)
            PeerConnectionFactory.initialize(silent.createInitializationOptions())
            true
        } catch (e: UnsatisfiedLinkError) {
            false
        }
    }

    private companion object {
        const val GATHER_LIMIT_MS = 3_000L
        val receiving get() = RtpTransceiver.RtpTransceiverInit(RtpTransceiverDirection.RECV_ONLY)

        /**
         * What makes speech out of what the microphone hears, above all without what the loudspeaker plays. Without raising
         * the level by itself: in a quiet room that raises what is left of the echo first.
         */
        val SPEECH = MediaConstraints().apply {
            for (name in listOf("googEchoCancellation", "googNoiseSuppression", "googHighpassFilter")) {
                mandatory.add(MediaConstraints.KeyValuePair(name, "true"))
            }
            mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "false"))
        }
    }
}
