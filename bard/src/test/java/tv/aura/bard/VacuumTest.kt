package tv.aura.bard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.aura.link.Link

class VacuumTest {
    private val token = ByteArray(16) { 0xa1.toByte() }

    /** A robot that answers with [states] in turn, staying at the last one. */
    private inner class Fake(vararg states: Int) {
        val left = states.toMutableList()
        val moves = mutableListOf<String>()
        val robot = Miio("111", token) { packet, places ->
            if (packet.contentEquals(HELLO)) listOf(HELLO.copyOf(8) + byteArrayOf(0, 0, 0, 111, 0, 0, 0, 5) + ByteArray(16) to "192.168.1.9")
            else {
                assertEquals(listOf("192.168.1.9"), places)
                val asked = unpack(token, packet)
                val id = Regex("\"id\": (\\d+)").find(asked)!!.groupValues[1]
                val result = if ("get_properties" in asked) """[{"siid": 2, "piid": 1, "code": 0, "value": ${if (left.size > 1) left.removeAt(0) else left[0]}}]"""
                else """{"code": 0}""".also { moves += Regex("\"siid\": (\\d+), \"aiid\": (\\d+)").find(asked)!!.destructured.let { (s, a) -> "$s.$a" } }
                listOf(pack(token, 111, 6, """{"id": $id, "result": $result}""") to "192.168.1.9")
            }
        }
        fun move(move: VacuumMove) = move(robot, move) {}
        fun follow(wanted: () -> Boolean = { true }) = follow(robot, wanted) {}
    }

    @Test fun messagesAreTheSameAsThePcs() {
        val pc = Link.unhex("21310050000000000000006f000000070de418fbf9732ff98afdfcecab7e2b62e10ecc63c7fcf9400e06904ca56c4ad1e63cbe3c5b6a2c84cc2da4a748b82b5944e6a269d4b6568c8469522900648b9e")
        val said = """{"id": 1, "method": "miIO.info", "params": []}"""
        assertTrue(pc.contentEquals(pack(token, 111, 7, said)))
        assertEquals(said, unpack(token, pc))
        assertThrows(IllegalArgumentException::class.java) { unpack(ByteArray(16), pc) }
    }

    @Test fun pausing() {
        Fake(6, 6, 1).run { assertEquals("The vacuum is paused.", move(VacuumMove.PAUSE)); assertEquals(listOf("2.2"), moves) }
        Fake(6).run { assertTrue("not stopped" in move(VacuumMove.PAUSE)) }
        for (s in 0..2) Fake(s).run { assertTrue("not cleaning" in move(VacuumMove.PAUSE)); assertEquals(emptyList<String>(), moves) }
    }

    @Test fun docking() {
        Fake(6, 6, 3).run { assertEquals(GOING, move(VacuumMove.DOCK)); assertEquals(listOf("3.1"), moves) }
        Fake(1).run { assertTrue("not set off" in move(VacuumMove.DOCK)) }
        Fake(4).run { assertTrue("already" in move(VacuumMove.DOCK)); assertEquals(emptyList<String>(), moves) }
        Fake(8).run { move(VacuumMove.DOCK); assertEquals(emptyList<String>(), moves) }
    }

