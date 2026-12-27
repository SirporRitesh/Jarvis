package tv.aura.phone

import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test
import tv.aura.link.AlarmOrder

class OrdersTest {
    private val now = LocalDateTime.of(2026, 12, 28, 21, 5)
    private fun all(expected: Order?, vararg said: String) = said.forEach { assertEquals(it, expected, understand(it, now)) }
    private fun call(name: String) = Order.Call(name, false)

    @Test fun calls() {
        all(call("arjun"), "Call Arjun.", "Hey Jarvis, call Arjun please", "phone Arjun", "ring Arjun", "Give Arjun a call", "give Arjun a ring",
            "make a call to Arjun", "Can you call Arjun for me?", "Jarvis I want to call Arjun", "call Arjun now", "dial Arjun", "call up Arjun")
        all(call("mummy"), "call my Mummy")
        all(call("rahul sharma"), "Call Rahul Sharma")
        all(Order.Call("papa", true), "Call Papa on speaker", "call papa on speakerphone", "call papa on loudspeaker")
        all(Order.Dial("9876543210"), "call 98765 43210", "Dial 9876543210")
        all(Order.Dial("112"), "call 112")
        all(null, "call me", "ring my phone", "call it", "who should I call", "what is a phone call", "how do I call Arjun", "call")
    }

    @Test fun timeAndDate() {
        all(Order.Answer("It is 9:05 pm, Sir."), "What's the time?", "what time is it", "what’s the time now", "Jarvis, tell me the time", "time", "what is the time")
        all(Order.Answer("It is Monday, 28 December, Sir."), "What's the date?", "what's today's date", "what day is it", "what day is it today", "what is the date today", "which day is today".replace(" is today", " is it"))
        all(Order.Answer("Tomorrow is Tuesday, 29 December."), "what day is it tomorrow", "what day is tomorrow", "what's tomorrow's date")
        all(null, "what's the time in London", "what is a date", "what time does the match start")
    }

    @Test fun theTimersFromTheTvWorkHereToo() {
        all(Order.Timed(AlarmOrder.Timer(900, "")), "set a timer for 15 minutes", "Hey Jarvis, set a timer for fifteen minutes")
        all(Order.Timed(AlarmOrder.Timer(900, "Max's walk")), "the usual timer")
        all(Order.Timed(AlarmOrder.Remind(LocalDateTime.of(2026, 12, 29, 6, 30), "", true)), "wake me up at 6:30 am", "set an alarm for 6:30 am")
        all(Order.Timed(AlarmOrder.CancelAlarms("timer", "", false)), "cancel the timer")
        all(Order.Timed(AlarmOrder.AlarmStatus("timer", "")), "how long is left on the timer")
        // A reminder that mentions calling somebody must not call them.
        all(Order.Timed(AlarmOrder.Remind(LocalDateTime.of(2026, 12, 29, 8, 0), "call Papa", false)), "remind me to call Papa at 8 am")
    }

    @Test fun sums() {
        all(Order.Answer("96."), "what's 12 times 8", "12 x 8", "What is 12 × 8?", "twelve into eight")
        all(Order.Answer("360."), "what is 15% of 2,400", "15 percent of 2400")
        all(Order.Answer("800."), "20 percent off 1000")
        all(Order.Answer("3.333."), "10 divided by 3")
        all(Order.Answer("0.3."), "what's 0.1 plus 0.2")
        all(Order.Answer("minus 5."), "10 minus 15")
        all(Order.Answer("12,34,567."), "1234560 + 7")
        all(Order.Answer("Nothing can be divided by zero, Sir."), "5 divided by 0")
        all(null, "what is 5", "what is 3 and a half times bigger")
    }

    @Test fun phoneThings() {
        all(Order.Battery, "how much battery do I have left", "what's my battery level", "battery", "battery percentage", "how much battery is left on my phone")
        all(Order.Torch(true), "turn on the torch", "switch the flashlight on", "torch on")
        all(Order.Torch(false), "turn off the flashlight", "turn the torch off")
        all(Order.Nothing, "never mind", "cancel", "Stop.", "no thanks".removeSuffix(" thanks"))
        all(null, "", "who won the match yesterday", "turn on the lights", "play some music")
    }

    private fun person(name: String, vararg numbers: String = arrayOf("1")) = Person(name, numbers.map { Number(it, "Mobile") })
    private val often = listOf("Vikram", "CC", "Mummy", "Papa", "Arjun", "Anita")
    private val people = listOf("Vikram", "CC ❤", "Mummy", "Papa", "Arjun", "Anita Shah", "Rahul Sharma", "Rahul Verma", "Rohan Mom", "Dr Mehta", "Duck Store", "Sneha")
        .map { person(it) }
    private fun sure(heard: String): String? = (find(heard, people, often) as? Found.One)?.takeIf { it.sure }?.person?.name

    @Test fun aNameIsFoundHoweverItIsSpelt() {
        for (heard in listOf("CC", "c c", "C.C.", "see see", "cece")) assertEquals(heard, "CC ❤", sure(heard))
        for (heard in listOf("mommy", "mom", "mumma")) assertEquals(heard, "Mummy", sure(heard))
        for (heard in listOf("Arjun", "Arjoon", "Arjan")) assertEquals(heard, "Arjun", sure(heard))
    }

    @Test fun nobodyIsCalledByGuesswork() {
        assertEquals(listOf("Rahul Sharma", "Rahul Verma"), (find("Rahul", people, often) as Found.Many).people.map { it.name })
        assertEquals("Rahul Verma", sure("rahul verma"))
        assertEquals(Found.One(person("Sneha"), sure = false), find("Sinha", people, often))
        for (heard in listOf("Batman", "", "the bank")) assertEquals(heard, Found.None, find(heard, people, often))
        assertEquals("one of the six who is not in the contacts", Found.None, find("Arjun", listOf(person("Papa")), often))
    }

