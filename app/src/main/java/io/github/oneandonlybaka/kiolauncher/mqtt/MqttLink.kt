// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import android.os.Handler
import android.os.Looper
import com.hivemq.client.mqtt.MqttClient
import com.hivemq.client.mqtt.MqttGlobalPublishFilter
import com.hivemq.client.mqtt.datatypes.MqttQos
import com.hivemq.client.mqtt.MqttClientBuilderBase
import com.hivemq.client.mqtt.lifecycle.MqttClientDisconnectedContext
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient
import com.hivemq.client.mqtt.mqtt5.Mqtt5AsyncClient
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Everything needed to open the broker connection. A change means: reconnect. */
data class MqttParams(
    val host: String,
    val port: Int,
    val tls: Boolean,
    /** Fingerprint of an accepted certificate that Android does not know, or empty. */
    val certPin: String = "",
    val user: String,
    val password: String,
    val clientId: String,
    val willTopic: String,
    val subscriptions: List<String>,
)

/** Whether messages can be sent and arrive. */
val MqttStatus.connected: Boolean get() = this == MqttStatus.Connected || this == MqttStatus.ConnectedOld

sealed interface MqttStatus {
    /** No broker configured. */
    data object Off : MqttStatus
    data object Connecting : MqttStatus
    data object Connected : MqttStatus

    /**
     * Connected to a broker that speaks only MQTT 3. Everything works, but such a broker cannot be told
     * how long a message may be, so it would deliver one of any length.
     */
    data object ConnectedOld : MqttStatus

    /** Not tried: it would not be encrypted, and nobody has allowed that. */
    data object Unprotected : MqttStatus

    /**
     * Not connected; the client keeps retrying on its own.
     *
     * @param certificate set when the broker showed a certificate that Android does not know and
     *   nobody has accepted: its fingerprint, for the settings to offer.
     */
    data class Failed(val reason: String, val certificate: String? = null) : MqttStatus
}

/** The few things the launcher does with a connection, whichever version of MQTT it speaks. */
private interface Wire {
    fun connect()
    fun publish(topic: String, payload: ByteArray, retain: Boolean): CompletableFuture<*>
    fun subscribe(filters: List<String>, onMessage: (topic: String, payload: ByteArray, retained: Boolean) -> Unit)
    fun disconnect()
}

private class Wire5(private val client: Mqtt5AsyncClient) : Wire {
    override fun connect() {
        client.connectWith()
            .cleanStart(true)
            .keepAlive(MqttLink.KEEP_ALIVE_SECONDS)
            // The broker is told what the tablet takes, and delivers nothing longer: no command needs more,
            // and a message of many megabytes, retained, would otherwise arrive again with every connection.
            .restrictions().maximumPacketSize(MqttLink.MAX_PACKET_BYTES).applyRestrictions()
            .send()
    }

    override fun publish(topic: String, payload: ByteArray, retain: Boolean): CompletableFuture<*> =
        client.publishWith().topic(topic).payload(payload).qos(MqttQos.AT_LEAST_ONCE).retain(retain).send()

    override fun subscribe(filters: List<String>, onMessage: (String, ByteArray, Boolean) -> Unit) {
        client.publishes(MqttGlobalPublishFilter.ALL) { onMessage(it.topic.toString(), it.payloadAsBytes, it.isRetain) }
        for (filter in filters) client.subscribeWith().topicFilter(filter).qos(MqttQos.AT_LEAST_ONCE).send()
    }

    override fun disconnect() {
        client.disconnect()
    }
}

private class Wire3(private val client: Mqtt3AsyncClient) : Wire {
    override fun connect() {
        client.connectWith().cleanSession(true).keepAlive(MqttLink.KEEP_ALIVE_SECONDS).send()
    }

    override fun publish(topic: String, payload: ByteArray, retain: Boolean): CompletableFuture<*> =
        client.publishWith().topic(topic).payload(payload).qos(MqttQos.AT_LEAST_ONCE).retain(retain).send()

    override fun subscribe(filters: List<String>, onMessage: (String, ByteArray, Boolean) -> Unit) {
        client.publishes(MqttGlobalPublishFilter.ALL) { onMessage(it.topic.toString(), it.payloadAsBytes, it.isRetain) }
        for (filter in filters) client.subscribeWith().topicFilter(filter).qos(MqttQos.AT_LEAST_ONCE).send()
    }

    override fun disconnect() {
        client.disconnect()
    }
}

/**
 * One broker connection that comes back by itself. It speaks MQTT 5, where the tablet can say how long a
 * message may be; a broker that knows only MQTT 3 is spoken to in that.
 * Callbacks arrive on the MQTT client's threads; handlers must be quick and thread-safe.
 */
