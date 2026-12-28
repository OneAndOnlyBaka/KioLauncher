// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import android.os.Handler
import android.os.Looper
import com.hivemq.client.mqtt.MqttClient
import com.hivemq.client.mqtt.MqttGlobalPublishFilter
import com.hivemq.client.mqtt.datatypes.MqttQos
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient
import com.hivemq.client.mqtt.mqtt3.Mqtt3ClientBuilder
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

sealed interface MqttStatus {
    /** No broker configured. */
    data object Off : MqttStatus
    data object Connecting : MqttStatus
    data object Connected : MqttStatus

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

/**
 * One broker connection that reconnects by itself.
 * Callbacks arrive on the MQTT client's threads; handlers must be quick and thread-safe.
 */
class MqttLink(
    private val onConnected: () -> Unit,
    private val onMessage: (topic: String, payload: String) -> Unit,
) {
    private val _status = MutableStateFlow<MqttStatus>(MqttStatus.Off)
    val status: StateFlow<MqttStatus> = _status

    private val timer = Handler(Looper.getMainLooper())
    private var params: MqttParams? = null
    @Volatile private var client: Mqtt3AsyncClient? = null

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
        val left = params?.takeIf { _status.value == MqttStatus.Connected }?.let { farewell(it.willTopic, retired) }.orEmpty()
        params = newParams
        val parted = client?.let { part(it, left) }
        client = null
        if (newParams == null) {
            _status.value = without
            return
        }
        _status.value = MqttStatus.Connecting
        val created = build(newParams)
        client = created
        val connect = { created.connectWith().cleanSession(true).keepAlive(KEEP_ALIVE_SECONDS).send() }
        if (parted == null) {
            connect()
        } else {
            // Both use the same client id: the broker would drop the old connection for the new one.
            parted.whenComplete { _, _ -> if (client === created) connect() }
        }
    }

    /** Leaves [last] on the broker, topic by topic, and disconnects [old] once that is confirmed, or after a while. */
    private fun part(old: Mqtt3AsyncClient, last: Map<String, String>): CompletableFuture<Void> {
        val sent = last.map { (topic, payload) ->
            old.publishWith().topic(topic).payload(payload.toByteArray()).qos(MqttQos.AT_LEAST_ONCE).retain(true).send()
        }
        val parted = CompletableFuture<Void>()
        CompletableFuture.allOf(*sent.toTypedArray()).whenComplete { _, _ -> parted.complete(null) }
        // CompletableFuture has a timeout of its own only from Android 12 on.
        if (sent.isNotEmpty()) timer.postDelayed({ parted.complete(null) }, PARTING_MS)
        return parted.thenRun { runCatching { old.disconnect() } }
    }

    /** Publishes if connected; returns false if there is no connection right now. */
    fun publish(topic: String, payload: String, retain: Boolean): Boolean {
        val current = client ?: return false
        if (_status.value != MqttStatus.Connected) return false
        current.publishWith()
            .topic(topic)
            .payload(payload.toByteArray(Charsets.UTF_8))
            .qos(MqttQos.AT_LEAST_ONCE)
            .retain(retain)
            .send()
        return true
    }

    private fun build(params: MqttParams): Mqtt3AsyncClient {
        lateinit var self: Mqtt3AsyncClient
        val unknownCertificate = AtomicReference<String?>()
        val builder = MqttClient.builder()
            .useMqttVersion3()
            .identifier(params.clientId)
            .serverHost(params.host)
            .serverPort(params.port)
            .willPublish()
            .topic(params.willTopic)
            .payload(Topics.OFFLINE.toByteArray())
            .qos(MqttQos.AT_LEAST_ONCE)
            .retain(true)
            .applyWillPublish()
            .addConnectedListener {
                if (client !== self) {
                    // Superseded by a newer configuration: this connection may be one that is no longer allowed.
                    runCatching { self.disconnect() }
                    return@addConnectedListener
                }
                _status.value = MqttStatus.Connected
                subscribe(self, params.subscriptions)
                onConnected()
            }
            .addDisconnectedListener { context ->
                if (client !== self) {
                    context.reconnector.reconnect(false)
                    return@addDisconnectedListener
                }
                // Left on, the library would keep the subscriptions of the lost connection and add those
                // of [subscribe]: after each reconnect every command would be carried out once more.
                context.reconnector.resubscribeIfSessionExpired(false)
                // The library would reconnect by itself without asking again. Meanwhile the settings may have
                // changed, and then the password must not go to the old broker, or go without encryption, once more.
                val due = CompletableFuture<Unit>()
                timer.postDelayed({ due.complete(Unit) }, reconnectDelayMs(context.reconnector.attempts))
                context.reconnector.reconnectWhen(due) { _, _ -> if (client !== self) context.reconnector.reconnect(false) }
                val cause = context.cause
                _status.value = MqttStatus.Failed(cause.message ?: cause.javaClass.simpleName, unknownCertificate.getAndSet(null))
            }
        if (params.tls) useTls(builder, params.certPin, onUnknownCertificate = unknownCertificate::set)
        if (params.user.isNotEmpty()) {
            builder.simpleAuth()
                .username(params.user)
                .password(params.password.toByteArray(Charsets.UTF_8))
                .applySimpleAuth()
        }
        self = builder.buildAsync()
        return self
    }

    /** Clean session: subscriptions and the receiver are gone after every reconnect. */
    private fun subscribe(client: Mqtt3AsyncClient, filters: List<String>) {
        client.publishes(MqttGlobalPublishFilter.ALL) { message ->
            onMessage(message.topic.toString(), String(message.payloadAsBytes, Charsets.UTF_8))
        }
        for (filter in filters) {
            client.subscribeWith()
                .topicFilter(filter)
                .qos(MqttQos.AT_LEAST_ONCE)
                .send()
        }
    }

    /** Trusts what Android trusts and the certificate with the fingerprint [certPin], if there is one. */
    private fun useTls(builder: Mqtt3ClientBuilder, certPin: String, onUnknownCertificate: (String) -> Unit) {
        val names = HttpsURLConnection.getDefaultHostnameVerifier()
        builder.sslConfig()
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

        private const val KEEP_ALIVE_SECONDS = 30
        private const val PARTING_MS = 3_000L
        private val TLS_VERSIONS = listOf("TLSv1.3", "TLSv1.2")
        private const val RECONNECT_FIRST_MS = 1_000L
        private const val RECONNECT_MAX_MS = 30_000L

        /** How long to wait before trying again after [attempts] tries in vain: twice as long each time, up to half a minute. */
        fun reconnectDelayMs(attempts: Int): Long =
            if (attempts >= 5) RECONNECT_MAX_MS else (RECONNECT_FIRST_MS shl attempts.coerceAtLeast(0)).coerceAtMost(RECONNECT_MAX_MS)
    }
}