    @Test fun peopleSavedByTheOwnerComeFirst() {
        fun whatsApp(name: String) = person(name).copy(saved = false)
        val all = listOf(whatsApp("Arjun Khanna CISF"), person("Arjun Mehta"), whatsApp("Sonu (Arjun Sir)"), whatsApp("Arjun Rao"), whatsApp("Vikram"))
        for (heard in listOf("Arjun", "arjoon", "Arjun Mehta")) assertEquals(heard, "Arjun Mehta", (find(heard, all, listOf("Arjun")) as Found.One).person.name)
        assertEquals("not only for those called most", "Arjun Mehta", (find("Arjun", all, emptyList()) as Found.One).person.name)
        assertEquals("more of the name still reaches the others", "Arjun Rao", (find("Arjun Rao", all, listOf("Arjun")) as Found.One).person.name)
        assertEquals("Vikram", (find("Vikram", all, emptyList()) as Found.One).person.name)
        assertTrue(merge(listOf(whatsApp("Papa"), person("Papa"))).single().saved)
    }

    @Test fun readingNotifications() {
        all(Order.Notices(), "Can you read my notifications?", "read my notifications", "read out my notifications", "do I have any notifications", "any new notifications",
            "what are my notifications", "check my notifications", "read me my latest notifications", "show my notifications", "any updates on my phone")
        all(Order.Notices(messages = true), "read my messages", "any new messages?", "do I have any texts")
        all(Order.Notices("whatsapp"), "read my WhatsApp messages", "any new WhatsApp", "read my notifications from WhatsApp", "check my whatsapp")
        all(Order.Notices("gmail"), "any new mail?", "read my emails", "check my Gmail")
        all(null, "open WhatsApp", "WhatsApp", "send a message to Papa", "what is a notification sound", "show me", "read", "any", "turn off my notifications", "youtube")
    }

    @Test fun whatIsReadOut() {
        val all = listOf(Notice("w", "WhatsApp", "Papa: call me", true), Notice("w", "WhatsApp", "Papa: call me", true), Notice("g", "Gmail", "Bank: your statement", false))
        assertEquals("You have 2 notifications, Sir.\n- WhatsApp. Papa: call me\n- Gmail. Bank: your statement", readOut(all, Order.Notices(), false))
        assertEquals("You have 1 message, Sir.\n- WhatsApp. Papa: call me", readOut(all, Order.Notices(messages = true), false))
        assertEquals("You have 1 notification from Gmail, Sir.\n- Bank: your statement", readOut(all, Order.Notices("gmail"), false))
        assertEquals("You have no new notifications from Slack, Sir.", readOut(all, Order.Notices("slack"), false))
        val locked = readOut(all, Order.Notices(), true)
        assertEquals("You have 2 notifications, from WhatsApp, Gmail. Unlock your phone and I will read them, Sir.", locked)
        val many = readOut((1..9).map { Notice("x", "X", "note $it", false) }, Order.Notices(), false)
        assertTrue(many, many.startsWith("You have 9 notifications, Sir. The latest 5:") && many.lines().size == 6)
    }

    @Test fun aRealContactBeatsASoundAlike() {
        assertEquals("Sasha", (find("Sasha", people + person("Sasha"), often) as Found.One).person.name)
        assertEquals("Mom", (find("mom", people + person("Mom"), often) as Found.One).person.name)
    }

    @Test fun theSecondGuessCanBeTheRightOne() {
        fun name(vararg guesses: String) = (best(guesses.toList(), now, people, often).second as Order.Call).name
        assertEquals("sneha", name("call Niagara", "call Sneha"))
        assertEquals("arjun", name("call Arjun", "call Anita"))
        assertEquals("call Niagara" to null, best(listOf("call Niagara"), now, people, often).let { it.first to null })
        assertEquals(Order.Timed(AlarmOrder.Timer(300, "")), best(listOf("said a timer for 5 minutes", "set a timer for 5 minutes"), now, people, often).second)
        assertNull(best(emptyList(), now, people, often).second)
    }

    @Test fun choosing() {
        val names = listOf("Rahul Sharma", "Rahul Verma")
        assertEquals(1, choice("Verma", names)); assertEquals(0, choice("the first one", names)); assertEquals(1, choice("Rahul Verma", names))
        assertNull(choice("Rahul", names)); assertNull(choice("third", names)); assertNull(choice("", names))
        assertEquals(1, choice("work", listOf("Mobile", "Work")))
    }

    @Test fun yesAndNo() {
        for (said in listOf("no", "No, stop!", "cancel", "don't", "wrong person", "yes no wait")) { assertTrue(said, isNo(said)); assertFalse(said, isYes(said)) }
        for (said in listOf("yes", "Yeah.", "okay", "go ahead")) assertTrue(said, isYes(said))
        for (said in listOf("", "Arjun", "noon")) { assertFalse(said, isNo(said)); assertFalse(said, isYes(said)) }
    }

    @Test fun oneContactFromTwoAccounts() {
        val twice = listOf(Person("Papa", listOf(Number("+91 98765 43210", "Mobile"))), Person("papa", listOf(Number("9876543210", "Mobile", true), Number("020 1234", "Home"))), Person("Nobody", emptyList()))
        assertEquals(listOf(Person("Papa", listOf(Number("9876543210", "Mobile", true), Number("020 1234", "Home")))), merge(twice))
    }
}
