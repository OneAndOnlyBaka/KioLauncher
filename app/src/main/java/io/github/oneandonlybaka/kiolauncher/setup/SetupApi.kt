// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import io.github.oneandonlybaka.kiolauncher.backup.Backup
import io.github.oneandonlybaka.kiolauncher.backup.Forgotten
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.textOrNull
import io.github.oneandonlybaka.kiolauncher.data.text
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * The setup page for a program: Home Assistant's integration sets a tablet up over it, described in
 * `docs/openapi/setup-v1.yaml`. It is there only while the page is, and whoever uses it has to pair by code first
 * ([Pairing]) and then shows a token with every request. It can do what the page can, by the same rules
 * ([SetupForm]), and as little: passwords and the pattern cannot be read.
 */
internal class SetupApi(private val tablet: Tablet, private val clock: () -> Long) {
    /** What the interface asks of the launcher. */
    interface Tablet {
        /** Somebody was let in with this code. */
        fun paired(code: String)

        /** What this tablet is and has. */
        fun about(): JsonObject

        /** How the connections stand. */
        fun status(): JsonObject

        /** Whether Home Assistant lets the tablet in; asks it, which may take a while. */
        fun homeAssistant(): String

        fun config(): Config
        fun offer(): SetupOffer

        /** Names of the passwords and tokens that are stored. */
        fun storedSecrets(): Set<String>

        /** Stores what [change] makes of the settings, unless that has errors. */
        fun change(change: (Config) -> SetupForm.Result): Stored

        /** Topic and key for signing, after making a new one if [renew]; null without a key. */
        fun signature(renew: Boolean): Pair<String, String>?

        /** Null if [source] was taken, or why not. */
        fun photos(source: String, stillPaired: () -> Boolean): String?

        /** The names of settings that could not be used; null if the page went off before it began. */
        fun restore(content: Backup.Content, replaces: Boolean, stillPaired: () -> Boolean): List<String>?
    }

    /** @param dropped the names of the secrets that had to go because their server changed. */
    class Stored(val errors: Set<String>, val dropped: Set<String>)

    /** @param off whether the page goes off once this was sent. */
    class Reply(val status: Int, val body: JsonObject, val off: Boolean = false)

    /** Null while the page is off. */
    private var pairing: Pairing? = null
    private var token: String? = null
    private var since = 0L

    /** Lets somebody pair with the code of [fresh], and nobody else in any more. */
    @Synchronized
    fun open(fresh: Pairing) {
        pairing = fresh
        token = null
    }

    @Synchronized
    fun close() {
        pairing = null
        token = null
    }

    @Synchronized
    private fun current() = pairing

    /** False if the page was switched off, or off and on again, while [of] was being answered. */
    @Synchronized
    private fun letIn(of: Pairing, with: String): Boolean = (pairing === of).also {
        if (it) {
            token = with
            since = clock()
        }
    }

    /** Good for half an hour: a program that asks again and again must not keep the page on for ever. */
    @Synchronized
    private fun token() = token?.takeIf { clock() - since < MAX_PAIRED_NANOS }

    fun isPaired(request: HttpRequest): Boolean {
        val shown = request.headers["authorization"]?.takeIf { it.startsWith(BEARER) }?.substring(BEARER.length) ?: return false
        return token()?.let { MessageDigest.isEqual(it.toByteArray(), shown.toByteArray()) } == true
    }

    /**
     * @param fingerprint that of the certificate this request came in with.
     * @param uploaded whether that is one somebody uploaded, so that others may have its key.
     */
    fun answer(request: HttpRequest, fingerprint: String, uploaded: Boolean): Reply {
        val pairing = current() ?: return problem(NOT_FOUND, "path")
        // Browsers name the site a request comes from. This is for programs, and no site has any business here.
        if ("origin" in request.headers) return problem(FORBIDDEN, "browser")
        val body = if (request.method == "POST") parse(request) ?: return problem(BAD_REQUEST, "body") else JsonObject(emptyMap())
        when (request.method to request.path) {
            "GET" to INFO -> return ok { put("api", VERSION); put("device_id", tablet.config().deviceId) }
            "POST" to PAIR_START -> return if (uploaded) problem(FORBIDDEN, "certificate") else start(body, pairing, fingerprint)
            "POST" to PAIR_FINISH -> return finish(body, pairing)
        }
        if (!isPaired(request)) return problem(UNAUTHORIZED, "not_paired")
        return when (request.method to request.path) {
            "GET" to "$BASE/tablet" -> Reply(OK, tablet.about())
            "GET" to "$BASE/status" -> Reply(OK, tablet.status())
            "GET" to "$BASE/home-assistant" -> ok { put("state", tablet.homeAssistant()) }
            "GET" to "$BASE/settings" -> Reply(OK, fields(tablet.config(), tablet.offer(), tablet.storedSecrets()))
            "POST" to "$BASE/settings" -> change(body) { isPaired(request) }
            "POST" to "$BASE/signature" -> signature(body) { isPaired(request) }
            "POST" to "$BASE/photos" -> photos(body) { isPaired(request) }
            "POST" to RESTORE -> restore(body) { isPaired(request) }
            "POST" to "$BASE/off" -> Reply(OK, JsonObject(emptyMap()), off = true)
            else -> problem(NOT_FOUND, "path")
        }
    }

