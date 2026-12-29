// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IconPacksTest {
    @Test
    fun readsComponents() {
        assertEquals("com.example" to "com.example.Main", IconPacks.component("ComponentInfo{com.example/com.example.Main}"))
        assertEquals("com.example" to "com.example.Main", IconPacks.component(" ComponentInfo{com.example/.Main} "))
    }

    @Test
    fun skipsWhatIsNoComponent() {
        assertNull(IconPacks.component(":CALENDAR"))
        assertNull(IconPacks.component("ComponentInfo{com.example}"))
        assertNull(IconPacks.component("ComponentInfo{/Main}"))
        assertNull(IconPacks.component("ComponentInfo{com.example/}"))
        assertNull(IconPacks.component("com.example/com.example.Main"))
    }

    @Test
    fun oddComponentsDoNotBreakIt() {
        assertNull(IconPacks.component(""))
        assertNull(IconPacks.component("ComponentInfo{}"))
        assertNull(IconPacks.component("ComponentInfo{/}"))
        assertNull(IconPacks.component("{com.example/Main}"))
        assertNull(IconPacks.component("com.example/Main}"))
        assertNull(IconPacks.component("ComponentInfo{com.example/Main"))
        assertEquals("com.example" to "a/b", IconPacks.component("ComponentInfo{com.example/a/b}"))
        assertEquals("com.example" to "com.example.", IconPacks.component("ComponentInfo{com.example/.}"))
    }
}
