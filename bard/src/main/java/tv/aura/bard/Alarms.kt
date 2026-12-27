package tv.aura.bard

import java.time.LocalDateTime
import tv.aura.link.AlarmOrder

/** The timer, alarm or reminder asked for in [said], as a TV command. */
fun parseAlarm(said: String, now: LocalDateTime): Command? = when (val order = tv.aura.link.parseAlarm(said, now)) {
    is AlarmOrder.Timer -> Command.Timer(order.seconds, order.name)
    is AlarmOrder.Remind -> Command.Remind(order.at, order.text, order.alarm)
    is AlarmOrder.CancelAlarms -> Command.CancelAlarms(order.kind, order.name, order.all)
    is AlarmOrder.AlarmStatus -> Command.AlarmStatus(order.kind, order.name)
    null -> null
}

const val NO_PROMISE = "I haven’t set anything for that, Sir. Say “set a timer for 15 minutes” or “remind me at 8 to call home”, and I will."

private val promise = Regex(
    "\\bi(?:'ll| will| shall) (?:\\w+ )?(?:let you know|remind you|notify you|alert you|wake you)" +
        "|\\bi(?:'ve| have) (?:now )?set (?:an?|the|your) (?:[\\w-]+ ){0,3}(?:timer|alarm|reminder)" +
        "|\\byour (?:\\w+ )?(?:timer|alarm|reminder) (?:is|has been) (?:now )?(?:set|running)",
    RegexOption.IGNORE_CASE,
)

/** The model has no timers of its own, so a reply that claims to have set one is not passed on. */
fun honest(reply: String): String = if (promise.containsMatchIn(reply.replace('’', '\''))) NO_PROMISE else reply
