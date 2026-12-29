// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.alarm

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteToneTest {
    @Test
    fun takesTheTabletsOwnSoundsAndWhatIsStored() {
        assertTrue(RemoteTone.allowed("", stored = "content://media/internal/audio/media/7"))
        assertTrue(RemoteTone.allowed("content://media/internal/audio/media/12?title=Argon", stored = ""))
        assertTrue(RemoteTone.allowed("content://com.android.providers.downloads.documents/document/3", stored = "content://com.android.providers.downloads.documents/document/3"))
    }

    @Test
    fun refusesAddressesFilesAndOtherAppsContent() {
        assertFalse(RemoteTone.allowed("http://example.org/a.mp3", stored = ""))
        assertFalse(RemoteTone.allowed("https://example.org/a.mp3", stored = ""))
        assertFalse(RemoteTone.allowed("file:///sdcard/a.mp3", stored = ""))
        assertFalse(RemoteTone.allowed("content://com.example.provider/secret", stored = ""))
        assertFalse(RemoteTone.allowed("content://media/" + "a".repeat(300), stored = ""))
    }
}
