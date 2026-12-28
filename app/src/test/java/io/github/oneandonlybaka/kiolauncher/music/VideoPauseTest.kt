// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.music

import android.content.pm.ApplicationInfo
import android.media.AudioAttributes
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoPauseTest {
    private val silent = VideoPause.Facts(
        ApplicationInfo.CATEGORY_UNDEFINED, AudioAttributes.CONTENT_TYPE_UNKNOWN, hasAlbum = false, smallWindow = false, browser = false,
    )

    private fun film(expected: Boolean, facts: VideoPause.Facts) = assertEquals(expected, VideoPause.isFilm(facts))

    @Test
    fun believesWhatAnAppSays() {
        film(true, silent.copy(category = ApplicationInfo.CATEGORY_VIDEO))
        film(true, silent.copy(content = AudioAttributes.CONTENT_TYPE_MOVIE))
        film(false, silent.copy(category = ApplicationInfo.CATEGORY_AUDIO, smallWindow = true))
        film(false, silent.copy(content = AudioAttributes.CONTENT_TYPE_MUSIC, smallWindow = true))
        film(false, silent.copy(content = AudioAttributes.CONTENT_TYPE_SPEECH, smallWindow = true))
    }

    @Test
    fun goesByTheSmallWindowOtherwise() {
        film(true, silent.copy(smallWindow = true))
        film(false, silent)
        film(false, silent.copy(smallWindow = true, hasAlbum = true))
    }

    @Test
    fun leavesBrowsersAlone() = film(false, silent.copy(smallWindow = true, browser = true))
}
