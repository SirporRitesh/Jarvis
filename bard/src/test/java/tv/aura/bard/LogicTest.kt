package tv.aura.bard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    @Test fun headingsBulletsAndParagraphs() {
        val blocks = parseAnswer("## Match\nHe plays today.\n\n* **Time:** 7 PM\n- Venue\n1. First").blocks
        assertEquals(
            listOf(Kind.HEADING, Kind.TEXT, Kind.BULLET, Kind.BULLET, Kind.NUMBERED),
            blocks.map { it.kind })
        assertEquals("**Time:** 7 PM", blocks[2].text)
        assertEquals("1.", blocks[4].marker)
    }

    @Test fun imagesMarkerIsRemovedAndRemembered() {
        val answer = parseAnswer("Northern lights.\n[[images]]")
        assertTrue(answer.wantsImages)
        assertEquals(1, answer.blocks.size)
        assertFalse(parseAnswer("No pictures.").wantsImages)
    }

    @Test fun boldSplitsIntoSpans() {
        assertEquals(listOf("a " to false, "b" to true, " c" to false), spans("a **b** c"))
        assertEquals(listOf("2 ** 3" to false), spans("2 ** 3"))
    }

    @Test fun speechEndsAfterQuietThatFollowsSpeech() {
        val end = SpeechEnd()
        repeat(10) { assertFalse(end.feed(100)) }   // quiet before speaking
        repeat(5) { assertFalse(end.feed(5000)) }   // speaking
        repeat(19) { assertFalse(end.feed(100)) }
        assertTrue(end.feed(100))                    // 2 s of quiet
        assertTrue(end.heard)
    }

    @Test fun noiseMuchQuieterThanTheVoiceCountsAsQuiet() {
        val end = SpeechEnd()
        repeat(10) { assertFalse(end.feed(12000)) }  // speaking close to the mic
        repeat(19) { assertFalse(end.feed(2500)) }   // the TV carries on
        assertTrue(end.feed(2500))
    }

    @Test fun aSofterWordDoesNotCountAsQuiet() {
        val end = SpeechEnd()
        repeat(5) { assertFalse(end.feed(12000)) }
        repeat(30) { assertFalse(end.feed(4000)) }
    }

    @Test fun silenceGivesUpAfterThreeSeconds() {
        val end = SpeechEnd()
        repeat(29) { assertFalse(end.feed(50)) }
        assertTrue(end.feed(50))
        assertFalse(end.heard)
    }

    @Test fun recordingStopsAtTenSeconds() {
        val end = SpeechEnd()
        repeat(99) { assertFalse(end.feed(5000)) }
        assertTrue(end.feed(5000))
    }

    @Test fun aSearchRequestIsToldApartFromAnAnswer() {
        assertEquals(
            SearchStep("Let me check.", "Finn Allen next match"),
            searchStep("SAY: Let me check.\nSEARCH: Finn Allen next match\n"))
        assertEquals(SearchStep("", "weather Ravet"), searchStep("**SEARCH:** weather Ravet"))
        assertEquals(null, searchStep("Hello! How can I help?"))
        assertEquals(null, searchStep("Type SEARCH: in the box."))
    }

    @Test fun searchesUntilTheModelAnswers() {
        val replies = ArrayDeque(listOf("SAY: Checking.\nSEARCH: one", "SAY: Trying again.\nSEARCH: two", "Done."))
        val said = mutableListOf<String>()
        val result = converse(
            ask = { _, _ -> replies.removeFirst() },
            search = { Found("about $it", listOf("$it.jpg")) },
            say = { said += it })
        assertEquals("Done.", result.reply)
        assertEquals(listOf("Checking.", "Trying again."), said)
        assertEquals(listOf("two.jpg", "one.jpg"), result.images)
    }

    @Test fun theThirdSearchIsTheLast() {
        var searches = 0
        val result = converse(
            ask = { _, mayS -> if (mayS) "SEARCH: again" else "Best I have." },
            search = { searches++; Found("nothing", emptyList()) },
            say = {})
        assertEquals(3, searches)
        assertEquals("Best I have.", result.reply)
    }

    @Test fun aFailedSearchIsReportedToTheModel() {
        val seen = mutableListOf<String>()
        converse(
            ask = { notes, _ -> seen += notes; if (notes.isEmpty()) "SEARCH: x" else "Sorry." },
            search = { throw Trouble("Can't reach Search.") },
            say = {})
        assertTrue("Can't reach Search." in seen.last())
    }

    @Test fun theModelCanAskForATvActionInAnyLanguage() {
        val result = converse(ask = { _, _ -> "DO: switch to HDMI 1" }, search = { Found("", emptyList()) }, say = {})
        assertEquals(Command.Hdmi1, result.action)
    }

    @Test fun searchResultsCannotWorkTheTv() {
        val replies = ArrayDeque(listOf("SEARCH: x", "DO: mute"))
        val result = converse(ask = { _, _ -> replies.removeFirst() }, search = { Found("page", emptyList()) }, say = {})
        assertEquals(null, result.action)
    }

    @Test fun theModelCannotRemoveOrInstallApps() {
        assertEquals(null, tvAction("DO: uninstall Netflix"))
        assertEquals(null, tvAction("DO: install Spotify"))
        assertEquals(null, tvAction("You can DO: mute"))
    }

    @Test fun markdownIsNotReadAloud() {
        assertEquals("Next match\nTime: 7 PM", spokenText("## Next match\n- **Time:** 7 PM\n[[images]]"))
    }

    @Test fun theVoiceFollowsTheScript() {
        assertEquals("en-GB", spokenLanguage("Good evening, Sir."))
        assertEquals("hi-IN", spokenLanguage("आज कोई मैच नहीं है, Sir."))
        assertEquals("te-IN", spokenLanguage("ఈ రోజు మ్యాచ్ లేదు."))
    }

    @Test fun speechIsSentOneShortPieceAtATime() {
        assertEquals(listOf("Hello, Sir.", "One. Two.", "Three is longer."),
            speechChunks("Hello, Sir. One. Two.\nThree is longer.", max = 16))
        assertEquals(listOf("नमस्ते।", "ठीक है।"), speechChunks("नमस्ते। ठीक है।", max = 8))
        assertEquals(emptyList<String>(), speechChunks("  \n "))
    }
}
