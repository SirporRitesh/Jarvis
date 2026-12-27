package tv.aura.link

import java.time.LocalDateTime
import java.time.LocalTime

// Understanding timers, alarms and reminders. Used by the TV and the phone.

/** What was asked of the timers, alarms and reminders. */
sealed interface AlarmOrder {
    data class Timer(val seconds: Int, val name: String) : AlarmOrder
    /** At a time of day. An [alarm] has no words. */
    data class Remind(val at: LocalDateTime, val text: String, val alarm: Boolean) : AlarmOrder
    /** [kind] is "timer", "alarm" or "reminder". */
    data class CancelAlarms(val kind: String, val name: String, val all: Boolean) : AlarmOrder
    data class AlarmStatus(val kind: String, val name: String) : AlarmOrder
}

private val small = listOf(
    "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven",
    "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
)
private val tens = listOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")

/** Speech may come back as "ten" or "twenty five" instead of figures. */
fun figures(text: String): String {
    var out = text
    tens.forEachIndexed { t, ten ->
        out = out.replace(Regex("\\b$ten(?: (${small.subList(1, 10).joinToString("|")}))?\\b")) {
            ((t + 2) * 10 + maxOf(0, small.indexOf(it.groupValues[1]))).toString()
        }
    }
    small.forEachIndexed { n, word -> out = out.replace(Regex("\\b$word\\b"), n.toString()) }
    return out.replace("a hundred", "100").replace("one hundred", "100").replace("hundred", "100")
}

private const val SPAN = "\\d+ ?(?:hours?|hrs?|minutes?|mins?|seconds?|secs?)"
private const val SPANS = "$SPAN(?: (?:and )?$SPAN)*"
private const val NAME = "((?:[a-z0-9]+ ){0,2}[a-z0-9]+)"
private const val MAKE = "(?:set|start|put|make|create|add|begin)(?: me)?(?: up)?"

private val timerFirst = Regex("(?:$MAKE )?(?:an? |the |my )?(?:$NAME )?timer (?:for |of )?($SPANS)(?: (?:for|called|named) (?:the |my )?$NAME)?")
private val spanFirst = Regex("(?:$MAKE )?(?:an? )?($SPANS) (?:$NAME )?timer(?: (?:for|called|named) (?:the |my )?$NAME)?")
private val tellMe = Regex("(?:let me know|tell me|alert me|notify me|ping me) (?:in|after) ($SPANS)")
private val usual = Regex("(?:$MAKE )?(?:the |my |our )?(?:usual|max s walk|maxs walk) timer")
private val usualNames = setOf("usual", "max s walk", "maxs walk")
private val cancel = Regex("(?:cancel|stop|delete|remove|clear|turn off|end|dismiss) (all )?(?:of )?(?:my |the )?(?:$NAME )?(timer|alarm|reminder)(s)?")
private val left = Regex("how (?:long|much(?: longer| time)?)(?: is)?(?: left| remaining)?(?: (?:on|for|in) (?:my |the )?(?:$NAME )?timers?)?")
private val listed = Regex("(?:what|which|show|list|are there|do i have)(?: me)?(?: any| my| the| all)* (timer|alarm|reminder)s?(?: do i have| are (?:set|running|on))?")

// Not part of a timer's name: either filler, or a sign that this is a question.
private val filler = setOf("new", "another", "quick")
private val notNames = setOf("how", "what", "why", "when", "do", "does", "i", "is", "it", "a", "an", "the", "my", "to", "can", "you",
    "should", "all", "for", "of", "on", "in", "not", "don", "dont")

private val lead = Regex("(?i)^(?:(?:hey |ok |okay )?jarvis[, ]+|please |can you |could you )+")
private val tail = Regex("(?i)(?:[,.!? ]+(?:please|sir|jarvis|for me))*[.!? ]*$")

