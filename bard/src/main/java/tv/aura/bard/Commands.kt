package tv.aura.bard

import java.time.LocalDateTime
import java.time.ZoneId
import tv.aura.link.figures

enum class TvApp(val pkg: String, val label: String) {
    TIZENTUBE("io.gh.reisxd.tizentube.cobalt", "TizenTube"),
    PRIME("com.amazon.amazonvideo.livingroom", "Prime Video"),
    NETFLIX("com.netflix.ninja", "Netflix"),
    SPOTIFY("com.spotify.tv.android", "Spotify"),
    AIRTEL("tv.airtel.xstream.tvapp", "Airtel Xstream"),
    SETTINGS("com.android.tv.settings", "TV Settings"),
    ZEE5("com.graymatrix.did", "ZEE5"),
    HOTSTAR("in.startv.hotstar", "JioHotstar"),
}

enum class MediaAction { PLAY, PAUSE, NEXT, PREVIOUS }

sealed interface Command {
    data class Open(val app: TvApp) : Command
    data class SetVolume(val level: Int) : Command
    data class StepVolume(val steps: Int) : Command
    data class Mute(val on: Boolean) : Command
    data class Media(val action: MediaAction) : Command
    data object Home : Command
    data object Hdmi1 : Command
    data class Uninstall(val app: TvApp) : Command
    /** [app] is null when it is not one we know, and the store is searched for [name]. */
    data class Install(val app: TvApp?, val name: String) : Command

    /** An order to clean. What is not said yet is asked. [whole] means nothing needs asking; [room] that only part was wanted. */
    data class Clean(val clean: tv.aura.bard.Clean, val whole: Boolean = false, val room: Boolean = false) : Command

    /** Things done by the phone app or the vacuum, which take a moment to answer. */
    sealed interface Phone : Command
    data class Vacuum(val move: VacuumMove) : Phone
    data class RunClean(val clean: tv.aura.bard.Clean) : Phone
    data object RingPhone : Phone
    data object StopRinging : Phone
    data object PhoneBattery : Phone
    data object PhoneMessages : Phone
    data class SendToPhone(val text: String) : Phone
    data object PhoneMail : Phone
    data class Timer(val seconds: Int, val name: String) : Phone
    /** At a time of day, in India. An [alarm] has no words. */
    data class Remind(val at: LocalDateTime, val text: String, val alarm: Boolean) : Phone
    /** [kind] is "timer", "alarm" or "reminder". */
    data class CancelAlarms(val kind: String, val name: String, val all: Boolean) : Phone
    data class AlarmStatus(val kind: String, val name: String) : Phone
}

val india: ZoneId = ZoneId.of("Asia/Kolkata")

private const val STEP = 2 // for "volume up" with no number

private val appNames = mapOf(
    "youtube" to TvApp.TIZENTUBE, "you tube" to TvApp.TIZENTUBE, "yt" to TvApp.TIZENTUBE, "y t" to TvApp.TIZENTUBE,
    "tizentube" to TvApp.TIZENTUBE, "tizen tube" to TvApp.TIZENTUBE,
    "prime video" to TvApp.PRIME, "prime" to TvApp.PRIME,
    "amazon prime" to TvApp.PRIME, "amazon prime video" to TvApp.PRIME,
    "netflix" to TvApp.NETFLIX, "spotify" to TvApp.SPOTIFY,
    "airtel" to TvApp.AIRTEL, "airtel xstream" to TvApp.AIRTEL, "xstream" to TvApp.AIRTEL,
    "airtel extreme" to TvApp.AIRTEL, // how speech often spells it
    "zee5" to TvApp.ZEE5, "zee 5" to TvApp.ZEE5, "z5" to TvApp.ZEE5, "z 5" to TvApp.ZEE5,
    "hotstar" to TvApp.HOTSTAR, "jio hotstar" to TvApp.HOTSTAR, "jiohotstar" to TvApp.HOTSTAR,
    "settings" to TvApp.SETTINGS, "tv settings" to TvApp.SETTINGS,
)

private val lead = Regex("^(?:(?:hey |ok |okay )?jarvis |please |can you |could you )+")
private val tail = Regex("(?: please| sir| jarvis| for me| now)+$")

