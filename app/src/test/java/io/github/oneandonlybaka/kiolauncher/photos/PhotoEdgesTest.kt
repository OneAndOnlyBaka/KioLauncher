// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.photos

import java.io.ByteArrayInputStream
import java.io.IOException
import java.time.LocalDate
import java.util.Random
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The photos where there are none, very many, or where what is said about them is odd. */
class PhotoEdgesTest {
    private fun json(text: String) = Json.parseToJsonElement(text) as JsonObject

    // --- The order

    @Test
    fun theOrderOfNamesHoldsForAnyNames() {
        val pieces = listOf("a", "A", "b", "0", "1", "01", "10", "2", "9", " ", "-", ".", "ä", "Z", "007", "99999999999999999999999")
        val random = Random(3)
        val names = List(120) { List(1 + random.nextInt(4)) { pieces[random.nextInt(pieces.size)] }.joinToString("") }.distinct()
        val order = PhotoOrder.names
        for (a in names) for (b in names) {
            assertEquals("$a, $b", order.compare(a, b).sign, -order.compare(b, a).sign)
            assertEquals("$a, $b", a == b, order.compare(a, b) == 0)
        }
        // Sorted once, any two in it stand as the order says: there is no circle among them.
        val sorted = names.sortedWith(order)
        for (i in sorted.indices) for (j in i + 1 until sorted.size) assertTrue("${sorted[i]}, ${sorted[j]}", order.compare(sorted[i], sorted[j]) < 0)
    }

    @Test
    fun numbersTooLongToCountAreStillInOrder() {
        val long = "9".repeat(400)
        val sorted = listOf("img$long.jpg", "img${long}0.jpg", "img2.jpg", "img0000000000000000000000000000000000002.jpg", "img.jpg", "img10.jpg")
            .shuffled(Random(1)).sortedWith(PhotoOrder.names)
        assertEquals(listOf("img.jpg", "img0000000000000000000000000000000000002.jpg", "img2.jpg", "img10.jpg", "img$long.jpg", "img${long}0.jpg"), sorted)
        assertEquals(listOf("", "0", "00", "1", "a"), listOf("a", "1", "", "00", "0").sortedWith(PhotoOrder.names))
    }

    @Test
    fun theOrderOfPathsHoldsForAnyPaths() {
        val names = listOf("a", "B", "b", "2", "10", "")
        val random = Random(5)
        val paths = (List(80) { List(1 + random.nextInt(3)) { names[random.nextInt(names.size)] } } + listOf(emptyList())).distinct()
        val order = PhotoOrder.paths
        for (a in paths) for (b in paths) {
            assertEquals("$a, $b", order.compare(a, b).sign, -order.compare(b, a).sign)
            assertEquals("$a, $b", a == b, order.compare(a, b) == 0)
        }
        val sorted = paths.sortedWith(order)
        for (i in sorted.indices) for (j in i + 1 until sorted.size) assertTrue("${sorted[i]}, ${sorted[j]}", order.compare(sorted[i], sorted[j]) < 0)
    }

    @Test
    fun withoutPhotosNoneIsNext() {
        assertNull(PhotoOrder.after(emptyList(), null, emptySet()))
        assertNull(PhotoOrder.after(emptyList(), listOf("a"), setOf(listOf("a"))))
        val only = Photo(listOf("a"), "1")
        assertEquals(only, PhotoOrder.after(listOf(only), listOf("a"), emptySet()))
        assertEquals(only, PhotoOrder.after(listOf(only), listOf("zzz"), emptySet()))
        assertEquals(only, PhotoOrder.after(listOf(only), emptyList(), emptySet()))
        assertNull(PhotoOrder.after(listOf(only), null, setOf(listOf("a"))))
    }