private const val HOUR = "(?:\\d{1,2}|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)"
private const val CLOCK = "(?:at |by )?(?:$HOUR(?:[:. ]\\d{2}| thirty| fifteen| forty five)?(?: ?[ap]m| o.?clock)?|noon|midnight)"
private const val DAY = "(?:today|tonight|tomorrow(?: morning| afternoon| evening| night)?|(?:this|in the) (?:morning|afternoon|evening))"
private const val SOON = "(?:in|after) (?:[a-z0-9]+[ -]){1,7}?(?:hours?|minutes?|mins?|seconds?)(?: and a half)?"
// In a sentence "at" or a day has to introduce the time, or "remind me to buy 2" would be one.
private const val WHEN = "(?:$SOON|$DAY,? $CLOCK|(?:at|by) $CLOCK(?: $DAY)?)"
private val whenFirst = Regex("(?i)remind me ($WHEN)(?:,? (?:to|that|about) (.+)|,? (.+))?")
private val whenLast = Regex("(?i)remind me (?:to |that |about )?(.+?),? ($WHEN)")
private val setReminder = Regex("(?i)^(?:set|add|create|make)(?: me)?(?: an?)? reminder ")
private val wake = Regex("(?i)(?:$MAKE(?: an?| the| my)? alarm(?: for| at)?|wake me(?: up)?) (.+)")
private const val EXACT = "on (\\d{4}-\\d\\d-\\d\\d) (\\d\\d:\\d\\d)"
private val exactReminder = Regex("(?i)remind me $EXACT(?: (?:to )?(.+))?")
private val exactAlarm = Regex("(?i)(?:set an alarm|wake me(?: up)?) $EXACT")

/** "1 hour 30 minutes" or "half an hour" in seconds. Null if it is not a length of time, or over a day. */
private fun seconds(words: String): Int? {
    val text = lengths(words)
    if (!Regex(SPANS).matches(text)) return null
    val total = Regex("(\\d+) ?([hms])").findAll(text).sumOf {
        (it.groupValues[1].toLongOrNull() ?: return null) * when (it.groupValues[2]) { "h" -> 3600L; "m" -> 60L; else -> 1L }
    }
    return total.takeIf { it in 1..86_400 }?.toInt()
}

private fun lengths(words: String) = figures(words.lowercase().replace('-', ' '))
    .replace("half an hour", "30 minutes").replace("quarter of an hour", "15 minutes")
    .replace(Regex("\\ban? (hour|minute)"), "1 $1")
    .replace(Regex("(\\d+) (hour|minute)s? and a half|(\\d+) and a half (hour|minute)s?")) {
        val (n1, unit1, n2, unit2) = it.destructured
        val n = (n1 + n2).toIntOrNull() ?: 0
        if (unit1 + unit2 == "hour") "${n * 60 + 30} minutes" else "${n * 60 + 30} seconds"
    }

/** The next moment [words] can mean. With no am or pm it is the next such hour; the reply always says which. */
private fun moment(words: String, now: LocalDateTime): LocalDateTime? {
    var text = figures(words.lowercase().replace(",", "")).trim()
    if (text.startsWith("in ") || text.startsWith("after ")) seconds(text.substringAfter(' '))?.let { return now.plusSeconds(it.toLong()) }
    val tomorrow = "tomorrow" in text
    val today = Regex("\\b(?:today|tonight|this)\\b").containsMatchIn(text)
    val night = Regex("\\b(?:tonight|night)\\b").containsMatchIn(text)
    val evening = night || Regex("\\b(?:afternoon|evening)\\b").containsMatchIn(text)
    val morning = "morning" in text
    text = text.replace(Regex("\\b(?:tomorrow|today|tonight|this|in the|morning|afternoon|evening|night|at|by|for)\\b"), " ")
        .replace(Regex(" +"), " ").trim()
    val start = now.toLocalDate().plusDays(if (tomorrow) 1 else 0)
    fun next(time: LocalTime): LocalDateTime? {
        val at = start.atTime(time)
        return if (at > now) at else if (today) null else at.plusDays(1)
    }
    if (text == "noon") return next(LocalTime.NOON)
    if (text == "midnight") return if (tomorrow) null else now.toLocalDate().plusDays(1).atStartOfDay()
    val match = Regex("(\\d{1,2})(?:[:. ](\\d{2}))? ?(am|pm|o.?clock)?").matchEntire(text) ?: return null
    val hour = match.groupValues[1].toInt()
    val minute = match.groupValues[2].toIntOrNull() ?: 0
    if (hour > 23 || minute > 59) return null
    val half = match.groupValues[3]
    if (hour == 0 || hour > 12) return if (half == "am" || half == "pm") null else next(LocalTime.of(hour, minute))
    val am = LocalTime.of(hour % 12, minute)
    val pm = LocalTime.of(hour % 12 + 12, minute)
    return when {
        half == "am" || (half != "pm" && morning) -> next(am)
        night && hour == 12 && half != "pm" -> start.plusDays(1).atTime(am)
        half == "pm" || evening -> next(pm)
        tomorrow -> next(if (hour in 7..11) am else pm)
        else -> listOf(start.atTime(am), start.atTime(pm)).firstOrNull { it > now }
            ?: if (today) null else start.plusDays(1).atTime(am)
    }
}

