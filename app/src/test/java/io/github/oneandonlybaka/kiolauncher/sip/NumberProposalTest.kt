// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sip

import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.sip.NumberProposal.Change
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NumberProposalTest {
    private val config = Config(
        sipDoorName = "Street", sipDoorNumber = "20", sipDoorButtons = listOf("Open=#1"), doorCamera = "rtsp://cam.example/x",
        moreDoors = listOf(DoorStation(3, "Garden", "21", buttons = listOf("Gate=#8"))), sipTargets = listOf("Office=30", "Kitchen=31"),
    )

    private fun parse(text: String) = NumberProposal.parse(text)

    @Test
    fun onlyNamesAndNumbersAreTakenOver() {
        val proposal = parse("""{"id":"a","targets":["Office=40"],"doors":[{"slot":1,"name":"Front","number":"22","call":""}]}""")!!
        val after = proposal.appliedTo(config)
        assertEquals(config.copy(sipDoorName = "Front", sipDoorNumber = "22", sipTargets = listOf("Office=40")), after)
    }

    @Test
    fun everythingThatWouldChangeIsShown() {
        val proposal = parse(
            """{"id":"a","targets":["Office=40","Hall=33"],"doors":[{"slot":1,"name":"Street","number":"20","call":"50"},
                {"slot":2,"name":"Yard","number":"24","call":""},{"slot":3,"name":"Gate","number":"21","call":""}]}""",
        )!!
        assertEquals(
            listOf(
                Change("Street", true, "20", "20 · 50"), Change("Yard", true, null, "Yard · 24"), Change("Gate", true, "Garden · 21", "Gate · 21"),
                Change("Office", false, "30", "40"), Change("Hall", false, null, "33"), Change("Kitchen", false, "31", null),
            ),
            proposal.changes(config),
        )
        assertEquals(emptyList<Change>(), proposal.changes(proposal.appliedTo(config)))
        // The same name twice, one of them gone: both are shown.
        val twice = Config(sipTargets = listOf("A=1", "A=2"))
        assertEquals(listOf(Change("A", false, "2", null)), parse("""{"id":"a","targets":["A=1"]}""")!!.changes(twice))
        // The order alone shows nothing and changes nothing anybody could be deceived by.
        assertEquals(emptyList<Change>(), parse("""{"id":"a","targets":["A=2","A=1"]}""")!!.changes(twice))
    }

    @Test
    fun theFirstDoorCannotBecomeEveryCaller() {
        fun opens(config: Config, number: String = "", call: String = "", slot: Int = 1) =
            parse("""{"id":"a","doors":[{"slot":$slot,"name":"Street","number":"$number","call":"$call"}]}""")!!.opensToAll(config)
        assertTrue(opens(config))
        assertTrue(opens(config.copy(sipDoorButtons = emptyList())))
        assertTrue(opens(config.copy(doorCamera = "")))
        assertFalse(opens(config, number = "22"))
        assertFalse(opens(config, call = "22"))
        // Nothing hangs on it, it is another door, or somebody at the tablet wanted it so.
        assertFalse(opens(config.copy(sipDoorButtons = emptyList(), doorCamera = "")))
        assertFalse(opens(config, slot = 3))
        assertFalse(opens(config.copy(sipDoorNumber = "")))
    }

    @Test
    fun codesStayWithTheNumbersTheyWereEnteredFor() {
        fun moves(door: String, at: Config = config) = parse("""{"id":"a","doors":[{$door}]}""")!!.movesCodes(at)
        assertTrue(moves(""""slot":1,"name":"Street","number":"22","call":"" """))
        assertTrue("another number to call is enough", moves(""""slot":1,"name":"Street","number":"20","call":"66" """))
        assertTrue(moves(""""slot":3,"name":"Garden","number":"20","call":"" """))
        assertFalse(moves(""""slot":1,"name":"Front","number":"20","call":"" """))
        assertFalse(moves(""""slot":2,"name":"Yard","number":"24","call":"" """))
        // Without codes there is nothing to give away; without a number every caller could have had them.
        assertFalse(moves(""""slot":1,"name":"Street","number":"22","call":"" """, config.copy(sipDoorButtons = emptyList())))
        assertFalse(moves(""""slot":1,"name":"Street","number":"22","call":"" """, config.copy(sipDoorNumber = "")))
    }

    @Test
    fun aDoorWithoutNumbersOnlyGetsAnotherName() {
        val proposal = parse("""{"id":"a","doors":[{"slot":1,"name":"Front"}]}""")!!
        assertEquals(config.copy(sipDoorName = "Front"), proposal.appliedTo(config))
        assertEquals(listOf(Change("Front", true, "Street · 20", "Front · 20")), proposal.changes(config))
        assertFalse(proposal.impossible(config))
    }

    @Test
    fun nothingButNamesAndNumbersGetsThrough() {
        assertNotNull(parse("""{"id":"a"}"""))
        val door = """"name":"D","number":"1","call":"""""
        for (bad in listOf(
            "", "[]", "{}", """{"id":""}""", """{"id":1}""", """{"id":"a","other":1}""", """{"id":"a","targets":"A=1"}""", """{"id":"a","targets":["A"]}""",
            """{"id":"a","targets":["A=1 2"]}""", """{"id":"a","targets":["A=1@evil.example"]}""", """{"id":"a","targets":["A=1","A=1"]}""", """{"id":"a","targets":[1]}""", """{"id":"a","targets":null}""",
            """{"id":"a","targets":["\u202eA=1"]}""", """{"id":"a","targets":["A\nB=1"]}""", """{"id":"a","targets":["${"A".repeat(100)}=1"]}""",
            """{"id":"a","targets":[${(1..9).joinToString { "\"A$it=1\"" }}]}""", """{"id":"a","doors":[{"slot":0,$door}]}""", """{"id":"a","doors":[{"slot":7,$door}]}""",
            """{"id":"a","doors":[{"slot":1,$door,"buttons":["Open=#1"]}]}""", """{"id":"a","doors":[{"slot":1,$door,"camera":"rtsp://evil.example/"}]}""",
            """{"id":"a","doors":[{"slot":1,$door},{"slot":1,$door}]}""", """{"id":"a","doors":[{"slot":1,"name":"D","number":"sip:1@x","call":""}]}""",
            """{"id":"a","doors":[{"slot":1,"name":"D","number":"1"}]}""", """{"id":"a","doors":[{"slot":1,"name":"${"D".repeat(41)}","number":"1","call":""}]}""",
            """{"id":"a","targets":["${"A".repeat(9000)}"]}""",
        )) assertNull(bad.take(80), parse(bad))
    }
}