class MqttLink(
    private val onConnected: () -> Unit,
    /** [retained]: kept by the broker from some earlier time, not sent just now. */
    private val onMessage: (topic: String, payload: String, retained: Boolean) -> Unit,
) {
    private val _status = MutableStateFlow<MqttStatus>(MqttStatus.Off)
    val status: StateFlow<MqttStatus> = _status

    private val timer = Handler(Looper.getMainLooper())
    private var params: MqttParams? = null
    @Volatile private var wire: Wire? = null

    /** Tries in vain since the last connection, for the pause before the next one. */
    private var attempts = 0

    /** The next try speaks MQTT 3: the one before, in MQTT 5, got no connection. */
    private var old = false

    /** This broker has taken MQTT 5 since the settings were made: whatever fails later, it is not the version. */
    private var spoke5 = false

    /**
     * Connects with [newParams], or disconnects if null and says [without] it as the status. Does nothing if unchanged. What is
     * retained under [retired] is removed first, over the connection there is until now, and the
     * tablet is reported as offline there: the last will only comes when a connection breaks.
     */
    @Synchronized
    fun configure(newParams: MqttParams?, retired: List<String> = emptyList(), without: MqttStatus = MqttStatus.Off) {
        if (newParams == params) {
            if (newParams == null) _status.value = without
            return
        }
        val left = params?.takeIf { _status.value.connected }?.let { farewell(it.willTopic, retired) }.orEmpty()
        params = newParams
        val parted = wire?.let { part(it, left) }
        wire = null
        attempts = 0
        old = false
        spoke5 = false
        if (newParams == null) {
            _status.value = without
            return
        }
        _status.value = MqttStatus.Connecting
        if (parted == null) {
            attempt(newParams)
        } else {
            // Both use the same client id: the broker would drop the old connection for the new one.
            parted.whenComplete { _, _ -> attempt(newParams) }
        }
    }

    /** One try to connect with [wanted], if that is still what is wanted. */
    @Synchronized
    private fun attempt(wanted: MqttParams) {
        // The settings may have changed meanwhile: the password must not go to the old broker, or go without encryption, once more.
        if (params !== wanted) return
        // An address the library refuses must neither end the launcher nor leave "connecting" standing for ever.
        runCatching {
            val created = build(wanted, old)
            wire = created
            created.connect()
        }.onFailure {
            wire = null
            _status.value = MqttStatus.Failed(it.message ?: it.javaClass.simpleName)
        }
    }

    /** Leaves [last] on the broker, topic by topic, and disconnects [old] once that is confirmed, or after a while. */
    private fun part(old: Wire, last: Map<String, String>): CompletableFuture<Void> {
        val sent = last.map { (topic, payload) -> old.publish(topic, payload.toByteArray(), retain = true) }
        val parted = CompletableFuture<Void>()
        CompletableFuture.allOf(*sent.toTypedArray()).whenComplete { _, _ -> parted.complete(null) }
        // CompletableFuture has a timeout of its own only from Android 12 on.
        if (sent.isNotEmpty()) timer.postDelayed({ parted.complete(null) }, PARTING_MS)
        return parted.thenRun { runCatching { old.disconnect() } }
    }

    /**
     * Publishes if connected; returns false if there is no connection right now. Not while [configure] leaves a
     * broker, or an "online" could follow the farewell and stay there.
     */
    @Synchronized
    fun publish(topic: String, payload: String, retain: Boolean): Boolean {
        val current = wire ?: return false
        if (!_status.value.connected) return false
        current.publish(topic, payload.toByteArray(Charsets.UTF_8), retain)
        return true
    }

    private fun build(params: MqttParams, old: Boolean): Wire {
        lateinit var self: Wire
        val unknownCertificate = AtomicReference<String?>()
        var wasConnected = false
        val connected: () -> Unit = {
            // Decided and noted in one step: settings that change at this moment must not inherit what this connection found.
            val current = synchronized(this) {
                (wire === self).also {
                    if (it) {
                        attempts = 0
                        if (!old) spoke5 = true
                        _status.value = if (old) MqttStatus.ConnectedOld else MqttStatus.Connected
                    }
                }
            }
            if (!current) {
                // Superseded by a newer configuration: this connection may be one that is no longer allowed.
                runCatching { self.disconnect() }
            } else {
                wasConnected = true
                // Clean session: subscriptions and the receiver are gone after every reconnect.
                self.subscribe(params.subscriptions) { topic, payload, retained ->
                    // No command is anywhere near this long. A broker spoken to in MQTT 5 has not sent it at all.
                    if (payload.size <= MAX_PACKET_BYTES) onMessage(topic, String(payload, Charsets.UTF_8), retained)
                }
                onConnected()
            }
        }
        val disconnected = { context: MqttClientDisconnectedContext ->
            // The library does not come back by itself: every try is a new client, made from the settings of that moment.
            context.reconnector.reconnect(false)
            if (wire === self) {
                val cause = context.cause
                _status.value = MqttStatus.Failed(cause.message ?: cause.javaClass.simpleName, unknownCertificate.getAndSet(null))
                val pause = synchronized(this) {
                    // A broker that knows only MQTT 3 ends a connection begun in MQTT 5, each in its own way. So the two
                    // take turns until one gets through; after a connection that was lost, MQTT 5 is tried first again.
                    // Not where the broker was not reached at all, or has spoken MQTT 5 before: a tablet whose network
                    // comes back would otherwise stay with the older version, and without its limit for long messages.
                    this.old = !wasConnected && !old && !spoke5 && !unreached(cause)
                    reconnectDelayMs(attempts++)
                }
                timer.postDelayed({ if (wire === self) attempt(params) }, pause)
            }
        }
        self = if (old) {
            val builder = shared(MqttClient.builder().useMqttVersion3(), params, unknownCertificate, connected, disconnected)
                .willPublish().topic(params.willTopic).payload(Topics.OFFLINE.toByteArray()).qos(MqttQos.AT_LEAST_ONCE).retain(true).applyWillPublish()
            if (params.user.isNotEmpty()) {
                builder.simpleAuth().username(params.user).password(params.password.toByteArray(Charsets.UTF_8)).applySimpleAuth()
            }
            Wire3(builder.buildAsync())
        } else {
            val builder = shared(MqttClient.builder().useMqttVersion5(), params, unknownCertificate, connected, disconnected)
                .willPublish().topic(params.willTopic).payload(Topics.OFFLINE.toByteArray()).qos(MqttQos.AT_LEAST_ONCE).retain(true).applyWillPublish()
            if (params.user.isNotEmpty()) {
                builder.simpleAuth().username(params.user).password(params.password.toByteArray(Charsets.UTF_8)).applySimpleAuth()
            }
            Wire5(builder.buildAsync())
        }
        return self
    }

    /** Whether [cause] says that no connection to the broker's port came about, which no other version of MQTT would mend. */
    private fun unreached(cause: Throwable): Boolean = generateSequence(cause) { it.cause }.take(MAX_CAUSES).any {
        it is java.net.ConnectException || it is java.net.UnknownHostException || it is java.net.NoRouteToHostException ||
            it is java.net.SocketTimeoutException || it is java.nio.channels.UnresolvedAddressException
    }

    /** What both versions of MQTT are told alike: where the broker is, what to trust, and whom to tell what happens. */
    private fun <B : MqttClientBuilderBase<B>> shared(
        builder: B,
        params: MqttParams,
        unknownCertificate: AtomicReference<String?>,
        connected: () -> Unit,
        disconnected: (MqttClientDisconnectedContext) -> Unit,
    ): B {
        val based = builder
            .identifier(params.clientId)
            .serverHost(params.host)
            .serverPort(params.port)
            .addConnectedListener { connected() }
            .addDisconnectedListener { disconnected(it) }
        return if (params.tls) useTls(based, params.certPin, onUnknownCertificate = unknownCertificate::set) else based
    }

    /** Trusts what Android trusts and the certificate with the fingerprint [certPin], if there is one. */
    private fun <B : MqttClientBuilderBase<B>> useTls(builder: B, certPin: String, onUnknownCertificate: (String) -> Unit): B {
        val names = HttpsURLConnection.getDefaultHostnameVerifier()
        return builder.sslConfig()
            // Older Android versions would still offer 1.0 and 1.1.
            .protocols(TLS_VERSIONS)
            .trustManagerFactory(CertPin.trust(certPin, onUnknownCertificate))
            // An accepted certificate is accepted for this broker whatever name it carries;
            // home-made ones rarely carry the address the tablet uses.
            .hostnameVerifier { host, session ->
                val leaf = runCatching { session.peerCertificates.firstOrNull()?.encoded }.getOrNull()
                (leaf != null && CertPin.matches(certPin, leaf)) || names.verify(host, session)
            }
            .applySslConfig()
    }

    companion object {
        /**
         * What stays retained on a broker the tablet leaves: "offline", and nothing under the [retired] topics.
         * An empty text removes what is retained.
         */
        fun farewell(availability: String, retired: List<String>): Map<String, String> =
            mapOf(availability to Topics.OFFLINE) + retired.associateWith { "" }

        internal const val KEEP_ALIVE_SECONDS = 30

        /** The longest message the tablet takes. The settings as a whole, the longest there is, stay far below. */
        internal const val MAX_PACKET_BYTES = 64 * 1024
        private const val MAX_CAUSES = 8
        private const val PARTING_MS = 3_000L
        private val TLS_VERSIONS = listOf("TLSv1.3", "TLSv1.2")
        private const val RECONNECT_FIRST_MS = 1_000L
        private const val RECONNECT_MAX_MS = 30_000L

        /** How long to wait before trying again after [attempts] tries in vain: twice as long each time, up to half a minute. */
        fun reconnectDelayMs(attempts: Int): Long =
            if (attempts >= 5) RECONNECT_MAX_MS else (RECONNECT_FIRST_MS shl attempts.coerceAtLeast(0)).coerceAtMost(RECONNECT_MAX_MS)
    }
}