// "Airtel Xstream" alone is the app; the box on HDMI 1 needs "box" or "switch to".
private val hdmi = Regex(
    "(?:(?:switch|change|go|open|show)(?: to)? )?(?:the )?(?:hdmi ?1|(?:airtel(?: xstream| extreme)?|xstream) box)" +
        "|(?:switch|change) (?:over )?to (?:the )?airtel(?: xstream| extreme)?",
)
private val uninstall = Regex("(?:uninstall|delete) (?:the )?(.+?)(?: app)?")
private val install = Regex("(?:install|download) (?:the )?(.+?)(?: app)?(?: (?:from|on) (?:the )?play store)?")
// Words that mean a sentence about something else, not the name of an app.
private val notInNames = setOf("a", "an", "my", "some", "this", "that", "it", "is", "are", "of", "for", "app")

internal const val ROBOT = "(?:the |my |our )?(?:robot vacuum|vacuum cleaner|robot cleaner|robot|vacuum|hoover)"
private const val DOCK = "(?:back )?(?:(?:to|on|onto|in) )?(?:(?:the|its|his) )?(?:dock|docking station|home|base|charger|charging (?:dock|station)|charge)"
private val dockVacuum = Regex(
    "(?:(?:pause|stop) $ROBOT and )?(?:(?:send|take|bring|get|put|return) (?:$ROBOT|it) $DOCK|(?:dock|charge) (?:$ROBOT|it)|tell $ROBOT to (?:go $DOCK|dock|charge))",
)
private val pauseVacuum = Regex("(?:pause|stop|halt) $ROBOT(?: cleaning)?|(?:pause|stop) (?:the )?(?:cleaning|vacuuming|mopping|cleanup)|tell $ROBOT to (?:pause|stop)(?: cleaning)?")

private val ring = Regex("(?:ring|find|call) (?:my |the )?phone|where is my phone|make my phone ring")
private val stopRing = Regex("stop ringing(?: (?:my |the )?phone)?|stop (?:my|the) phone(?: ringing)?")
private val phoneBattery = Regex(
    "is my phone (?:charged|charging)|(?:my )?phone(?: s)? battery(?: level)?|what is (?:my )?phone(?: s)? battery" +
        "(?: level)?|how much (?:battery|charge) (?:does my phone have|is (?:left )?(?:on|in) my phone)",
)
private val phoneMessages = Regex(
    "(?:any|read|show|check)(?: me)?(?: my)?(?: new)? (?:phone )?(?:messages|notifications)(?: on my phone)?" +
        "|(?:any updates|check for updates) (?:from|on) my phone|check my phone(?: for updates)?",
)
private val phoneMail = Regex(
    "(?:(?:do i have |is there |are there )?any |read |show |check |open )(?:me )?(?:my )?(?:new )?(?:e ?mails?|mails?|gmail)",
)
// Matched against the words as said, so what is sent keeps its spelling.
private val send = Regex("(?i)^\\s*(?:(?:hey |ok )?jarvis[, ]+)?send (.+?) to my phone[.!]?\\s*$")

private val open = Regex("(?:(?:open|launch|start|go to|switch to) )?(?:the )?(.+?)(?: app)?")
private val set = Regex("(?:(?:set|change|put|turn|increase|decrease|raise|lower|reduce)(?: up| down)? )?(?:the )?volume(?: up| down)?(?: to| at)? (\\d{1,3})")
private const val BY = "(?: by (\\d{1,3})(?: steps?)?)?"
private val up = Regex("(?:(?:volume up|(?:turn|push) (?:up (?:the )?volume|(?:the )?volume up|it up)|(?:increase|raise) (?:the )?volume)$BY|louder)")
private val down = Regex("(?:(?:volume down|turn (?:down (?:the )?volume|(?:the )?volume down|it down)|(?:decrease|lower|reduce) (?:the )?volume)$BY|quieter|softer)")
private val mute = Regex("(un)?mute(?: (?:the )?(?:tv|volume|sound))?")
private val media = Regex("(pause|play|resume|next|skip|previous)(?: (?:the )?(?:video|music|song|track|episode))?")
private val home = Regex(
    "(?:(?:go|get|take|bring|return|switch|head|show|open|exit|back)(?: me)?(?: back)?(?: to)?" +
        "(?: the| my)?(?: google(?: tv)?)? )?home(?: ?screen| ?page)?",
)

/** [said] as plain lower-case words, with figures for numbers and without his name or a "please". */
internal fun plain(said: String) = figures(
    said.lowercase().replace(Regex("[^a-z0-9 ]"), " ").trim().replace(Regex(" +"), " ").replace(lead, "").replace(tail, ""),
)

/**
 * The TV action in [said], or null if it should go to the chat. The whole sentence has to be the command,
 * so a question that merely mentions Netflix or volume is still answered.
 */
