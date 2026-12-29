// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.photos

import java.io.File
import java.io.InputStream
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoFactsTest {
    private val names = PlaceNames { File("src/main/assets/places/$it").inputStream() }

    @Test
    fun theDayOfTheShot() {
        fun day(text: String?) = PhotoFacts.of(text, null, null).date
        assertEquals(LocalDate.of(2024, 7, 9), day("2024:07:09 18:30:01"))
        assertEquals(LocalDate.of(2024, 7, 9), day("2024-07-09T18:30:01+02:00"))
        assertEquals(LocalDate.of(2024, 7, 9), day("2024:07:09"))
        for (none in listOf(null, "", "0000:00:00 00:00:00", "    :  :     :  :  ", "2024:13:40 10:00:00", "2024:07:091", "yesterday")) assertNull(day(none))
    }

    @Test
    fun whateverTheParserThrowsThereAreJustNoFacts() {
        for (thrown in listOf(OutOfMemoryError(), StackOverflowError(), IllegalStateException())) {
            assertEquals(PhotoFacts(), PhotoFacts.read(object : InputStream() { override fun read(): Int = throw thrown }))
        }
    }

    @Test
    fun aPlaceIsOnlyTakenWhole() {
        assertEquals(PhotoFacts(null, 51.3, 7.2), PhotoFacts.of(null, 51.3, 7.2))
        for ((north, east) in listOf(51.3 to null, null to 9.5, 0.0 to 0.0, 91.0 to 7.0, 53.0 to 181.0, Double.NaN to 7.0)) {
            assertEquals(PhotoFacts(), PhotoFacts.of(null, north, east))
        }
    }

    @Test
    fun placesHaveTheirNameInTheLanguageOfTheTablet() {
        assertEquals("München", names.near(48.137, 11.575, "de"))
        assertEquals("Munich", names.near(48.137, 11.575, "fr"))
        assertEquals("Monachium", names.near(48.137, 11.575, "pl"))
        assertEquals("Kassel", names.near(51.316, 9.496, "de"))
        assertEquals("Kassel", names.near(51.316, 9.496, "xx"))
    }

    @Test
    fun theOutskirtsBelongToTheCity() {
        // Spandau, nearer to the middle of Falkensee than to that of Berlin.
        assertEquals("Berlin", names.near(52.535, 13.200, "de"))
        assertEquals("Sydney", names.near(-33.857, 151.215, "de"))
    }

    @Test
    fun smallVillagesAreFoundToo() {
        // A few hundred people each, or fewer.
        assertEquals("Gimmelwald", names.near(46.546, 7.892, "de"))
        assertEquals("Hallstatt", names.near(47.562, 13.649, "de"))
    }

    @Test
    fun farFromAnywhereThereIsNoName() {
        assertNull(names.near(45.0, -40.0, "de"))
        assertNull(names.near(-90.0, 0.0, "de"))
        assertNull(names.near(90.0, 180.0, "de"))
    }

    @Test
    fun overTheDateLine() {
        // Two shores of the same strait in Fiji, one on each side of the line.
        assertEquals(names.near(-16.78, 179.99, "en"), names.near(-16.78, -179.99, "en"))
    }

    @Test
    fun aCaptionTellsWhatIsKnown() {
        val day = LocalDate.of(2024, 7, 9)
        assertEquals(Caption("Kassel", day), PhotoFacts(day, 51.316, 9.496).caption(names, "de"))
        assertEquals(Caption(null, day), PhotoFacts(day).caption(names, "de"))
        assertEquals(Caption(), PhotoFacts().caption(names, "de"))
    }

    @Test
    fun aDayThatHasNotComeYetIsNotWrittenOnThePrint() {
        val today = LocalDate.of(2026, 12, 31)
        fun shown(day: LocalDate) = PhotoFacts(day, 51.316, 9.496).caption(names, "de", today)
        // The day after is still taken: the camera may be in a time zone ahead of the tablet's.
        for (past in listOf(LocalDate.of(1826, 1, 1), today.minusDays(1), today, LocalDate.of(2027, 1, 1))) assertEquals(Caption("Kassel", past), shown(past))
        for (ahead in listOf(LocalDate.of(2027, 1, 2), LocalDate.of(2028, 2, 29), LocalDate.of(9999, 12, 31))) assertEquals(Caption("Kassel"), shown(ahead))
        // What the camera wrote is still read, whatever the tablet's clock says on that day.
        assertEquals(LocalDate.of(9999, 12, 31), PhotoFacts.of("9999:12:31 23:59:59", null, null).date)
    }
}
