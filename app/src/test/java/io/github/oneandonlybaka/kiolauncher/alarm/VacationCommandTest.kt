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

    @Test
    fun `a vacation names at most as many alarms as there can be`() {
        fun ids(count: Int) = (1..count).joinToString(",") { "\"a$it\"" }
        val most = VacationCommand.parse("""{"until":"2027-01-09","alarms":[${ids(Alarm.MAX_ALARMS)}]}""") as VacationCommand.Enter
        assertEquals(Alarm.MAX_ALARMS, most.ids?.size)
        assertNull(VacationCommand.parse("""{"until":"2027-01-09","alarms":[${ids(Alarm.MAX_ALARMS + 1)}]}"""))
    }

    @Test
    fun `a vacation of one day and one over the leap day are vacations`() {
        val leap = LocalDate.of(2028, 2, 29)
        assertEquals(VacationCommand.Enter(AlarmPause(leap, leap), null), VacationCommand.parse("""{"from":"2028-02-29","until":"2028-02-29"}"""))
        assertEquals(VacationCommand.Enter(AlarmPause(null, last), null), VacationCommand.parse("""{"from":null,"until":"2027-01-09"}"""))
        assertNull(VacationCommand.parse("""{"from":"2027-02-29","until":"2027-03-05"}"""))
    }

    @Test
    fun `fields that are not known are no vacation`() {
        for (payload in listOf(
            """{"until":"2027-01-09","end":false}""", """{"until":"2027-01-09","ids":["work"]}""", """{"until":"2027-01-09","alarms":["work",null]}""",
            """{"until":"2027-01-09","alarms":[["work"]]}""", """{"until":"2027-01-09","alarms":{"work":true}}""", """{"end":1}""", """{"end":null}""",
            """{"END":true}""", "null", "true", "5", "\"end\"",
        )) assertNull(payload, VacationCommand.parse(payload))
    }
}
