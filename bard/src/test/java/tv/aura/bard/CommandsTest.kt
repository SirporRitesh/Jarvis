package tv.aura.bard

import org.junit.Assert.assertEquals
import org.junit.Test

class CommandsTest {
    private fun all(expected: Command?, vararg said: String) =
        said.forEach { assertEquals(it, expected, parseCommand(it)) }

    @Test fun appsOpenByTheirSpokenNames() {
        all(Command.Open(TvApp.TIZENTUBE), "Open YouTube.", "launch TizenTube", "Jarvis, please open you tube")
        all(Command.Open(TvApp.PRIME), "open Prime Video", "open Amazon Prime", "start prime")
        all(Command.Open(TvApp.NETFLIX), "Netflix", "open the Netflix app please", "switch to netflix")
        all(Command.Open(TvApp.SPOTIFY), "Hey Jarvis, can you open Spotify?")
        all(Command.Open(TvApp.AIRTEL), "open Airtel Xstream", "open airtel")
        all(Command.Open(TvApp.SETTINGS), "open settings", "go to TV settings")
    }

    @Test fun moreAppsAndHowSpeechSpellsThem() {
        all(Command.Open(TvApp.ZEE5), "open Zee5", "open Zee 5", "launch zee five", "open Z5")
        all(Command.Open(TvApp.HOTSTAR), "open Hotstar", "open Jio Hotstar")
        all(Command.Open(TvApp.AIRTEL), "open Airtel Extreme")
        all(Command.Hdmi1, "switch to Airtel Extreme", "Airtel Extreme box")
    }

    @Test fun ytMeansTizenTube() = all(Command.Open(TvApp.TIZENTUBE), "open YT", "Open Y T.", "YT")

    @Test fun thePhoneCanBeAskedThingsFromTheTv() {
        all(Command.RingPhone, "ring my phone", "Find my phone.", "where is my phone")
        all(Command.StopRinging, "stop ringing", "stop the phone")
        all(Command.PhoneBattery, "is my phone charged", "phone battery", "how much battery does my phone have")
        all(Command.PhoneMessages, "any new messages", "read my notifications", "check my phone for updates",
            "any updates from my phone")
        all(Command.SendToPhone("buy milk"), "Send buy milk to my phone.")
        all(Command.SendToPhone("this"), "Jarvis, send this to my phone")
        all(null, "how do I ring a bell", "which phone should I buy", "send help")
    }

    @Test fun volumeIsSetToALevel() {
        all(Command.SetVolume(10), "volume to 10", "Set the volume to ten.", "volume 10",
            "increase the volume to 10", "turn the volume down to 10", "set volume at 10")
        all(Command.SetVolume(25), "set volume to twenty five", "volume to 25")
        all(Command.SetVolume(0), "volume zero")
    }

    @Test fun volumeMovesBySteps() {
        all(Command.StepVolume(2), "volume up", "turn it up", "louder", "turn up the volume", "increase volume")
        all(Command.StepVolume(-2), "volume down", "quieter", "turn the volume down", "lower the volume")
        all(Command.StepVolume(5), "volume up by 5", "increase the volume by five steps")
        all(Command.StepVolume(-3), "turn down the volume by 3")
    }

    @Test fun muteAndUnmute() {
        all(Command.Mute(true), "mute", "Mute the TV.")
        all(Command.Mute(false), "unmute", "unmute the sound")
    }

    @Test fun mediaKeys() {
        all(Command.Media(MediaAction.PAUSE), "pause", "pause the video")
        all(Command.Media(MediaAction.PLAY), "play", "resume")
        all(Command.Media(MediaAction.NEXT), "next", "next song", "skip")
        all(Command.Media(MediaAction.PREVIOUS), "previous", "previous video")
    }