private fun exact(date: String, time: String) = runCatching { LocalDateTime.parse("${date}T$time") }.getOrNull()

/** The timer, alarm or reminder asked for in [said], or null if it is about something else. */
fun parseAlarm(said: String, now: LocalDateTime): AlarmOrder? {
    // Reminders keep the words as they were said.
    val words = said.trim().replace(Regex("(?i)\\b([ap])\\.? ?m\\b\\.?"), "$1m").replace(lead, "").replace(tail, "")
    exactReminder.matchEntire(words)?.let { match ->
        val at = exact(match.groupValues[1], match.groupValues[2]) ?: return null
        return AlarmOrder.Remind(at, match.groupValues[3], alarm = false)
    }
    exactAlarm.matchEntire(words)?.let { match ->
        return exact(match.groupValues[1], match.groupValues[2])?.let { AlarmOrder.Remind(it, "", alarm = true) }
    }
    val asked = setReminder.replace(words, "remind me ").replace(Regex("(?i)^remind me for (?=\\d|tomorrow|today|tonight)"), "remind me at ")
        .replace(Regex("(?i)^remind me at (?=tomorrow|today|tonight)"), "remind me ")
    whenFirst.matchEntire(asked)?.let { match ->
        moment(match.groupValues[1], now)?.let {
            return AlarmOrder.Remind(it, match.groupValues[2] + match.groupValues[3], alarm = false)
        }
    }
    whenLast.matchEntire(asked)?.let { match ->
        moment(match.groupValues[2], now)?.let { return AlarmOrder.Remind(it, match.groupValues[1], alarm = false) }
    }
    wake.matchEntire(words)?.let { match ->
        moment(match.groupValues[1], now)?.let { return AlarmOrder.Remind(it, "", alarm = true) }
    }

    if (words.any { it.isLetter() && it !in 'a'..'z' && it !in 'A'..'Z' }) return null
    val text = lengths(words.lowercase().replace(Regex("[^a-z0-9 ]"), " ").trim().replace(Regex(" +"), " "))
    fun name(vararg found: String): String? {
        val parts = found.flatMap { it.split(' ') }.filter { it.isNotEmpty() && it !in filler }
        val name = parts.joinToString(" ")
        return if (name in usualNames) USUAL else if (parts.any { it in notNames }) null else name
    }
    if (usual.matches(text)) return AlarmOrder.Timer(USUAL_SECONDS, USUAL)
    timerFirst.matchEntire(text)?.let { match ->
        val (before, span, after) = match.destructured
        return AlarmOrder.Timer(seconds(span) ?: return null, name(before, after) ?: return null)
    }
    spanFirst.matchEntire(text)?.let { match ->
        val (span, before, after) = match.destructured
        return AlarmOrder.Timer(seconds(span) ?: return null, name(before, after) ?: return null)
    }
    tellMe.matchEntire(text)?.let { return AlarmOrder.Timer(seconds(it.groupValues[1]) ?: return null, "") }
    cancel.matchEntire(text)?.let { match ->
        val (all, called, kind, many) = match.destructured
        val name = name(called) ?: return null
        return AlarmOrder.CancelAlarms(kind, name, all.isNotEmpty() || (many.isNotEmpty() && name.isEmpty()))
    }
    left.matchEntire(text)?.let { match ->
        if (Regex("left|remaining|timer").containsMatchIn(text)) return AlarmOrder.AlarmStatus("timer", name(match.groupValues[1]) ?: return null)
    }
    return listed.matchEntire(text)?.let { AlarmOrder.AlarmStatus(it.groupValues[1], "") }
}
