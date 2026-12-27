package tv.aura.phone

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import tv.aura.link.AlarmOrder
import tv.aura.link.figures
import tv.aura.link.parseAlarm

// What Jarvis on the phone understands. All of it is worked out here: no AI and no internet.

sealed interface Order {
    data class Timed(val order: AlarmOrder) : Order
    data class Call(val name: String, val speaker: Boolean) : Order
    data class Dial(val number: String) : Order
    data class Answer(val say: String) : Order
    data class Torch(val on: Boolean) : Order
    data object Battery : Order
    /** Read out what is in the notification shade: from one [app], only [messages], or everything. */
    data class Notices(val app: String? = null, val messages: Boolean = false) : Order
    data object Nothing : Order
}

const val UNKNOWN = "I can’t answer that one on the phone yet, Sir. I can make calls, tell the time, do sums, and set timers, alarms and reminders, and read your notifications."

private val lead = Regex("^(?:(?:hey|hi|ok|okay) )?(?:jarvis )?(?:(?:please|can you|could you|will you|would you|i want to|i want you to|i need to) )*")
private val tail = Regex("(?: please| sir| jarvis| for me| now| right now)+$")
private val call = Regex("(?:(?:make|place|start) (?:a )?(?:phone |voice )?call to|give(?=.* a (?:call|ring)$)|call up|call|phone|ring|dial) (.+?)(?: a (?:call|ring))?(?: up)?( on (?:the |my )?(?:speaker(?: ?phone)?|loud ?speaker))?")
private val notPeople = setOf("it", "me", "that", "this", "phone", "my phone", "the phone", "back", "someone", "somebody")
private val time = Regex("(?:(?:what|whats|tell me)(?: is)? )?(?:the )?(?:current )?time(?: is it)?(?: now)?|what time is it")
private val date = Regex("(?:(?:what|whats|tell me|which)(?: is)? )?(?:the |todays |today s )?(?:date|day)(?: is)?(?: it)?(?: today)?")
private val tomorrow = Regex("(?:what|whats|which) (?:is )?(?:the )?(?:date|day) (?:is )?(?:it )?tomorrow|(?:what|whats) tomorrows (?:date|day)")
private val battery = Regex("(?:(?:what|whats|how much|how is|check)(?: is)? )?(?:my |the )?(?:phones? )?(?:battery|charge)(?: level| percentage| percent)?(?: is| do i have| have i got)?(?: left)?(?: on (?:my |the )?phone)?")
private val torch = Regex("(?:(?:turn|switch) (on|off) (?:the |my )?(?:torch|flash ?light)|(?:turn|switch) (?:the |my )?(?:torch|flash ?light) (on|off)|(?:torch|flash ?light) (on|off))")
private const val APPS = "whats ?app|gmail|g ?mail|instagram|telegram|signal|slack|linkedin|facebook|messenger|snapchat|discord|youtube|teams|outlook"
private val notices = Regex("(?:(?:read|show|check|tell|get|open)(?: out)?(?: me)?(?: out)?|do i have|are there|is there|have i got|what are|whats|what is|what|any)?(?: any)?(?: of)?(?: all)?(?: the| my)?(?: new| latest| recent| unread| last)?" +
    "(?: ($APPS))? ?(notifications?|messages?|texts?|text messages?|sms|e ?mails?|mails?|updates)?(?: (?:from|on|in) (?:my )?($APPS|phone))?(?: do i have| have i got)?(?: out loud| aloud| out)?")
private val stop = Regex("(?:never ?mind|cancel|stop|nothing|go away|close|shut up|be quiet|no|thats all|thank you|thanks)")
private const val N = "(-?\\d+(?:\\.\\d+)?)"
private val percent = Regex("$N ?(?:%|percent) (?:of|off) $N")
private val sum = Regex("$N ?(\\+|-|\\*|/|x|×|÷|plus|and|minus|less|times|into|multiplied by|divided by|over) ?$N")
private val sumLead = Regex("^(?:(?:what|whats|how much|calculate|work out|tell me)(?: is| s)? )?")

private val dayWords = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH)

