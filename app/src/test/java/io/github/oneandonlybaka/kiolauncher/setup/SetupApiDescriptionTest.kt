// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.sip.CertificateFault
import io.github.oneandonlybaka.kiolauncher.sip.PhoneCertificate
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.yaml.snakeyaml.Yaml

/** `docs/openapi/setup-v1.yaml` says what the launcher does. */
class SetupApiDescriptionTest {
    private val description: Map<String, Any> = File("../docs/openapi/setup-v1.yaml").reader().use { Yaml().load(it) }

    @Suppress("UNCHECKED_CAST")
    private fun at(vararg path: String) = path.fold(description) { map, name -> map.getValue(name) as Map<String, Any> }

    @Test
    fun everySettingIsDescribedWithItsKind() {
        val offer = SetupOffer(
            sensors = listOf("battery" to "Battery"), hasLight = true, hasProximity = true, hasCamera = true, hasPattern = true, hasPhone = true, hasIntercom = true,
            brokerCertificate = List(32) { "AB" }.joinToString(":"), phoneCertificate = PhoneCertificate("AAEC", CertificateFault.Unknown, "pbx"),
        )
        // The switches that forget a certificate are there when one is accepted, the choices when none is.
        val fresh = Config(deviceId = "id", mqttTls = true, signedOnly = true, sipServer = "pbx", sipTransport = "tls")
        val accepted = fresh.copy(mqttCertPin = offer.brokerCertificate!!, sipCert = "AAEC")
        val real = (SetupApi.fields(fresh, offer, emptySet()) + SetupApi.fields(accepted, offer.copy(phoneCertificate = null), emptySet()))
            .filterKeys { !it.startsWith("entity_") }
            .mapValues { (_, field) -> (field as Map<*, *>)["kind"].toString().trim('"') }
        val described = at("components", "schemas", "Settings", "properties").mapValues { (_, schema) ->
            val type = (schema as Map<*, *>)["type"]
            when {
                schema["format"] == "password" -> "secret"
                type == "integer" || type is List<*> -> "number"
                type == "boolean" -> "switch"
                type == "array" -> "lines"
                else -> "text"
            }
        }
        assertEquals(real.mapValues { (_, kind) -> if (kind in setOf("url", "time", "choice")) "text" else kind }.toSortedMap(), described.toSortedMap())
        assertTrue(Regex(at("components", "schemas", "Settings", "patternProperties").keys.single()).matches("entity_battery"))
    }

    @Test
    fun everyPathIsDescribed() {
        val source = File("src/main/java/io/github/oneandonlybaka/kiolauncher/setup/SetupApi.kt").readText()
        val real = Regex("\"\\\$BASE(/[a-z/-]+)\"").findAll(source).map { it.groupValues[1] }.toSortedSet()
        assertEquals(real, at("paths").keys.toSortedSet())
    }
}
