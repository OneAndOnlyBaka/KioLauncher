// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.alarm

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VacationCommandTest {
    private val first = LocalDate.of(2027, 1, 1)
    private val last = LocalDate.of(2027, 1, 9)

    @Test
    fun entersAVacationForAllOrForSomeAlarms() {
        assertEquals(VacationCommand.Enter(AlarmPause(first, last), null), VacationCommand.parse("""{"from":"2027-01-01","until":"2027-01-09"}"""))
        assertEquals(
            VacationCommand.Enter(AlarmPause(null, last), setOf("work", "alarm_2")),
            VacationCommand.parse("""{"until":"2027-01-09","alarms":["work","alarm_2","work"]}"""),
        )
    }

    @Test
    fun endsIt() = assertEquals(VacationCommand.End, VacationCommand.parse("""{"end":true}"""))

    @Test
    fun refusesAnythingElse() {
        val bad = listOf(
            "", "end", "[]", "{}", """{"end":false}""", """{"end":"true"}""", """{"end":true,"until":"2027-01-09"}""",
            """{"from":"2027-01-01"}""", """{"from":"2027-01-09","until":"2027-01-01"}""", """{"form":"2027-01-01","until":"2027-01-09"}""",
            """{"until":"2027-01-09","alarms":[]}""", """{"until":"2027-01-09","alarms":"work"}""", """{"until":"2027-01-09","alarms":["Bad Id"]}""",
            """{"until":"2027-01-09","alarms":[1]}""", """{"until":"2027-01-09","alarms":null}""", """{"until":"+999999999-12-31"}""",
            """{"until":"2027-01-09"}""" + " ".repeat(5_000),
        )
        for (payload in bad) assertNull(payload.trim(), VacationCommand.parse(payload))
    }
}