    /** A robot whose settings can be read, written and refused. */
    private inner class Whole(vararg change: Pair<Spot, Int>, val stubborn: Boolean = false, val stuck: Boolean = false) {
        val state = (mapOf(Spot.STATUS to 4, Spot.FAULT to 2105, Spot.MODE to 1, Spot.AREA to 0, Spot.BATTERY to 100, Spot.TANK to 3, Spot.CLOTH to 1,
            Spot.SUCTION to 1, Spot.WATER to 2, Spot.BUILDING_MAP to 0, Spot.NEW_MAP to 0) + change).toMutableMap()
        val sent = mutableListOf<String>()
        val robot = Miio("111", token) { packet, _ ->
            if (packet.contentEquals(HELLO)) listOf(HELLO.copyOf(8) + byteArrayOf(0, 0, 0, 111, 0, 0, 0, 5) + ByteArray(16) to "192.168.1.9")
            else {
                val asked = unpack(token, packet)
                val spots = Regex("\"siid\": (\\d+), \"piid\": (\\d+)(?:, \"value\": (\\d+))?").findAll(asked).map { m ->
                    Spot.entries.first { it.siid == m.groupValues[1].toInt() && it.piid == m.groupValues[2].toInt() } to m.groupValues[3].toIntOrNull() }.toList()
                val result = when {
                    "get_properties" in asked -> spots.joinToString(",", "[", "]") { (s, _) -> """{"siid": ${s.siid}, "piid": ${s.piid}, "code": 0, "value": ${state[s]}}""" }
                    "set_properties" in asked -> { spots.forEach { (s, v) -> sent += "$s=$v"; if (!stubborn) state[s] = v!! }; "[]" }
                    else -> { sent += Regex("\"siid\": \\d+, \"aiid\": \\d+").find(asked)!!.value; if (!stuck) state[Spot.STATUS] = 6; """{"code": 0}""" }
                }
                listOf(pack(token, 111, 6, """{"id": ${Regex("\"id\": (\\d+)").find(asked)!!.groupValues[1]}, "result": $result}""") to "192.168.1.9")
            }
        }
        fun start(clean: Clean) = startClean(robot, clean) {}
    }
    private val go = "\"siid\": 2, \"aiid\": 1"

    @Test fun startingTheUsual() {
        Whole().run {
            assertEquals("The vacuum has started: the whole house, vacuum and mop, strong suction, high water.", start(USUAL_CLEAN))
            assertEquals("only what differs is changed", listOf("SUCTION=2", go), sent)
        }
        Whole().run { start(Clean(0, 3)); assertEquals(listOf("MODE=0", "SUCTION=3", go), sent) }
        Whole(Spot.TANK to 2).run { start(Clean(2, null, 0)); assertEquals(listOf("MODE=2", "WATER=0", go), sent) }
    }

    @Test fun notStartedUnlessAllIsWell() {
        for (bad in listOf(Spot.STATUS to 6, Spot.STATUS to 8, Spot.FAULT to 512, Spot.BATTERY to 10, Spot.BUILDING_MAP to 1, Spot.NEW_MAP to 1,
            Spot.AREA to 7, Spot.TANK to 0, Spot.CLOTH to 0)) Whole(bad).run {
            assertTrue("$bad", "started" !in start(USUAL_CLEAN).replace("not started", ""))
            assertEquals("$bad", emptyList<String>(), sent)
        }
        Whole(stubborn = true).run { assertTrue("did not accept" in start(USUAL_CLEAN)); assertEquals(listOf("SUCTION=2"), sent) }
        Whole(stuck = true).run { assertTrue("not set off" in start(USUAL_CLEAN)) }
    }

    @Test fun nothingElseCanBeWritten() {
        for (spot in Spot.entries - setOf(Spot.MODE, Spot.SUCTION, Spot.WATER)) Whole().run {
            assertThrows(IllegalArgumentException::class.java) { robot.set(mapOf(spot to 1)) }
            assertEquals(emptyList<String>(), sent)
        }
    }

    @Test fun followedHome() {
        Fake(3, 3, 4).run { assertNull(follow()); assertEquals(emptyList<String>(), moves) }
        Fake(3, 1, 3, 4).run { assertNull(follow()); assertEquals(listOf("3.1"), moves) }
        Fake(3, 1).run { assertEquals(LOST, follow()); assertEquals(listOf("3.1"), moves) }
        Fake(3, 6).run { assertNull("put back to work", follow()); assertEquals(emptyList<String>(), moves) }
        Fake(1).run { assertNull("another command came", follow { false }); assertEquals(emptyList<String>(), moves) }
    }
}
