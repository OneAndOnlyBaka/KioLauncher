// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import io.github.oneandonlybaka.kiolauncher.backup.Backup
import io.github.oneandonlybaka.kiolauncher.data.Config
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupApiTest {
    private val certificate = List(32) { "AB" }.joinToString(":")
    private val nonce = "0c".repeat(32)
    private var config = Config(deviceId = "k3m8p2q7", mqttHost = "broker.example", mqttTls = true)
    private var entered = emptyMap<String, String>()
    private var restored: Boolean? = null
    private var pairings = 0
    private var now = 0L

    /** What happens while a change waits for its turn. */
    private var whileWaiting: () -> Unit = {}
    private val offer = SetupOffer(sensors = listOf("battery" to "Battery"), hasPhone = true, hasPattern = true, brokerCertificate = certificate)

    private val api = SetupApi(object : SetupApi.Tablet {
        override fun paired(code: String) { pairings++ }
        override fun about() = buildJsonObject {}
        override fun status() = buildJsonObject {}
        override fun homeAssistant() = "ok"
        override fun config() = this@SetupApiTest.config
        override fun offer() = this@SetupApiTest.offer
        override fun storedSecrets() = setOf(SetupForm.HA_TOKEN)
        override fun change(change: (Config) -> SetupForm.Result): SetupApi.Stored {
            whileWaiting()
            val result = change(this@SetupApiTest.config)
            this@SetupApiTest.config = result.config
            entered = result.secrets
            return SetupApi.Stored(result.errors, if (result.errors.isEmpty()) setOf("mqtt_password") else emptySet())
        }
        override fun signature(renew: Boolean) = "kiolauncher/k3m8p2q7" to if (renew) "new" else "old"
        override fun photos(source: String, stillPaired: () -> Boolean) = if (source.isEmpty()) null else "not_found"
        override fun restore(content: Backup.Content, replaces: Boolean, stillPaired: () -> Boolean): List<String>? {
            whileWaiting()
            if (!stillPaired()) return null
            restored = replaces
            return listOf("odd")
        }
    }, { now })
    private val pairing = Pairing({ config.deviceId }, clock = { now }).also(api::open)

    private fun request(method: String, path: String, body: String = "", token: String? = null, vararg headers: Pair<String, String>) = HttpRequest(
        method, "/api/v1/$path",
        mapOf("content-type" to "application/json") + headers + listOfNotNull(token?.let { "authorization" to "Bearer $it" }),
        body.toByteArray(),
    )

    private fun ask(method: String, path: String, body: String = "", token: String? = null, vararg headers: Pair<String, String>, uploaded: Boolean = false) =
        api.answer(request(method, path, body, token, *headers), certificate, uploaded)

    private fun JsonObject.string(name: String) = getValue(name).jsonPrimitive.content

    /** What the integration does; the token is computed on its side. */
    private fun pair(): String {
        val hello = ask("POST", "pair/start", """{"client_nonce":"$nonce"}""").body
        val key = Pairing.derive(pairing.code, hello.string("salt"))
        fun made(side: Pairing.Side) = Pairing.proof(key, side, nonce, hello.string("tablet_nonce"), certificate, hello.string("device_id"))
        assertEquals(made(Pairing.Side.Tablet), hello.string("proof"))
        val done = ask("POST", "pair/finish", """{"tablet_nonce":"${hello.string("tablet_nonce")}","proof":"${made(Pairing.Side.HomeAssistant)}"}""")
        assertEquals(200, done.status)
        assertEquals(JsonObject(emptyMap()), done.body)
        return made(Pairing.Side.Session)
    }

    @Test
    fun nothingButTheIdIsToldBeforePairing() {
        assertEquals(setOf("api", "device_id"), ask("GET", "info").body.keys)
        for ((method, path) in listOf("GET" to "tablet", "GET" to "status", "GET" to "settings", "GET" to "home-assistant", "POST" to "settings", "POST" to "signature", "POST" to "photos", "POST" to "restore", "POST" to "off", "GET" to "nothing")) {
            for (token in listOf(null, "", "0".repeat(64))) {
                val reply = ask(method, path, "{}", token)
                assertEquals(path, 401, reply.status)
                assertFalse(reply.off)
            }
        }
    }

    @Test
    fun aPairingOpensTheRestUntilThePageGoesOff() {
        val token = pair()
        assertEquals(1, pairings)
        assertEquals(200, ask("GET", "settings", token = token).status)
        assertEquals(404, ask("GET", "nothing", token = token).status)
        now += 29L * 60 * 1_000_000_000
        assertTrue(ask("POST", "off", "{}", token).off)
        now += 2L * 60 * 1_000_000_000
        assertEquals(401, ask("GET", "settings", token = token).status)
        now = 0
        assertEquals(200, ask("GET", "settings", token = token).status)
        api.open(Pairing({ config.deviceId }, clock = { now }))
        assertEquals(401, ask("GET", "settings", token = token).status)
        api.close()
        assertEquals(404, ask("GET", "info").status)
    }

    @Test
    fun aWrongProofIsRefused() {
        val hello = ask("POST", "pair/start", """{"client_nonce":"$nonce"}""").body
        assertEquals(403, ask("POST", "pair/finish", """{"tablet_nonce":"${hello.string("tablet_nonce")}","proof":"${hello.string("proof")}"}""").status)
        assertEquals(403, ask("POST", "pair/finish", "{}").status)
        assertEquals(400, ask("POST", "pair/start", """{"client_nonce":"1"}""").status)
        assertEquals(0, pairings)
    }

    @Test
    fun nobodyPairsOverACertificateWhoseKeyOthersMayHave() =
        assertEquals("certificate", ask("POST", "pair/start", """{"client_nonce":"$nonce"}""", uploaded = true).body.string("error"))

    @Test
    fun browsersAndRubbishAreTurnedAway() {
        val token = pair()
        assertEquals(403, ask("POST", "off", "{}", token, "origin" to "https://192.0.2.7:8765").status)
        assertEquals(400, ask("POST", "off", "{}", token, "content-type" to "text/plain").status)
        for (body in listOf("", "[]", "7", "{", "[".repeat(10_000), "{\"a\":".repeat(5_000))) assertEquals(400, ask("POST", "settings", body, token).status)
    }

    @Test
    fun settingsAreToldWithoutSecrets() {
        val fields = ask("GET", "settings", token = pair()).body
        assertEquals("broker.example", fields.getValue("mqtt_host").jsonObject.string("value"))
        assertEquals("true", fields.getValue("mqtt_tls").jsonObject.string("value"))
        for (name in SetupForm.SECRETS) assertEquals(setOf("section", "kind", "stored"), fields.getValue(name).jsonObject.keys)
        assertEquals("true", fields.getValue(SetupForm.HA_TOKEN).jsonObject.string("stored"))
        assertEquals("false", fields.getValue(SetupForm.MQTT_PASSWORD).jsonObject.string("stored"))
        assertNull(fields.keys.firstOrNull { "pattern" in it || "photo_folder" in it || "signature" in it })
    }

    @Test
    fun severalAreasAreChangedAtOnce() {
        val reply = ask("POST", "settings", """{"mqtt_host":"other.example","mqtt_port":8884,"mqtt_password":"secret","remote_config":true,
            "mode":"wall","sip_targets":["Kitchen=12","Hall=13"],"entity_battery":false,"screen_timeout_seconds":null}""", pair())
        assertEquals(reply.body.toString(), 200, reply.status)
        assertEquals(listOf("mqtt_password"), reply.body.getValue("dropped").jsonArray.map { it.jsonPrimitive.content })
        assertEquals("other.example", config.mqttHost)
        assertEquals(8884, config.mqttPort)
        assertTrue(config.remoteConfig)
        assertTrue(config.mqttTls)
        assertEquals("wall", config.mode.id)
        assertEquals(listOf("Kitchen=12", "Hall=13"), config.sipTargets)
        assertEquals(setOf("battery"), config.hiddenEntities)
        assertEquals(mapOf("mqtt_password" to "secret"), entered)
        ask("POST", "settings", """{"remote_config":false}""", pairAgain())
        assertFalse(config.remoteConfig)
    }

    private fun pairAgain(): String {
        val fresh = Pairing({ config.deviceId }, clock = { now })
        api.open(fresh)
        val hello = ask("POST", "pair/start", """{"client_nonce":"$nonce"}""").body
        val key = Pairing.derive(fresh.code, hello.string("salt"))
        fun made(side: Pairing.Side) = Pairing.proof(key, side, nonce, hello.string("tablet_nonce"), certificate, hello.string("device_id"))
        ask("POST", "pair/finish", """{"tablet_nonce":"${hello.string("tablet_nonce")}","proof":"${made(Pairing.Side.HomeAssistant)}"}""")
        return made(Pairing.Side.Session)
    }

    @Test
    fun oneWrongValueChangesNothing() {
        val before = config
        val token = pair()
        fun wrong(body: String): List<String> {
            val reply = ask("POST", "settings", body, token)
            assertEquals(body, 400, reply.status)
            assertEquals(before, config)
            return (reply.body.getValue("fields") as JsonArray).map { it.jsonPrimitive.content }
        }
        assertEquals(listOf("mqtt_port"), wrong("""{"mqtt_host":"x","mqtt_port":70000}"""))
        assertEquals(listOf("mqtt_tls"), wrong("""{"mqtt_tls":"on"}"""))
        assertEquals(listOf("mqtt_port"), wrong("""{"mqtt_port":"1883"}"""))
        assertEquals(listOf("mode"), wrong("""{"mode":"other","device_name":"Hall"}"""))
        assertEquals(listOf("sip_targets"), wrong("""{"sip_targets":["Kitchen=12\nHall=13"]}"""))
        for (secret in SetupForm.SECRETS) assertEquals(listOf(secret), wrong("""{"device_name":"Hall","$secret":""}"""))
        for (name in listOf("pattern", "photoFolder", "photo_folder", "device_id", "mqtt_cert_pin", "remote_config-shown", "signature_key", "lock_recovery")) {
            assertEquals(listOf(name), wrong("""{"$name":"x"}"""))
        }
    }

    @Test
    fun onlyTheCertificateTheBrokerShowsCanBeAccepted() {
        val token = pair()
        val other = certificate.replace("AB", "CD")
        assertEquals(400, ask("POST", "settings", """{"mqtt_cert":"$other"}""", token).status)
        assertEquals(200, ask("POST", "settings", """{"mqtt_cert":"$certificate"}""", token).status)
        assertEquals(certificate, config.mqttCertPin)
        // Another broker has to show its own first: said, not left out without a word.
        val moved = ask("POST", "settings", """{"mqtt_host":"other.example","mqtt_cert":"$certificate"}""", token)
        assertEquals(400, moved.status)
        assertEquals("""["mqtt_cert"]""", moved.body.getValue("fields").toString())
        assertEquals("broker.example", config.mqttHost)
    }

    @Test
    fun aChangeThatHadToWaitIsNotMadeOncePageOrTokenAreGone() {
        val token = pair()
        val before = config
        whileWaiting = { api.close() }
        val backup = Json.parseToJsonElement(Backup.encode(config, emptyList()))
        assertEquals(401, ask("POST", "restore", """{"backup":$backup}""", token).status)
        assertNull(restored)
        val other = pairAgain()
        assertEquals(401, ask("POST", "settings", """{"device_name":"Hall"}""", other).status)
        assertEquals(before, config)
    }

    @Test
    fun theRestDoesWhatItSays() {
        val token = pair()
        assertEquals("old", ask("POST", "signature", "{}", token).body.string("key"))
        assertEquals("new", ask("POST", "signature", """{"renew":true}""", token).body.string("key"))
        assertEquals(400, ask("POST", "signature", """{"renew":"yes"}""", token).status)
        assertEquals(200, ask("POST", "photos", """{"source":""}""", token).status)
        assertEquals("not_found", ask("POST", "photos", """{"source":"media-source://gone"}""", token).body.string("error"))
        assertEquals("ok", ask("GET", "home-assistant", token = token).body.string("state"))
        val backup = Json.parseToJsonElement(Backup.encode(config, emptyList()))
        assertEquals("""{"skipped":["odd"]}""", ask("POST", "restore", """{"backup":$backup,"replaces":true}""", token).body.toString())
        assertEquals(true, restored)
        assertEquals(400, ask("POST", "restore", """{"backup":{}}""", token).status)
    }
}