    private fun start(body: JsonObject, pairing: Pairing, fingerprint: String): Reply {
        val hello = pairing.hello(body.text("client_nonce").orEmpty(), fingerprint) ?: return problem(BAD_REQUEST, "client_nonce")
        return ok {
            put("api", VERSION)
            put("device_id", hello.deviceId)
            put("salt", hello.salt)
            put("tablet_nonce", hello.tabletNonce)
            put("proof", hello.proof)
        }
    }

    private fun finish(body: JsonObject, pairing: Pairing): Reply {
        // Not counted like the six digits for the browser: nobody guesses sixty bits, and whoever has mistyped them
        // notices by the tablet's proof and never gets here.
        val token = pairing.finish(body.text("tablet_nonce").orEmpty(), body.text("proof").orEmpty())
        if (token == null || !letIn(pairing, token)) return problem(FORBIDDEN, "proof")
        tablet.paired(pairing.code)
        return ok {}
    }

    private fun change(body: JsonObject, stillPaired: () -> Boolean): Reply {
        val offer = tablet.offer()
        var late = false
        val stored = tablet.change { now ->
            // It may have waited for others that store something, and the page may be off by now.
            late = !stillPaired()
            if (late) SetupForm.Result(now, emptyMap(), setOf("not_paired")) else apply(now, body, offer)
        }
        if (late) return problem(UNAUTHORIZED, "not_paired")
        return if (stored.errors.isEmpty()) ok { put("dropped", names(stored.dropped)) } else problem(BAD_REQUEST, "settings", stored.errors)
    }

    private fun signature(body: JsonObject, stillPaired: () -> Boolean): Reply {
        val renew = flag(body, "renew") ?: return problem(BAD_REQUEST, "renew")
        val (topic, key) = tablet.signature(renew) ?: return problem(NOT_FOUND, "no_key")
        if (!stillPaired()) return problem(UNAUTHORIZED, "not_paired")
        return ok { put("topic", topic); put("key", key) }
    }

    private fun photos(body: JsonObject, stillPaired: () -> Boolean): Reply {
        val source = body.text("source") ?: return problem(BAD_REQUEST, "source")
        return tablet.photos(source, stillPaired)?.let { problem(BAD_REQUEST, it) } ?: ok {}
    }

    private fun restore(body: JsonObject, stillPaired: () -> Boolean): Reply {
        val replaces = flag(body, "replaces") ?: return problem(BAD_REQUEST, "replaces")
        val content = (body["backup"] as? JsonObject)?.toString()?.takeIf { it.length <= Backup.MAX_LENGTH }?.let(Backup::parse)
            ?: return problem(BAD_REQUEST, "backup")
        // It may have been long, or others were storing something, and the page may be off by now.
        val skipped = tablet.restore(content, replaces, stillPaired) ?: return problem(UNAUTHORIZED, "not_paired")
        return ok { put("skipped", names(skipped)) }
    }

