package tv.aura.bard

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import tv.aura.link.confirmation

class AlarmsTest {
    private val now = LocalDateTime.of(2026, 12, 27, 10, 9)
    private fun all(expected: Command?, vararg said: String, at: LocalDateTime = now) =
        said.forEach { assertEquals(it, expected, parseCommand(it, at)) }
    private fun remind(day: Int, hour: Int, minute: Int, text: String) =
        Command.Remind(LocalDateTime.of(2026, 12, day, hour, minute), text, alarm = false)
    private fun alarm(day: Int, hour: Int, minute: Int) =
        Command.Remind(LocalDateTime.of(2026, 12, day, hour, minute), "", alarm = true)

    @Test fun timers() {
        all(Command.Timer(900, ""), "Set a timer for 15 minutes.", "set a 15-minute timer", "Jarvis, set a timer for fifteen minutes please",
            "15 minute timer", "timer for 15 minutes", "start a new timer for 15 mins", "Let me know in 15 minutes",
            "tell me after 15 minutes", "can you set a timer for 15 minutes?")
        all(Command.Timer(5400, ""), "set a timer for 1 hour 30 minutes", "set a timer for an hour and a half",
            "set a timer for one hour and thirty minutes", "timer for one and a half hours")
        all(Command.Timer(1800, ""), "set a timer for half an hour")
        all(Command.Timer(3600, ""), "set a timer for an hour")
        all(Command.Timer(90, ""), "set a timer for 90 seconds")
    }

    @Test fun namedTimers() = all(Command.Timer(600, "pasta"), "set a pasta timer for 10 minutes",
        "set a 10 minute pasta timer", "set a timer for 10 minutes for the pasta", "set a timer for ten minutes called pasta")

    @Test fun theUsualTimer() {
        all(Command.Timer(900, "Max's walk"), "The usual timer", "Jarvis, set the usual timer please.", "start my usual timer",
            "usual timer", "set Max's walk timer")
        all(Command.CancelAlarms("timer", "Max's walk", false), "cancel the usual timer", "cancel Max's walk timer")
        all(Command.AlarmStatus("timer", "Max's walk"), "how long is left on the usual timer")
        all(null, "what is the usual timer")
    }

    @Test fun reminders() {
        all(remind(27, 20, 0, "call Mom"), "Remind me at 8 to call Mom.", "remind me to call Mom at 8 p.m.",
            "Remind me to call Mom at 8 PM", "remind me tonight at 8 to call Mom", "remind me at eight to call Mom",
            "set a reminder for 8 pm to call Mom", "set a reminder to call Mom at 8")
        all(remind(28, 9, 0, "pay the bill"), "remind me tomorrow at 9 to pay the bill",
            "remind me to pay the bill tomorrow at 9 am", "remind me to pay the bill at 9 tomorrow morning")
        all(remind(27, 10, 29, "check the oven"), "remind me in 20 minutes to check the oven",
            "remind me to check the oven in twenty minutes")
        all(remind(27, 16, 30, "leave"), "remind me at 4:30 to leave")
        all(remind(28, 17, 0, "go"), "remind me tomorrow at 5 to go")
        all(remind(28, 8, 0, "go"), "remind me at 8 am to go") // 8 am today has gone
        all(remind(27, 10, 14, ""), "remind me in 5 minutes")
    }

    @Test fun alarms() {
        all(alarm(28, 6, 30), "wake me up at 6:30 am", "set an alarm for 6:30 a.m.", "set an alarm for tomorrow 6:30 am")
        all(alarm(28, 7, 0), "wake me up tomorrow at 7")
        all(alarm(28, 0, 0), "set an alarm for midnight")
        all(alarm(27, 12, 0), "set an alarm for noon")
    }

    @Test fun theModelsExactForm() {
        all(remind(30, 20, 0, "माँ को फ़ोन करना"), "remind me on 2026-12-30 20:00 to माँ को फ़ोन करना")
        all(alarm(30, 6, 30), "set an alarm on 2026-12-30 06:30")
        assertEquals(Command.Timer(900, ""), tvAction("DO: set a timer for 15 minutes"))
    }

    @Test fun cancelling() {
        all(Command.CancelAlarms("timer", "", false), "cancel the timer", "Stop the timer.", "delete my timer")
        all(Command.CancelAlarms("timer", "pasta", false), "cancel the pasta timer")
        all(Command.CancelAlarms("timer", "", true), "cancel all timers", "cancel all my timers", "clear my timers")
        all(Command.CancelAlarms("alarm", "", false), "turn off the alarm")
        all(Command.CancelAlarms("reminder", "", false), "cancel my reminder")
    }

    @Test fun askingWhatIsLeft() {
        all(Command.AlarmStatus("timer", ""), "how long is left?", "how much time is left on the timer", "how long left on my timer")
        all(Command.AlarmStatus("timer", "pasta"), "how long is left on the pasta timer")
        all(Command.AlarmStatus("reminder", ""), "what reminders do I have", "list my reminders")
        all(Command.AlarmStatus("timer", ""), "show my timers", "do I have any timers")
    }

    @Test fun mail() = all(Command.PhoneMail, "any new mail?", "check my email", "Do I have any new emails",
        "check Gmail", "open Gmail", "read my mail", "any new mails")

    @Test fun talkAboutTimeIsNotATimer() = all(null,
        "how do I set a timer for 10 minutes", "how long is left in the match", "how long", "set a timer",
        "remind me to call Mom", "remind me to call Mom at home", "what is a timer", "remind me what we talked about",
        "how long is the flight to Delhi", "set a timer for 0 minutes", "remind me today at 8 am to go",
        "remind me at 25 to go", "tell me about 15 minute cities", "how do I check my email")

    @Test fun lateAtNight() {
        val late = LocalDateTime.of(2026, 12, 27, 22, 0)
        all(remind(28, 2, 0, "go"), "remind me at 2 to go", at = late)
        all(remind(28, 0, 0, "go"), "remind me tonight at 12 to go", at = late)
    }

    @Test fun whatIsConfirmed() {
        fun said(kind: String, name: String, seconds: Int? = null) = confirmation(tv.aura.link.Alarm(1, 0, kind, name), seconds, "10:24 am")
        assertEquals("Pasta timer set for 15 minutes. I will tell you at 10:24 am.", said("timer", "pasta", 900))
        assertEquals("Timer set for 15 minutes. I will tell you at 10:24 am.", said("timer", "", 900))
        assertEquals("Reminder set for 10:24 am: call Mom.", said("reminder", "call Mom"))
        assertEquals("Alarm set for 10:24 am.", said("alarm", ""))
    }

    @Test fun emptyPromisesAreCaught() {
        listOf("Certainly, Sir. I will let you know at 10:24.", "I’ll remind you in 15 minutes.",
            "I've set a timer for you.", "Your timer is set, Sir.", "I have set your alarm for 7 am.").forEach {
            assertEquals(it, NO_PROMISE, honest(it))
        }
        listOf("India won by 5 wickets.", "I can set a timer if you tell me how long.", "Your phone can hold timers.",
            "Shall I look up tomorrow's match?").forEach { assertEquals(it, it, honest(it)) }
    }
}