    @Test
    fun everyPhotoHasItsTurnOnceInARound() {
        val photos = (List(300) { Photo(listOf("img$it.jpg"), "$it") } + List(40) { Photo(listOf("sub${it % 7}", "p$it"), "s$it") })
            .sortedWith(compareBy(PhotoOrder.paths) { it.path })
        var last: List<String>? = null
        val shown = List(photos.size) { PhotoOrder.after(photos, last, emptySet())!!.also { last = it.path } }
        assertEquals(photos, shown)
        assertEquals(photos.first(), PhotoOrder.after(photos, last, emptySet()))
    }

    // --- Looking through folders

    private fun photo(id: String, name: String = id) = PhotoEntry(id, name, isFolder = false, isPhoto = true)
    private fun folder(id: String, name: String = id) = PhotoEntry(id, name, isFolder = true, isPhoto = false)

    @Test
    fun anEmptyFolderHasNoPhotosButIsThere() {
        assertEquals(emptyList<Photo>(), runBlocking { PhotoWalk(10).photos("root") { _, _ -> emptyList() } })
        assertNull(runBlocking { PhotoWalk(10).photos("root") { _, _ -> null } })
        // Nothing may be looked at: that is no folder that cannot be read.
        assertEquals(emptyList<Photo>(), runBlocking { PhotoWalk(0).photos("root") { _, _ -> error("not asked") } })
    }

    @Test
    fun noMoreThanTheMostPhotosAreTaken() {
        var asked = 0
        val photos = runBlocking {
            PhotoWalk(100).photos("root") { id, most ->
                asked++
                assertTrue(most > 0)
                if (id == "root") List(3) { folder("f$it") } else List(3_000) { photo("$id-$it") }
            }
        }!!
        assertEquals(PhotoWalk.MAX_PHOTOS, photos.size)
        assertEquals(photos.size, photos.map { it.path }.distinct().size)
        // The third folder is not even opened.
        assertEquals(3, asked)
        assertEquals(listOf("f0", "f1"), photos.map { it.path.first() }.distinct())
    }

    @Test
    fun foldersWithinFoldersEndSomewhere() {
        var asked = 0
        // Every folder holds itself again under a longer name, as a link in a circle would.
        val photos = runBlocking {
            PhotoWalk(1_000).photos("loop") { id, _ ->
                asked++
                listOf(photo("p"), folder("$id/loop"))
            }
        }!!
        assertEquals(11, asked)
        assertEquals(11, photos.size)
        assertEquals(11, photos.maxOf { it.path.size })
    }

    @Test
    fun noMoreFoldersAreOpenedThanAllowed() {
        var asked = 0
        val photos = runBlocking {
            PhotoWalk(5).photos("root") { id, _ ->
                asked++
                if (id == "root") List(50) { folder("f$it") } + photo("top") else listOf(photo("in-$id"))
            }
        }!!
        assertEquals(5, asked)
        assertEquals(listOf("top", "f0/in-f0", "f1/in-f1", "f2/in-f2", "f3/in-f3"), photos.map { it.path.joinToString("/") })
    }

    @Test
    fun aSourceThatGivesMoreThanAskedIsCutOff() {
        var asked = 0
        val photos = runBlocking {
            PhotoWalk(100).photos("root") { id, most ->
                asked++
                if (id == "root") List(30) { folder("f$it") } else List(most + 500) { PhotoEntry("$id-$it", "x", isFolder = false, isPhoto = false) }
            }
        }!!
        assertEquals(emptyList<Photo>(), photos)
        // 20 000 entries in all, however many each folder claims to have.
        assertEquals(2, asked)
    }

    @Test
    fun equalNamesStayApartWhateverTheyAre() {
        val entries = listOf(photo("1", "a"), photo("2", "a"), photo("3", "a (2)"), photo("4", "a (2)"), photo("5", ""), photo("6", ""), folder("7", "a"), folder("8", "a"))
        val children = mapOf("root" to entries, "7" to listOf(photo("9", "a")), "8" to listOf(photo("10", "a")))
        val photos = runBlocking { PhotoWalk(10).photos("root") { id, _ -> children[id] } }!!
        assertEquals(8, photos.size)
        assertEquals(8, photos.map { it.path }.distinct().size)
        assertEquals(photos.sortedWith(compareBy(PhotoOrder.paths) { it.path }), photos)
        assertEquals(setOf("1", "2", "3", "4", "5", "6", "9", "10"), photos.map { it.id }.toSet())
    }