fun parseCommand(said: String, now: LocalDateTime = LocalDateTime.now(india)): Command? {
    send.find(said)?.let { return Command.SendToPhone(it.groupValues[1]) }
    parseAlarm(said, now)?.let { return it }
    val text = plain(said)
    // Stripping symbols would empty Hindi or Telugu, leaving stray English words to act as a command.
    if (said.any { it.isLetter() && it !in 'a'..'z' && it !in 'A'..'Z' }) return null
    // "it" is only the vacuum when the vacuum was named.
    if (dockVacuum.matches(text) && Regex("vacuum|robot|hoover").containsMatchIn(text)) return Command.Vacuum(VacuumMove.DOCK)
    if (pauseVacuum.matches(text)) return Command.Vacuum(VacuumMove.PAUSE)
    parseClean(text)?.let { return it }
    set.matchEntire(text)?.let { return Command.SetVolume(it.groupValues[1].toInt()) }
    up.matchEntire(text)?.let { return Command.StepVolume(it.groupValues[1].toIntOrNull() ?: STEP) }
    down.matchEntire(text)?.let { return Command.StepVolume(-(it.groupValues[1].toIntOrNull() ?: STEP)) }
    mute.matchEntire(text)?.let { return Command.Mute(it.groupValues[1].isEmpty()) }
    media.matchEntire(text)?.let {
        return Command.Media(when (it.groupValues[1]) {
            "pause" -> MediaAction.PAUSE
            "play", "resume" -> MediaAction.PLAY
            "previous" -> MediaAction.PREVIOUS
            else -> MediaAction.NEXT
        })
    }
    if (home.matches(text)) return Command.Home
    if (hdmi.matches(text)) return Command.Hdmi1
    if (ring.matches(text)) return Command.RingPhone
    if (stopRing.matches(text)) return Command.StopRinging
    if (phoneBattery.matches(text)) return Command.PhoneBattery
    if (phoneMail.matches(text)) return Command.PhoneMail
    if (phoneMessages.matches(text)) return Command.PhoneMessages
    uninstall.matchEntire(text)?.let { match ->
        // Only apps we know: "delete that" is for the chat.
        return appNames[match.groupValues[1]]?.takeIf { it != TvApp.SETTINGS }?.let(Command::Uninstall)
    }
    install.matchEntire(text)?.let { match ->
        val name = match.groupValues[1]
        val app = appNames[name]
        val words = name.split(" ")
        val isName = app != null || (words.size <= 3 && words.none { it in notInNames })
        return if (isName && app != TvApp.SETTINGS) Command.Install(app, name) else null
    }
    return open.matchEntire(text)?.let { appNames[it.groupValues[1]] }?.let(Command::Open)
}

private val called = Regex("^\\s*(?:(?:hey|hi|ok|okay|hello)[, ]+)?([\\p{L}\\p{M}]+)([,.!:]?)\\s+(\\S.*)$", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val indianJarvis = Regex("(?:जा|ज़ा|चा)र्?[वब]ि[सशज]़?|జార్వి[సశ]్?|జా?ర్విస్")
private val soundsLike = setOf("travis", "service", "services", "harvest", "nervous", "jarvish", "java", "charles", "job")

/** [heard] without his own name in front, which speech often spells as another word. */
fun withoutName(heard: String): String {
    val (word, mark, rest) = called.find(heard)?.destructured ?: return heard
    val name = word.lowercase()
    val far = distance(name, "jarvis")
    if (far <= 1 || indianJarvis.matches(word)) return rest
    // Could be a real word ("Davis won", "service centre"), so there has to be another sign it was his name.
    val maybe = name in soundsLike || (far == 2 && 'v' in name)
    return if (maybe && (mark.isNotEmpty() || (parseCommand(rest) != null && parseCommand(heard) == null))) rest else heard
}

private fun distance(a: String, b: String): Int {
    var row = IntArray(b.length + 1) { it }
    for (i in a.indices) {
        val next = IntArray(b.length + 1)
        next[0] = i + 1
        for (j in b.indices) next[j + 1] = minOf(next[j] + 1, row[j + 1] + 1, row[j] + if (a[i] == b[j]) 0 else 1)
        row = next
    }
    return row[b.length]
}

fun newLevel(command: Command, current: Int, max: Int): Int = when (command) {
    is Command.SetVolume -> command.level
    is Command.StepVolume -> current + command.steps
    else -> current
}.coerceIn(0, max)