    companion object {
        const val VERSION = 1
        const val BASE = "/api/v1"
        const val INFO = "$BASE/info"
        const val PAIR_START = "$BASE/pair/start"
        const val PAIR_FINISH = "$BASE/pair/finish"
        const val RESTORE = "$BASE/restore"
        private const val MAX_PAIRED_NANOS = 30L * 60 * 1_000_000_000
        private const val BEARER = "Bearer "
        private const val OK = 200
        private const val BAD_REQUEST = 400
        private const val UNAUTHORIZED = 401
        private const val FORBIDDEN = 403
        private const val NOT_FOUND = 404

        /** Every setting there is on this tablet, with its value, what it may be, and its area. */
        fun fields(config: Config, offer: SetupOffer, stored: Set<String>): JsonObject = buildJsonObject {
            for (section in SetupSection.shown(offer.hasPhone)) for (field in SetupForm.rows(section, config, offer).filterIsInstance<SetupField>()) {
                putJsonObject(field.name) {
                    put("section", section.name.lowercase())
                    put("kind", field.kind.name.lowercase())
                    val value = field.read(config)
                    when (field.kind) {
                        FieldKind.Secret -> put("stored", field.name in stored)
                        FieldKind.Switch -> put("value", value == SetupForm.ON)
                        FieldKind.Number -> put("value", value.toIntOrNull()?.let(::JsonPrimitive) ?: JsonNull)
                        FieldKind.Lines -> put("value", names(value.lines().filter { it.isNotEmpty() }))
                        else -> put("value", value)
                    }
                    if (field.kind == FieldKind.Choice) put("options", names(field.options.map { it.first }))
                    field.range?.let { put("min", it.first); put("max", it.last) }
                }
            }
        }

        /** Puts [sent], names and new values, into [current]: all of it, or with errors nothing. */
        fun apply(current: Config, sent: JsonObject, offer: SetupOffer): SetupForm.Result {
            val left = sent.keys.toMutableSet()
            val errors = LinkedHashSet<String>()
            val secrets = LinkedHashMap<String, String>()
            var config = current
            for (section in SetupSection.shown(offer.hasPhone)) {
                val form = HashMap<String, String>()
                for (field in SetupForm.rows(section, current, offer).filterIsInstance<SetupField>()) {
                    if (!left.remove(field.name)) continue
                    val text = entered(field.kind, sent.getValue(field.name))
                    if (text == null) errors += field.name else form[if (field.kind == FieldKind.Switch && text.isEmpty()) SetupForm.shownMark(field.name) else field.name] = text
                }
                if (form.isEmpty()) continue
                val result = SetupForm.apply(section, config, form, offer)
                config = result.config
                secrets += result.secrets
                errors += result.errors
            }
            errors += left
            // The form leaves both out without a word: there is somebody in front of it who sees what is there.
            errors += secretsLeftEmpty(sent)
            if (chosen(sent, "mqtt_cert") && config.mqttCertPin.isEmpty()) errors += "mqtt_cert"
            if (chosen(sent, "sip_cert") && config.sipCert.isEmpty()) errors += "sip_cert"
            return if (errors.isEmpty()) SetupForm.Result(config, secrets, errors) else SetupForm.Result(current, emptyMap(), errors)
        }

        private fun secretsLeftEmpty(sent: JsonObject) = SetupForm.SECRETS.filter { it in sent && sent[it].textOrNull().isNullOrBlank() }

        private fun chosen(sent: JsonObject, name: String) = !sent[name].textOrNull().isNullOrEmpty()

        /** [value] as a browser would send it for a field of this [kind]; null if it is of another. */
        private fun entered(kind: FieldKind, value: JsonElement): String? = when (kind) {
            FieldKind.Switch -> (value as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull?.let { if (it) SetupForm.ON else "" }
            // Nothing, where a number may be left out.
            FieldKind.Number -> if (value is JsonNull) "" else (value as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toIntOrNull()?.toString()
            FieldKind.Lines -> (value as? JsonArray)?.map { line -> line(line)?.takeIf { '\n' !in it && '\r' !in it } ?: return null }?.joinToString("\n")
            else -> line(value)
        }

        private fun line(value: JsonElement) = (value as? JsonPrimitive)?.takeIf { it.isString }?.content

        /** False if it is not there, null if it is something else. */
        private fun flag(body: JsonObject, name: String): Boolean? =
            if (name !in body) false else (body[name] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull

        private fun parse(request: HttpRequest): JsonObject? {
            if (request.headers["content-type"]?.substringBefore(';')?.trim()?.lowercase() != "application/json") return null
            val text = String(request.body, Charsets.UTF_8)
            // Nested without end it would only break what walks through it.
            if (Backup.depth(text) > Backup.MAX_DEPTH + 1) return null
            return runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject
        }

        private fun names(texts: Collection<String>) = buildJsonArray { texts.forEach { add(JsonPrimitive(it)) } }

        private fun ok(body: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) = Reply(OK, buildJsonObject(body))

        private fun problem(status: Int, error: String, fields: Collection<String> = emptyList()) = Reply(
            status,
            buildJsonObject {
                put("error", error)
                if (fields.isNotEmpty()) put("fields", names(fields.map { it.take(MAX_NAME) }.take(MAX_NAMES)))
            },
        )

        private const val MAX_NAME = 40
        private const val MAX_NAMES = 50

        /** What each server's secret is called here. */
        fun name(secret: Forgotten) = when (secret) {
            Forgotten.MqttPassword -> SetupForm.MQTT_PASSWORD
            Forgotten.HaToken -> SetupForm.HA_TOKEN
            Forgotten.SipPassword -> SetupForm.SIP_PASSWORD
            else -> SetupForm.doorCameraPassword(secret.door)
        }
    }
}