    @Test fun home() = all(Command.Home, "go home", "Go to the home screen", "home",
        "Go back to homescreen.", "Take me back to homescreen", "take me back to the home screen",
        "go back home", "back to home", "Jarvis, can you take me to the Google home screen please",
        "return to the home page", "show me the homescreen", "homescreen", "go to the home screen now")

    @Test fun hdmiOne() {
        all(Command.Hdmi1, "HDMI 1", "Switch to HDMI one.", "switch to the HDMI1", "switch to Airtel",
            "Airtel Xstream box", "open the Airtel box", "change to Airtel Xstream")
        all(Command.Open(TvApp.AIRTEL), "open Airtel Xstream", "Airtel Xstream")
        all(null, "switch to HDMI 2", "what is HDMI 1", "my Airtel box is not working")
    }

    @Test fun knownAppsCanBeUninstalled() {
        all(Command.Uninstall(TvApp.NETFLIX), "uninstall Netflix", "Delete the Netflix app.")
        all(Command.Uninstall(TvApp.PRIME), "please delete Prime Video")
        all(null, "delete that", "uninstall settings", "uninstall SonyLIV", "how do I uninstall Netflix")
    }

    @Test fun installingOpensThePlayStore() {
        all(Command.Install(TvApp.SPOTIFY, "spotify"), "install Spotify", "download the Spotify app")
        all(Command.Install(null, "sony liv"), "Install Sony LIV.", "download sony liv from the Play Store")
        all(Command.Install(null, "vlc"), "install VLC app")
        all(null, "install a ceiling fan", "download speed is slow", "how do I install Netflix",
            "install settings", "download my photos", "install")
    }

    @Test fun vacuum() {
        all(Command.Vacuum(VacuumMove.DOCK), "send the robot to dock", "Jarvis, send the vacuum to its dock.", "dock the vacuum", "send the vacuum home",
            "Take the robot vacuum back to the charging station please", "pause the vacuum and send it to the dock", "stop the robot and dock it",
            "tell the vacuum to go home", "put the vacuum on charge")
        all(Command.Vacuum(VacuumMove.PAUSE), "pause the vacuum", "Stop the robot!", "stop the vacuum cleaner", "stop cleaning", "tell the robot to stop")
        all(Command.Media(MediaAction.PAUSE), "pause", "pause the video")
        all(Command.Home, "take me home", "go home")
        all(null, "send it home", "dock it", "which robot vacuum should I buy", "stop", "how do I stop the vacuum")
    }

    @Test fun everythingElseGoesToTheChat() {
        all(null,
            "what's new on Netflix", "should I open a Netflix account?", "how do I open settings on my phone",
            "next match of India", "play some music by Arijit Singh", "what is the volume of a sphere",
            "why is the volume so low", "pause क्या है",
            "tell me about home loans", "how do I change my home screen", "go back", "pause and think about this", "")
    }

    @Test fun hisNameIsNotPartOfTheCommand() {
        listOf("Jarvis, open Netflix", "Jarvis open Netflix", "Hey Jarvis, open Netflix", "Jervis, open Netflix", "Travis, open Netflix",
            "Travis open Netflix", "Service, open Netflix", "service open Netflix", "Davis. open Netflix", "जार्विस, open Netflix",
            "జార్విస్, open Netflix").forEach { assertEquals(it, "open Netflix", withoutName(it)) }
        assertEquals("who won today?", withoutName("Jarvis, who won today?"))
        listOf("Jarvis", "Paris weather today", "Davis won which matches", "service centre near me", "Paris, what time is it there",
            "open Netflix", "नमस्ते, कैसे हो", "volume up", "").forEach { assertEquals(it, it, withoutName(it)) }
    }

    @Test fun volumeStaysInsideTheTvsRange() {
        assertEquals(30, newLevel(Command.SetVolume(80), current = 10, max = 30))
        assertEquals(0, newLevel(Command.StepVolume(-5), current = 2, max = 30))
        assertEquals(12, newLevel(Command.StepVolume(2), current = 10, max = 30))
    }
}
