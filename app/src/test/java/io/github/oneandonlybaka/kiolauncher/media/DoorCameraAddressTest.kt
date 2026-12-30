// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DoorCameraAddressTest {
    @Test
    fun addressesOfCamerasAreTaken() {
        for (address in listOf(
            "", "rtsp://cam.example/stream", "RTSP://cam.example:8554/a/b?channel=1&subtype=0", "http://cam.example/snap.jpg", "https://cam.example",
            "rtsp://[2001:db8::1]:554/live",
        )) assertTrue(address, DoorCameraAddress.isValid(address))
    }

    @Test
    fun othersAreRefused() {
        for (address in listOf(
            "cam.example/stream", "rtsps://cam.example/x", "file:///sdcard/x.jpg", "content://media/1", "javascript:alert(1)", "rtsp://", "http:///x",
            "rtsp://user:secret@cam.example/stream", "http://user@cam.example/", "http://@cam.example/", "http://cam.example/a b", "http://cam.example/\n",
            "http://cam.example/" + "x".repeat(DoorCameraAddress.MAX_LENGTH),
        )) assertFalse(address, DoorCameraAddress.isValid(address))
    }

    @Test
    fun thePasswordStaysWithItsServer() {
        val before = "rtsp://cam.example/stream"
        assertTrue(DoorCameraAddress.sameServer(before, "rtsp://CAM.example:554/other"))
        for (other in listOf("", "rtsp://cam.example:8554/stream", "rtsp://other.example/stream", "http://cam.example/stream")) {
            assertFalse(other, DoorCameraAddress.sameServer(before, other))
            assertFalse(other, DoorCameraAddress.sameServer(other, before))
        }
        assertFalse(DoorCameraAddress.sameServer("https://cam.example/x", "http://cam.example/x"))
        assertEquals(true, DoorCameraAddress.sameServer("", ""))
    }
}
