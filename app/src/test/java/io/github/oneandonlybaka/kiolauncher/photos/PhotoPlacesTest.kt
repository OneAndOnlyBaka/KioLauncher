// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.photos

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoPlacesTest {
    private fun json(text: String) = Json.parseToJsonElement(text) as JsonObject

    @Test
    fun theTextTellsWhereThePhotosAre() {
        assertEquals(PhotoKind.None, PhotoKind.of(""))
        assertEquals(PhotoKind.Folder, PhotoKind.of("content://own/tree/1"))
        assertEquals(PhotoKind.Album, PhotoKind.of("media-source://media_source/local/Holiday"))
        assertEquals(PhotoKind.Uploads, PhotoKind.of(PhotoKind.UPLOADS))
        assertFalse(AlbumJson.isAlbum("media-source://"))
        assertFalse(AlbumJson.isAlbum(""))
        assertFalse(AlbumJson.isAlbum("content://own"))
        assertTrue(AlbumJson.isAlbum("media-source://immich/a|albums|b"))
    }

    @Test
    fun readsAFolderOfHomeAssistant() {
        val page = AlbumJson.parsePage(
            json(
                """{"id":1,"success":true,"result":{"title":"media","media_class":"directory","children":[
                {"title":"Holiday","media_class":"directory","media_content_type":"","media_content_id":"media-source://media_source/local/Holiday","can_play":false,"can_expand":true},
                {"title":"a.jpg","media_class":"image","media_content_type":"image/jpeg","media_content_id":"media-source://media_source/local/a.jpg","can_play":true,"can_expand":false},
                {"title":"a/b","media_class":"image","media_content_type":"","media_content_id":"media-source://immich/x|b","can_play":false,"can_expand":false},
                {"title":"c.svg","media_class":"image","media_content_type":"image/svg+xml","media_content_id":"media-source://media_source/local/c.svg","can_expand":false},
                {"title":"d.mp4","media_class":"video","media_content_type":"video/mp4","media_content_id":"media-source://media_source/local/d.mp4","can_expand":false},
                {"title":"elsewhere","media_class":"image","media_content_type":"image/png","media_content_id":"https://other/x.png","can_expand":false},
                {"title":null,"media_class":"image","media_content_id":"media-source://x/last"}, 5]}}""",
            ),
        )!!
        assertEquals("media", page.title)
        assertEquals(listOf("Holiday"), page.folders.map { it.name })
        assertEquals(listOf("a.jpg", "a_b", "last"), page.entries.filter { it.isPhoto }.map { it.name })
        assertNull(AlbumJson.parsePage(json("""{"id":1,"success":false,"error":{"code":"browse_media_failed"}}""")))
    }

    @Test
    fun photosAreFetchedFromHomeAssistantOnly() {
        fun address(url: String, base: String = "http://ha.example:8123") = AlbumJson.address(json("""{"result":{"url":"$url"}}"""), base)
        assertEquals("http://ha.example:8123/media/local/a.jpg?authSig=x", address("/media/local/a.jpg?authSig=x"))
        assertEquals("http://ha.example:8123//other/x", address("//other/x"))
        assertEquals("http://ha.example:8123/x", address("http://ha.example:8123/x"))
        for (other in listOf("http://other/x", "https://ha.example:8123/x", "http://ha.example/x", "http://ha.example:8123@other/x", "file:///x", "x", "")) {
            assertNull(other, address(other))
        }
        assertNull(AlbumJson.address(json("""{"success":false}"""), "http://ha.example"))
    }

    @Test
    fun theListIsKept() {
        val photos = listOf(Photo(listOf("a.jpg"), "media-source://x/a"), Photo(listOf("Holiday", "b \"1\".jpg"), "media-source://x/b"))
        val again = AlbumJson.decode(AlbumJson.encode(AlbumIndex("http://ha", "media-source://x", photos)))!!
        assertEquals(photos, again.photos)
        assertEquals("http://ha" to "media-source://x", again.server to again.album)
        assertNull(AlbumJson.decode("{}"))
        assertNull(AlbumJson.decode("""{"server":"a","album":"b","photos":[["only id"]]}"""))
        assertNull(AlbumJson.decode("no json"))
    }

    @Test
    fun walksThroughFoldersAndNumbersEqualNames() {
        fun photo(id: String, name: String) = PhotoEntry(id, name, isFolder = false, isPhoto = true)
        fun folder(id: String) = PhotoEntry(id, id, isFolder = true, isPhoto = false)
        val folders = mapOf(
            "root" to listOf(folder("sub"), photo("3", "x"), photo("1", "x"), photo("2", "x"), photo("4", "x (2)"), folder("gone"), PhotoEntry("5", "film", isFolder = false, isPhoto = false)),
            "sub" to listOf(photo("6", "x")),
        )
        val photos = runBlocking { PhotoWalk(10).photos("root") { id, _ -> folders[id] } }!!
        assertEquals(listOf("x" to "1", "x (2)" to "4", "x (3)" to "2", "x (4)" to "3", "sub/x" to "6"), photos.map { it.path.joinToString("/") to it.id })
        assertEquals(photos.sortedWith(compareBy(PhotoOrder.paths) { it.path }), photos)
        assertNull(runBlocking { PhotoWalk(10).photos("nowhere") { id, _ -> folders[id] } })
    }

    @Test
    fun aFolderInsideAnotherChosenOneCountsOnce() {
        fun folder(id: String) = PhotoEntry(id, id, isFolder = true, isPhoto = false)
        val photo = PhotoEntry("1", "x", isFolder = false, isPhoto = true)
        // The last one leads back to where it came from.
        val folders = mapOf("root" to listOf(folder("all"), folder("sea")), "all" to listOf(folder("sea")), "sea" to listOf(photo, folder("all")))
        assertEquals(listOf("1"), runBlocking { PhotoWalk(10).photos("root") { id, _ -> folders[id] } }!!.map { it.id })
    }

    @Test
    fun uploadedFilesGetHarmlessNames() {
        assertEquals("a.jpg", UploadName.clean("../../a.jpg"))
        assertEquals("a.jpg", UploadName.clean("C:\\photos\\a.jpg"))
        assertEquals("hidden", UploadName.clean(".hidden"))
        assertEquals("x.jpg", UploadName.clean(". .x.jpg"))
        for (empty in listOf("", "..", "/", " ", "\u0000", ". ..")) assertEquals("photo", UploadName.clean(empty))
        assertTrue(UploadName.clean("\uD83D\uDE00".repeat(200)).toByteArray().size <= 180)
        assertEquals(listOf("image.jpg", "image (2).jpg", "image (3).jpg"), UploadName.candidates("image.jpg").take(3).toList())
        assertEquals(listOf("image", "image (2)"), UploadName.candidates("image").take(2).toList())
    }
}
