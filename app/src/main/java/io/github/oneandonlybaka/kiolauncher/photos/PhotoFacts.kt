// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.photos

import android.media.ExifInterface
import java.io.File
import java.io.InputStream
import java.time.DateTimeException
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** What is written on a print: where and when the photo was taken, as far as that is known. */
data class Caption(val place: String? = null, val date: LocalDate? = null)

/** What the camera noted in the file besides the picture; the rest of its notes is not looked at. */
data class PhotoFacts(val date: LocalDate? = null, val latitude: Double? = null, val longitude: Double? = null) {
    /**
     * A day after [today] comes from a camera whose clock was wrong and is left out; the day after still counts,
     * as the camera may be in a time zone ahead. Judged here and not when reading, so that a copy stored while the
     * tablet's own clock was behind keeps its day.
     */
    fun caption(names: PlaceNames, language: String, today: LocalDate = LocalDate.now()) = Caption(
        if (latitude != null && longitude != null) names.near(latitude, longitude, language) else null,
        date?.takeIf { !it.isAfter(today.plusDays(1)) },
    )

    /** Adds the facts to the picture in [file], the place only to about a kilometre: enough for the town, not for the house. False if that failed; the file may then be damaged. */
    fun writeTo(file: File): Boolean {
        if (date == null && latitude == null) return true
        return try {
            val exif = ExifInterface(file)
            if (date != null) exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "%04d:%02d:%02d 00:00:00".format(Locale.ROOT, date.year, date.monthValue, date.dayOfMonth))
            if (latitude != null && longitude != null) {
                exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE, coarse(latitude))
                exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, if (latitude < 0) "S" else "N")
                exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE, coarse(longitude))
                exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, if (longitude < 0) "W" else "E")
            }
            exif.saveAttributes()
            true
        } catch (e: Exception) {
            false
        }
    }

    companion object {
        private const val PARTS = 100
        // Not \d: on Android that takes the digits of every script.
        private val DAY = Regex("""([0-9]{4})[:\-./]([0-9]{2})[:\-./]([0-9]{2})([^0-9].*)?""")

        /** The first photograph is from about then; a camera that was never set tells of year 0. */
        private const val FIRST_YEAR = 1826

        fun read(picture: InputStream): PhotoFacts = try {
            val exif = ExifInterface(picture)
            val place = FloatArray(2)
            val placed = exif.getLatLong(place)
            of(exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL), place[0].toDouble().takeIf { placed }, place[1].toDouble().takeIf { placed })
        } catch (e: Exception) {
            // Notes nobody can read are as good as none. What the parser throws at a broken file is not laid down.
            PhotoFacts()
        } catch (e: OutOfMemoryError) {
            // It believes the lengths written in the file, and a forged one may ask for more than there is.
            PhotoFacts()
        } catch (e: StackOverflowError) {
            PhotoFacts()
        }

        internal fun of(taken: String?, latitude: Double?, longitude: Double?): PhotoFacts {
            // Without reception some cameras write zeros, which is a place in the sea off Africa.
            val real = latitude != null && longitude != null && abs(latitude) <= 90 && abs(longitude) <= 180 && (latitude != 0.0 || longitude != 0.0)
            return PhotoFacts(day(taken), latitude.takeIf { real }, longitude.takeIf { real })
        }

        private fun day(taken: String?): LocalDate? {
            val (year, month, day) = DAY.matchEntire(taken?.trim().orEmpty())?.destructured ?: return null
            return try {
                LocalDate.of(year.toInt(), month.toInt(), day.toInt()).takeIf { it.year >= FIRST_YEAR }
            } catch (e: DateTimeException) {
                null
            }
        }

        internal fun coarse(degrees: Double) = "${(abs(degrees) * PARTS).roundToInt()}/$PARTS,0/1,0/1"
    }
}
