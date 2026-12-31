// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.about

/** Which licence a bundled library is under; see THIRD_PARTY_LICENSES.md for how that was established. */
object Licenses {
    const val APACHE = "Apache-2.0"
    const val BSD = "BSD-3-Clause"
    const val MIT0 = "MIT-0"
    const val GPL = "GPL-3.0"

    /** The typeface of the shield clock. */
    const val OFL = "OFL-1.1"
    const val FONT = "UnifrakturMaguntia (typeface of the shield clock)"

    /** The list of places for the photos; its licence wants its makers named. */
    const val CC_BY = "CC-BY-4.0"
    const val PLACES = "Names of places from GeoNames (geonames.org), selected and shortened"

    /** The icons for the lines on the clock. */
    const val ICONS = "Material Design Icons by Pictogrammers, without the logos of brands"

    /** Parts of the wake word detection that are no libraries: models as assets, and code translated to Kotlin. */
    val WAKE_WORD = listOf(
        "microWakeWord models by Kevin Ahrendt (ESPHome)" to APACHE,
        "TensorFlow microfrontend (translated to Kotlin)" to APACHE,
        "KISS FFT (translated to Kotlin)" to BSD,
    )

    /** Shown for a library nobody has looked at yet; it must not be passed off as Apache-licensed. */
    const val UNKNOWN = "?"

    /** Groups under the Apache licence: each name itself and everything below it. */
    private val apacheGroups = listOf(
        "androidx", "org.jetbrains", "com.squareup", "com.hivemq", "io.netty", "io.reactivex.rxjava2",
        "com.google.dagger", "com.google.guava", "com.google.ai.edge.litert", "org.jctools", "org.jspecify", "javax.inject",
    )

    /** [module] is `group:name:version`. */
    fun of(module: String): String {
        val group = module.substringBefore(':')
        val name = module.substringAfter(':').substringBefore(':')
        return when {
            group == "androidx.datastore" && name == "datastore-preferences-external-protobuf" -> BSD
            group == "io.github.webrtc-sdk" -> BSD
            group == "org.reactivestreams" -> MIT0
            apacheGroups.any { group == it || group.startsWith("$it.") } -> APACHE
            else -> UNKNOWN
        }
    }
}