/** What [said] asks for, or null if it is something Jarvis cannot do here. The whole sentence has to fit. */
fun understand(said: String, now: LocalDateTime): Order? {
    parseAlarm(said, now)?.let { return Order.Timed(it) }
    val raw = said.lowercase().replace(Regex("['’]"), "").replace(Regex("(?<=\\d),(?=\\d)"), "").replace(Regex("[?!,]|\\.(?!\\d)"), " ")
        .replace(Regex(" +"), " ").trim().replace(lead, "").replace(tail, "").trim()
    call.matchEntire(raw)?.let { match ->
        val name = match.groupValues[1].removePrefix("my ").removePrefix("to ").trim()
        if (name in notPeople || match.groupValues[1] in notPeople) return null
        val number = figures(name).replace(Regex("[ -]"), "")
        if (Regex("\\+?\\d{3,}").matches(number)) return Order.Dial(number)
        return Order.Call(name, match.groupValues[2].isNotEmpty())
    }
    val text = figures(raw)
    if (time.matches(text)) return Order.Answer("It is ${now.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)).lowercase()}, Sir.")
    if (tomorrow.matches(text)) return Order.Answer("Tomorrow is ${now.plusDays(1).format(dayWords)}.")
    if (date.matches(text)) return Order.Answer("It is ${now.format(dayWords)}, Sir.")
    if (battery.matches(text)) return Order.Battery
    torch.matchEntire(text)?.let { return Order.Torch("on" in it.groupValues.drop(1)) }
    if (stop.matches(text)) return Order.Nothing
    notices.matchEntire(text)?.let { match ->
        val (before, what, after) = match.destructured
        val app = before.ifEmpty { after.takeIf { it != "phone" }.orEmpty() }.replace(" ", "")
        return when {
            app == "gmail" || "mail" in what -> Order.Notices("gmail")
            // "Open WhatsApp" is not a wish to have it read out.
            app.isNotEmpty() -> if (what.isNotEmpty() || Regex("\\b(?:read|any|check|new)\\b").containsMatchIn(text)) Order.Notices(app) else null
            what.isEmpty() -> null
            what.startsWith("message") || what.startsWith("text") || what == "sms" -> Order.Notices(messages = true)
            else -> Order.Notices()
        }
    }
    return arithmetic(text.replace(sumLead, "").removeSuffix(" equal").removeSuffix(" equals"))?.let { Order.Answer(it) }
}

private fun arithmetic(text: String): String? {
    percent.matchEntire(text)?.let { (_, part, whole) ->
        val share = part.toBigDecimal() * whole.toBigDecimal() / BigDecimal(100)
        return "${shown(if (" off " in text) whole.toBigDecimal() - share else share)}."
    }
    val (left, sign, right) = sum.matchEntire(text)?.destructured ?: return null
    val a = left.toBigDecimal()
    val b = right.toBigDecimal()
    val result = when (sign) {
        "+", "plus", "and" -> a + b
        "-", "minus", "less" -> a - b
        "/", "÷", "divided by", "over" -> if (b.signum() == 0) return "Nothing can be divided by zero, Sir." else a.divide(b, 6, RoundingMode.HALF_UP)
        else -> a * b
    }
    return "${shown(result)}."
}

private operator fun MatchResult.component1() = value
private operator fun MatchResult.component2() = groupValues[1]
private operator fun MatchResult.component3() = groupValues[2]

private fun shown(number: BigDecimal): String {
    val short = number.setScale(3, RoundingMode.HALF_UP).stripTrailingZeros()
    val (whole, rest) = (short.abs().toPlainString() + ".").split('.')
    // Grouped as in India: 12,34,567.
    val grouped = if (whole.length <= 3) whole else whole.dropLast(3).reversed().chunked(2).joinToString(",").reversed() + "," + whole.takeLast(3)
    return (if (short.signum() < 0) "minus " else "") + grouped + if (rest.isEmpty()) "" else ".$rest"
}

/** The best reading of what was heard, given the recogniser's guesses, likeliest first. */
fun best(guesses: List<String>, now: LocalDateTime, people: List<Person>, often: List<String>): Pair<String, Order?> {
    val read = guesses.map { it to understand(it, now) }
    val first = read.firstOrNull { it.second != null } ?: return (guesses.firstOrNull() ?: "") to null
    if (first.second !is Order.Call) return first
    // A name that is certainly in the contacts beats a likelier spelling that is not.
    fun rank(order: Order?) = when (val found = (order as? Order.Call)?.let { find(it.name, people, often) }) {
        is Found.One -> if (found.sure) 0 else 2
        is Found.Many -> 1
        else -> 3
    }
    return read.filter { it.second is Order.Call }.minBy { rank(it.second) }
}

private val yes = Regex("(?:yes|yeah|yep|yup|sure|ok|okay|correct|right|haan?|call|go|do it|go ahead|yes please|thats right)(?: .*)?")
private val no = Regex("(?:.* )?(?:no|nope|cancel|stop|wrong|dont|wait|hang up|nahi|never ?mind)(?: .*)?")
private fun bare(said: String) = said.lowercase().replace(Regex("['’]"), "").replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex(" +"), " ").trim()
fun isNo(said: String) = no.matches(bare(said))
fun isYes(said: String) = !isNo(said) && yes.matches(bare(said))
