// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui

import io.github.oneandonlybaka.kiolauncher.ui.about.Licenses
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class LicensesTest {
    @Test
    fun knownLibraries() {
        assertEquals(Licenses.APACHE, Licenses.of("androidx.core:core-ktx:1.19.1"))
        assertEquals(Licenses.APACHE, Licenses.of("io.netty:netty-buffer:4.1.140.Final"))
        assertEquals(Licenses.APACHE, Licenses.of("org.jetbrains:annotations:26.0.0"))
        assertEquals(Licenses.MIT0, Licenses.of("org.reactivestreams:reactive-streams:1.0.4"))
        assertEquals(Licenses.BSD, Licenses.of("androidx.datastore:datastore-preferences-external-protobuf:1.3.0"))
    }

    @Test
    fun aNewLibraryIsNotPassedOffAsApache() {
        assertEquals(Licenses.UNKNOWN, Licenses.of("com.example:something:1.0"))
        assertEquals(Licenses.UNKNOWN, Licenses.of("io.nettyfork:x:1"))
    }

    /** Every library that is in the app today has a licence assigned. Run after assembling: the list is a build product. */
    @Test
    fun nothingBundledIsUnknown() {
        val list = File("build/generated").walkTopDown().firstOrNull { it.name == "third_party.txt" } ?: return
        val unknown = list.readLines().filter { it.isNotBlank() && Licenses.of(it) == Licenses.UNKNOWN }
        assertEquals(emptyList<String>(), unknown)
    }
}