    // --- Home Assistant's media

    @Test
    fun aPageThatIsNoneIsNoPage() {
        assertNull(AlbumJson.parsePage(json("{}")))
        assertNull(AlbumJson.parsePage(json("""{"result":null}""")))
        assertNull(AlbumJson.parsePage(json("""{"result":[]}""")))
        assertNull(AlbumJson.parsePage(json("""{"result":"media"}""")))
        for (children in listOf("null", "{}", "\"a\"", "5", "[]", "[null, [], \"x\", 1, {}]")) {
            val page = AlbumJson.parsePage(json("""{"result":{"children":$children}}"""))!!
            assertEquals(children, emptyList<PhotoEntry>(), page.entries)
            assertEquals("", page.title)
        }
    }

    @Test
    fun namesFromHomeAssistantAreShortAndWithoutSlashes() {
        val long = "x".repeat(5_000)
        val id = "media-source://src/" + "y".repeat(1_500)
        val page = AlbumJson.parsePage(
            json(
                """{"result":{"title":"$long","children":[
                {"title":"$long","media_class":"image","media_content_id":"media-source://src/a"},
                {"title":"a/b\nc\u0000d","media_class":"image","media_content_id":"media-source://src/b"},
                {"title":"  ","media_class":"image","media_content_id":"media-source://src/dir/c.jpg"},
                {"media_class":"image","media_content_id":"$id"},
                {"title":"","can_expand":true,"media_content_id":"media-source://src/folder/"},
                {"title":7,"media_class":"image","media_content_id":"media-source://src/e"},
                {"title":"too long an id","media_class":"image","media_content_id":"media-source://src/${"z".repeat(2_100)}"}]}}""",
            ),
        )!!
        assertEquals(200, page.title.length)
        assertEquals(listOf("x".repeat(200), "a_b_c_d", "c.jpg", "y".repeat(200), "folder", "e"), page.entries.map { it.name })
        for (entry in page.entries) {
            assertFalse(entry.name, '/' in entry.name)
            assertTrue(entry.name, entry.name.isNotEmpty() && entry.name.length <= 200)
        }
    }

