package tv.aura.bard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CleanTest {
    private fun order(said: String) = parseCommand(said) as? Command.Clean

    /** Says each thing in turn and returns the last step. */
    private fun talk(first: String, vararg answers: String): CleanStep {
        var step: CleanStep = question(order(first)!!.clean)
        for (answer in answers) step = hear((step as CleanStep.Ask).clean, answer)
        return step
    }
    private fun ask(step: CleanStep) = (step as CleanStep.Ask).say

    @Test fun ordersToClean() {
        for (said in listOf("start the vacuum", "Jarvis, start the robot vacuum please", "turn on the vacuum", "clean the house", "vacuum the whole house",
            "start cleaning", "start the vacuuming", "run the robot", "tell the vacuum to clean the house")) assertEquals(said, Command.Clean(Clean()), order(said))
        assertEquals(Command.Clean(Clean(1)), order("vacuum and mop the house"))
        assertEquals(Command.Clean(Clean(2)), order("mop the floor"))
        assertEquals(Command.Clean(Clean(1, 3, 0)), order("vacuum and mop the house on turbo with low water"))
        assertEquals(Command.Clean(Clean(null, 0)), order("start the vacuum on silent mode"))
        for (said in listOf("start the usual cleaning", "do the usual clean", "run the vacuum with the usual settings")) assertEquals(said, Command.Clean(USUAL_CLEAN, whole = true), order(said))
        assertEquals(3, order("start the usual cleaning on turbo")!!.clean.suction)
        for (said in listOf("clean the kitchen", "vacuum the living room", "mop my bedroom and the hall")) assertTrue(said, order(said)!!.room)
        for (said in listOf("start the car", "clean", "vacuum", "how do I clean the house", "which vacuum has the strongest suction", "set the usual timer",
            "what is a vacuum", "is the water clean", "start", "clean energy news")) assertNull(said, order(said))
    }

    @Test fun everyOptionIsAskedThenConfirmed() {
        assertTrue("vacuum, mop, or both" in ask(talk("start the vacuum")))
        assertTrue("Which suction" in ask(talk("start the vacuum", "both")))
        assertTrue("How much water" in ask(talk("start the vacuum", "both", "strong")))
        assertEquals("That is the whole house, vacuum and mop, strong suction, high water. Shall I start?", ask(talk("start the vacuum", "both", "strong", "high")))
        assertEquals(CleanStep.Start(USUAL_CLEAN), talk("start the vacuum", "Both.", "Strong", "High, please.", "Yes, start it."))
        assertEquals(CleanStep.Start(USUAL_CLEAN), talk("start the vacuum", "the usual", "हाँ"))
        assertEquals(CleanStep.Start(Clean(0, 1)), talk("start the vacuum", "just vacuum", "normal", "go ahead"))
        assertEquals(CleanStep.Start(Clean(2, null, 1)), talk("mop the house", "medium", "ok"))
        assertEquals("both at once", CleanStep.Start(Clean(1, 2, 1)), talk("start the vacuum", "vacuum and mop", "medium suction and medium water", "sure"))
        assertEquals("a bare medium is the suction", 2 to null, (talk("start the vacuum", "both", "medium") as CleanStep.Ask).clean.let { it.suction to it.water })
        assertEquals("changed at the end", CleanStep.Start(Clean(1, 3, 2)), talk("start the vacuum", "the usual", "make it turbo", "yes"))
    }

    @Test fun nothingStartsWithoutAClearYes() {
        for (said in listOf("no", "Cancel.", "stop", "never mind", "don't", "नहीं")) assertTrue(said, talk("start the vacuum", "the usual", said) is CleanStep.Drop)
        assertTrue("yes is not an answer to which", talk("start the vacuum", "yes") is CleanStep.Ask)
        assertTrue(ask(talk("start the vacuum", "purple")).startsWith("Sorry"))
        assertTrue(talk("start the vacuum", "purple", "banana") is CleanStep.Drop)
        for (said in listOf("pause the video", "open Netflix", "what is the weather like in Pune today")) assertEquals(said, CleanStep.Leave, talk("start the vacuum", "the usual", said))
        for (said in listOf("the usual", "hmm", "yesterday was fine")) assertTrue(said, talk("start the vacuum", "the usual", said) !is CleanStep.Start)
    }

    @Test fun theModelCannotStartItByItself() {
        assertEquals(Command.Clean(Clean()), tvAction("DO: start the usual cleaning"))
        assertEquals(Command.Clean(Clean()), tvAction("DO: vacuum and mop the house on turbo with high water"))
        assertEquals(Command.Vacuum(VacuumMove.DOCK), tvAction("DO: dock the vacuum"))
    }
}
