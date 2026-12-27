package tv.aura.phone

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.aura.link.*
import java.time.ZoneId
import java.time.ZonedDateTime

class AlarmsTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(day: Int, hour: Int, minute: Int) = ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()
    private val now = at(27, 10, 9)
    private val pasta = Alarm(1, at(27, 10, 24), "timer", "pasta")
    private val laundry = Alarm(2, at(27, 11, 9), "timer", "laundry")
    private val mom = Alarm(3, at(27, 20, 0), "reminder", "call Mom")
    private val every = listOf(pasta, laundry, mom)

    @Test fun lengthsAreSpoken() {
        assertEquals("15 minutes", length(900))
        assertEquals("1 hour 30 minutes", length(5400))
        assertEquals("1 minute 30 seconds", length(90))
        assertEquals("1 second", length(1))
        assertEquals("less than a second", length(0))
    }

    @Test fun timesNameTheDayWhenItIsNotToday() {
        assertEquals("10:24 am", clock(at(27, 10, 24), now, zone))
        assertEquals("9:00 am tomorrow", clock(at(28, 9, 0), now, zone))
        assertEquals("8:00 pm on Wednesday 30 December", clock(at(30, 20, 0), now, zone))
    }

    @Test fun savedAndReadBack() {
        val odd = Alarm(4, 5, "reminder", "a\tb\nमाँ")
        assertEquals(every + odd.copy(name = "a b माँ"), decode(encode(every + odd)))
        assertEquals(emptyList<Alarm>(), decode(""))
        assertEquals(listOf(pasta), decode("junk\n" + encode(listOf(pasta))))
    }

    @Test fun chosenByKindAndName() {
        assertEquals(listOf(pasta, laundry), choose(every, "timer", ""))
        assertEquals(listOf(pasta), choose(every, "timer", "Pasta"))
        assertEquals(listOf(mom), choose(every, "reminder", "mom"))
        assertEquals(emptyList<Alarm>(), choose(every, "alarm", ""))
    }

    @Test fun whatIsLeftIsSaid() {
        assertEquals("The pasta timer has 15 minutes left.", status(every, "timer", "pasta", now, zone))
        assertEquals("You have 2 timers.\n- pasta timer: 15 minutes left\n- laundry timer: 1 hour left", status(every, "timer", "", now, zone))
        assertEquals("Your reminder, call Mom, is at 8:00 pm.", status(every, "reminder", "", now, zone))
        assertEquals("You have no timers running.", status(listOf(mom), "timer", "", now, zone))
        assertEquals("I can’t find a rice timer.", status(every, "timer", "rice", now, zone))
        assertEquals("You have no alarms set.", status(every, "alarm", "", now, zone))
    }

    @Test fun whatIsAnnounced() {
        assertEquals("Sir, your pasta timer is done.", announcement(pasta))
        assertEquals("Sir, your timer is done.", announcement(pasta.copy(name = "")))
        assertEquals("Sir, it's time for Max's walk.", announcement(pasta.copy(name = "Max's walk")))
        assertEquals("Sir, a reminder: call Mom.", announcement(mom))
        assertEquals("Sir, this is the reminder you asked for.", announcement(mom.copy(name = "")))
        assertEquals("Sir, your alarm.", announcement(Alarm(5, 0, "alarm", "")))
    }
}