    @Test
    fun whatIsFolderAndWhatIsPhoto() {
        fun entry(fields: String) = AlbumJson.parsePage(json("""{"result":{"children":[{"media_content_id":"media-source://s/x",$fields}]}}"""))!!.entries.singleOrNull()
        assertTrue(entry(""""media_class":"image"""")!!.isPhoto)
        assertTrue(entry(""""media_content_type":"image/heic"""")!!.isPhoto)
        assertNull(entry(""""media_class":"image","media_content_type":"image/svg+xml""""))
        assertNull(entry(""""media_class":"video""""))
        assertNull(entry(""""media_class":"image","can_expand":"yes","media_content_type":"image/svg""""))
        // A folder of pictures is a folder.
        val both = entry(""""media_class":"image","can_expand":true""")!!
        assertTrue(both.isFolder && !both.isPhoto)
        assertTrue(entry(""""media_class":"image","can_expand":"true"""")!!.isFolder)
        assertTrue(entry(""""media_class":"image","can_expand":null""")!!.isPhoto)
    }

    @Test
    fun aPhotoIsFetchedFromNowhereButHomeAssistant() {
        val base = "http://ha.example:8123"
        fun address(url: String, from: String = base) = AlbumJson.address(json("""{"result":{"url":${JsonPrimitive(url)}}}"""), from)
        assertEquals("$base/media/a.jpg?authSig=x", address("/media/a.jpg?authSig=x"))
        assertEquals("$base/media/a.jpg", address("/media/a.jpg", "$base///"))
        // Whatever follows the slash stays behind the address that was entered.
        assertEquals("$base//other.example/a.jpg", address("//other.example/a.jpg"))
        assertEquals("$base/@other.example/a.jpg", address("/@other.example/a.jpg"))
        assertEquals("$base/\\other.example", address("/\\other.example"))
        assertEquals("HTTP://HA.EXAMPLE:8123/a.jpg", address("HTTP://HA.EXAMPLE:8123/a.jpg"))
        for (elsewhere in listOf(
            "", "a.jpg", "media/a.jpg", "http://other.example/a.jpg", "http://ha.example/a.jpg", "http://ha.example:8124/a.jpg",
            "https://ha.example:8123/a.jpg", "http://ha.example:8123@other.example/a.jpg", "http://ha.example:8123.other.example/a.jpg",
            "http://other.example#@ha.example:8123/", "http://other.example?http://ha.example:8123/", "http://ha.example:8123\\@other.example/",
            "\\\\other.example\\a.jpg", "file:///sdcard/a.jpg", "content://media/1", "javascript:alert(1)", "http:///a.jpg", "http://[::1]:8123/a.jpg",
            " http://other.example/", "http://ha.example\u0000:8123/",
        )) assertNull(elsewhere, address(elsewhere))
        assertNull(AlbumJson.address(json("""{"result":{"url":null}}"""), base))
        assertNull(AlbumJson.address(json("""{"result":{"url":["/a.jpg"]}}"""), base))
        assertNull(AlbumJson.address(json("""{"success":false}"""), base))
        assertNull(AlbumJson.address(json("""{"result":{"url":"http://ha.example:8123/a.jpg"}}"""), ""))
    }

    @Test
    fun aKeptListThatIsBrokenIsNoList() {
        for (text in listOf(
            "", "[]", "null", """{"server":"a","album":"b"}""", """{"server":"a","album":"b","photos":{}}""", """{"server":"a","album":"b","photos":[[]]}""",
            """{"server":"a","album":"b","photos":["x"]}""", """{"server":"a","album":"b","photos":[["id",["name"]]]}""",
            """{"server":1,"album":"b","photos":[],""", """{"album":"b","photos":[]}""", """{"server":"a","photos":[]}""",
        )) assertNull(text, AlbumJson.decode(text))
        val empty = AlbumJson.decode(AlbumJson.encode(AlbumIndex("", "", emptyList())))!!
        assertEquals(emptyList<Photo>(), empty.photos)
        val odd = listOf(Photo(listOf("", "a\\b", "c\u0000\u2028\uD83D\uDE00"), ""), Photo(listOf("null"), "null"))
        assertEquals(odd, AlbumJson.decode(AlbumJson.encode(AlbumIndex("s", "a", odd)))!!.photos)
    }

    @Test
    fun onlyAFolderOfSomeSourceCanBeChosen() {
        assertTrue(AlbumJson.isAlbum("media-source://" + "a".repeat(2_048 - 15)))
        assertFalse(AlbumJson.isAlbum("media-source://" + "a".repeat(2_048 - 14)))
        assertFalse(AlbumJson.isAlbum("Media-Source://a"))
        assertFalse(AlbumJson.isAlbum(" media-source://a"))
        assertEquals(PhotoKind.Folder, PhotoKind.of("uploads"))
        assertEquals(PhotoKind.Folder, PhotoKind.of("uploads:x"))
        assertEquals(PhotoKind.Folder, PhotoKind.of(" "))
    }

    // --- Names of uploaded files

    @Test
    fun anUploadedNameIsNeverAPathNorHidden() {
        val random = Random(11)
        val pieces = listOf("..", ".", "/", "\\", " ", "\u0000", "\n", "a", "ä", "\uD83D\uDE00", "\uFFFD", "\t", ".jpg", "x".repeat(100), "\u202E")
        repeat(500) {
            val sent = List(random.nextInt(8)) { pieces[random.nextInt(pieces.size)] }.joinToString("")
            for (name in UploadName.candidates(sent).take(3)) {
                assertTrue(sent, name.isNotEmpty() && name.toByteArray().size <= 200)
                assertFalse(sent, name.startsWith(".") || '/' in name || '\\' in name || name.any { it.isISOControl() })
                assertEquals(sent, name, name.trim())
            }
        }
    }

    @Test
    fun aNumberGoesBeforeTheEndingOnly() {
        assertEquals(listOf("a.tar.gz", "a.tar (2).gz"), UploadName.candidates("a.tar.gz").take(2).toList())
        assertEquals(listOf("a.", "a (2)."), UploadName.candidates("a.").take(2).toList())
        assertEquals(listOf("photo", "photo (2)"), UploadName.candidates("").take(2).toList())
        assertEquals("photo (1000)", UploadName.candidates("..").elementAt(999))
        // A name cut in the middle of a sign of several bytes keeps only whole signs.
        val cut = UploadName.clean("ä".repeat(91) + ".jpg")
        assertEquals("ä".repeat(90), cut)
    }

    // --- The names of places

    /** A list of places as scripts/place_names.py writes it: three bytes north, three east, the reach in quarters of a kilometre. */
    private fun places(vararg places: Triple<Double, Double, Double>): ByteArray = ByteArray(places.size * 7).also { data ->
        places.forEachIndexed { i, (north, east, reachKm) ->
            val up = ((north + 90) / 180 * (1 shl 24)).roundToInt().coerceIn(0, (1 shl 24) - 1)
            val across = ((east + 180) / 360 * (1 shl 24)).roundToInt().coerceIn(0, (1 shl 24) - 1)
            for (byte in 0..2) {
                data[i * 7 + byte] = (up shr (16 - 8 * byte)).toByte()
                data[i * 7 + 3 + byte] = (across shr (16 - 8 * byte)).toByte()
            }
            data[i * 7 + 6] = (reachKm * 4).roundToInt().toByte()
        }
    }

    /** Gives a single byte at a time, as a slow source may. */
    private class Dripping(data: ByteArray) : ByteArrayInputStream(data) {
        override fun read(b: ByteArray, off: Int, len: Int) = super.read(b, off, minOf(len, 1))
    }

    private fun names(data: ByteArray, lines: List<String> = List(data.size / 7) { "place $it" }, translated: Map<String, String> = emptyMap(), dripping: Boolean = false) =
        PlaceNames { file ->
            when (file) {
                "places.bin" -> if (dripping) Dripping(data) else data.inputStream()
                "names.txt" -> lines.joinToString("\n").byteInputStream()
                else -> translated[file]?.byteInputStream() ?: throw IOException("no $file")
            }
        }

    @Test
    fun withoutPlacesThereIsNoName() {
        assertNull(names(ByteArray(0)).near(50.0, 8.0, "en"))
        assertNull(names(ByteArray(6)).near(-90.0, -180.0, "en"))
        assertNull(PlaceNames { throw IOException("gone") }.near(50.0, 8.0, "en"))
        // The list of names is shorter than the list of places.
        assertNull(names(places(Triple(50.0, 8.0, 1.0)), lines = emptyList()).near(50.0, 8.0, "en"))
    }

    @Test
    fun aListCutShortIsReadAsFarAsItGoes() {
        val data = places(Triple(50.0, 8.0, 1.0), Triple(10.0, 10.0, 1.0))
        assertEquals("place 0", names(data.copyOf(data.size - 3)).near(50.0, 8.0, "en"))
        assertNull(names(data.copyOf(data.size - 3)).near(10.0, 10.0, "en"))
        assertEquals("place 1", names(data, dripping = true).near(10.0, 10.0, "en"))
    }

    @Test
    fun placesBeyondOneBlockAreFound() {
        val block = 8 * 1024
        for (count in listOf(block - 1, block, block + 1, 2 * block, 2 * block + 5)) {
            val all = Array(count) { Triple(-60.0, -100.0, 0.0) }
            all[count - 1] = Triple(48.0, 11.0, 2.0)
            assertEquals("$count places", "place ${count - 1}", names(places(*all)).near(48.01, 11.01, "en"))
            assertNull("$count places", names(places(*all)).near(0.0, 0.0, "en"))
        }
    }

    @Test
    fun atThePolesEveryLongitudeIsNear() {
        val north = names(places(Triple(89.99, 0.0, 0.0)))
        for (east in listOf(0.0, 90.0, 180.0, -180.0, -90.0, 179.99)) {
            assertEquals("$east", "place 0", north.near(89.99, east, "en"))
            assertEquals("$east", "place 0", north.near(90.0, east, "en"))
        }
        val south = names(places(Triple(-90.0, 0.0, 0.0)))
        assertEquals("place 0", south.near(-90.0, 123.0, "en"))
        assertEquals("place 0", south.near(-89.95, -77.0, "en"))
        assertNull(south.near(-89.0, 0.0, "en"))
    }

    @Test
    fun acrossTheDateLineIsNear() {
        val names = names(places(Triple(10.0, 179.99, 0.0), Triple(10.0, -179.99, 0.0), Triple(10.0, 0.0, 0.0)))
        assertEquals("place 0", names.near(10.0, 179.998, "en"))
        assertEquals("place 1", names.near(10.0, -179.998, "en"))
        assertNotNull(names.near(10.0, 180.0, "en"))
        assertNotNull(names.near(10.0, -180.0, "en"))
        assertEquals("place 0", names.near(10.0, 179.95, "en"))
        assertEquals("place 1", names.near(10.0, -179.95, "en"))
        assertNull(names.near(10.0, 179.0, "en"))
    }

    @Test
    fun aPlaceThatIsNoPlaceHasNoName() {
        val names = names(places(Triple(0.0, 0.0, 60.0), Triple(50.0, 8.0, 60.0)))
        for ((north, east) in listOf(Double.NaN to 8.0, 50.0 to Double.NaN, Double.POSITIVE_INFINITY to 8.0, 50.0 to Double.NEGATIVE_INFINITY, 5_000.0 to 8.0)) {
            assertNull("$north, $east", names.near(north, east, "en"))
        }
    }

    @Test
    fun theNearestEdgeCountsAndFarIsFar() {
        // A city with a reach of 20 km whose middle is 25 km away, and a village 8 km away.
        val names = names(places(Triple(50.0, 8.0, 20.0), Triple(50.0 + 33.0 / 111.2, 8.0, 0.0)))
        assertEquals("place 0", names.near(50.0 + 25.0 / 111.2, 8.0, "en"))
        assertEquals("place 1", names.near(50.0 + 31.0 / 111.2, 8.0, "en"))
        assertNull(names.near(50.0 + 60.0 / 111.2, 8.0, "en"))
        assertNotNull(names.near(50.0 - 34.0 / 111.2, 8.0, "en"))
        assertNull(names.near(50.0 - 36.0 / 111.2, 8.0, "en"))
    }

    @Test
    fun aNameInAnotherLanguageIsTakenByItsLineOnly() {
        val data = places(Triple(1.0, 1.0, 1.0), Triple(50.0, 8.0, 1.0))
        val translated = mapOf("names-xx.txt" to "11\tWrong\n1\tRight\n10\tWrong too", "names-yy.txt" to "")
        assertEquals("Right", names(data, translated = translated).near(50.0, 8.0, "xx"))
        assertEquals("place 0", names(data, translated = translated).near(1.0, 1.0, "xx"))
        assertEquals("place 1", names(data, translated = translated).near(50.0, 8.0, "yy"))
        assertEquals("place 1", names(data, translated = translated).near(50.0, 8.0, ""))
        assertEquals("place 1", names(data, translated = translated).near(50.0, 8.0, "../names"))
    }

    // --- What the camera noted

    @Test
    fun aDayThatCannotBeIsNoDay() {
        fun day(text: String?) = PhotoFacts.of(text, null, null).date
        for (none in listOf(
            "1825:12:31 00:00:00", "0001:01:01", "2023:02:29", "2024:00:10", "2024:10:00", "2024:10:32", "2024:1:1", "24:10:10", "02024:10:10",
            "2024:10:101", "2024 10 10", "٢٠٢٤:١٠:١٠", "-2024:10:10", "20241010", "9".repeat(5_000),
        )) assertNull(none, day(none))
        assertEquals(LocalDate.of(1826, 1, 1), day("1826:01:01 00:00:00"))
        assertEquals(LocalDate.of(2024, 2, 29), day("  2024.02.29 \u0000garbage"))
        assertEquals(LocalDate.of(2024, 12, 31), day("2024/12/31 24:61:61"))
    }

    @Test
    fun aPlaceOffTheEarthIsNoPlace() {
        for ((north, east) in listOf(
            90.0001 to 0.0, -90.0001 to 0.0, 0.0 to 180.0001, 0.0 to -180.0001, Double.POSITIVE_INFINITY to 0.0, 0.0 to Double.NEGATIVE_INFINITY,
            Double.NaN to Double.NaN, 0.0 to -0.0, -0.0 to 0.0, 1e300 to 1e300,
        )) assertEquals("$north, $east", PhotoFacts(), PhotoFacts.of(null, north, east))
        // The ends of the earth are on it, and so is a place on the equator or on the first meridian.
        for ((north, east) in listOf(90.0 to 180.0, -90.0 to -180.0, 0.0 to 0.001, 0.001 to 0.0, 90.0 to 0.0)) {
            assertEquals(PhotoFacts(null, north, east), PhotoFacts.of(null, north, east))
        }
        assertEquals(PhotoFacts(LocalDate.of(2024, 7, 9)), PhotoFacts.of("2024:07:09", 0.0, 0.0))
    }

    @Test
    fun aStoredPlaceTellsTheTownAndNotTheHouse() {
        fun degrees(stored: String): Double {
            val (count, parts) = stored.substringBefore(',').split('/').map { it.toInt() }
            assertEquals("no minutes and no seconds are kept", "0/1,0/1", stored.substringAfter(','))
            return count.toDouble() / parts
        }
        val random = Random(2)
        repeat(2_000) {
            val exact = random.nextDouble() * 360 - 180
            val kept = degrees(PhotoFacts.coarse(exact))
            // A hundredth of a degree is 1.1 km at most: near enough for the name of the town,
            assertTrue("$exact", Math.abs(Math.abs(exact) - kept) <= 0.005 + 1e-9)
            // and all houses within that hundredth are kept as the same place.
            assertEquals("$exact", kept, Math.round(kept * 100) / 100.0, 0.0)
        }
        assertEquals("5123/100,0/1,0/1", PhotoFacts.coarse(51.23456789))
        assertEquals("5123/100,0/1,0/1", PhotoFacts.coarse(-51.2251))
        assertEquals("0/100,0/1,0/1", PhotoFacts.coarse(-0.004))
        assertEquals("18000/100,0/1,0/1", PhotoFacts.coarse(179.999))
        assertEquals("9000/100,0/1,0/1", PhotoFacts.coarse(-90.0))
    }

    @Test
    fun aCaptionWithHalfAPlaceHasNoPlace() {
        val anywhere = names(places(Triple(0.0, 0.0, 60.0)))
        assertEquals(Caption(), PhotoFacts(null, 0.0, null).caption(anywhere, "en"))
        assertEquals(Caption(), PhotoFacts(null, null, 0.0).caption(anywhere, "en"))
        assertEquals(Caption("place 0"), PhotoFacts(null, 0.01, 0.01).caption(anywhere, "en"))
    }
}
