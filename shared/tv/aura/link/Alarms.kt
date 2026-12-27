package tv.aura.link

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** [kind] is "timer", "alarm" or "reminder"; [name] is a timer's name or a reminder's words. */
data class Alarm(val id: Int, val at: Long, val kind: String, val name: String)

/** The owner's "usual timer": sunscreen settles for 15 minutes before the dog is walked. */
const val USUAL = "Max's walk"
const val USUAL_SECONDS = 15 * 60

fun encode(alarms: List<Alarm>) =
    alarms.joinToString("\n") { "${it.id}\t${it.at}\t${it.kind}\t${it.name.replace(Regex("[\\t\\r\\n]+"), " ")}" }

fun decode(saved: String): List<Alarm> = saved.lines().mapNotNull { line ->
    val parts = line.split('\t')
    if (parts.size != 4) return@mapNotNull null
    Alarm(parts[0].toIntOrNull() ?: return@mapNotNull null, parts[1].toLongOrNull() ?: return@mapNotNull null, parts[2], parts[3])
}

fun length(seconds: Long): String {
    fun part(n: Long, unit: String) = if (n == 0L) null else if (n == 1L) "1 $unit" else "$n ${unit}s"
    return listOfNotNull(part(seconds / 3600, "hour"), part(seconds / 60 % 60, "minute"), part(seconds % 60, "second"))
        .joinToString(" ").ifEmpty { "less than a second" }
}

fun clock(at: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val then = Instant.ofEpochMilli(at).atZone(zone)
    val time = then.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)).lowercase()
    return when (ChronoUnit.DAYS.between(Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), then.toLocalDate())) {
        0L -> time
        1L -> "$time tomorrow"
        else -> "$time on " + then.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH))
    }
}

fun choose(alarms: List<Alarm>, kind: String, name: String) =
    alarms.filter { it.kind == kind && it.name.contains(name, ignoreCase = true) }.sortedBy { it.at }

private fun Alarm.title() = if (kind == "timer") "$name timer".trim() else name.ifEmpty { kind }

fun none(kind: String, name: String) = when {
    name.isNotEmpty() -> "I can’t find a $name $kind."
    kind == "timer" -> "You have no timers running."
    else -> "You have no ${kind}s set."
}

fun status(alarms: List<Alarm>, kind: String, name: String, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val found = choose(alarms, kind, name)
    fun left(alarm: Alarm) = length(maxOf(0, alarm.at - now) / 1000) + " left"
    val only = found.singleOrNull()
    return when {
        found.isEmpty() -> none(kind, name)
        only == null -> "You have ${found.size} ${kind}s.\n" + found.joinToString("\n") {
            "- ${it.title()}: " + if (kind == "timer") left(it) else clock(it.at, now, zone)
        }
        kind == "timer" -> "The ${only.title()} has ${left(only)}."
        only.name.isEmpty() -> "Your $kind is at ${clock(only.at, now, zone)}."
        else -> "Your $kind, ${only.name}, is at ${clock(only.at, now, zone)}."
    }
}

fun announcement(alarm: Alarm) = when {
    alarm.kind == "timer" && alarm.name == USUAL -> "Sir, it's time for $USUAL."
    alarm.kind == "timer" -> "Sir, your ${alarm.title()} is done."
    alarm.kind == "alarm" -> "Sir, your alarm."
    alarm.name.isEmpty() -> "Sir, this is the reminder you asked for."
    else -> "Sir, a reminder: ${alarm.name}."
}

fun confirmation(alarm: Alarm, seconds: Int?, time: String): String = when {
    seconds != null -> "${alarm.name} timer".trim().replaceFirstChar(Char::uppercase) + " set for ${length(seconds.toLong())}. I will tell you at $time."
    alarm.kind == "alarm" -> "Alarm set for $time."
    alarm.name.isEmpty() -> "I will remind you at $time."
    else -> "Reminder set for $time: ${alarm.name}."
}

/**
 * Timers, alarms and reminders, saved so they outlast a restart. The TV and the phone each keep their own.
 * [open] is what Android shows for the next alarm; [fire] is sent when the one with that id is due.
 */
class AlarmStore(context: Context, private val open: PendingIntent, private val fire: (Int) -> PendingIntent) {
    private val store = context.getSharedPreferences("alarms", Context.MODE_PRIVATE)
    private val clock = context.getSystemService(AlarmManager::class.java)

    fun all() = decode(store.getString("all", null).orEmpty())

    fun add(at: Long, kind: String, name: String): Alarm = synchronized(LOCK) {
        val id = store.getInt("next", 1)
        // Read back as saved, so what is confirmed is what will ring.
        val alarm = decode(encode(listOf(Alarm(id, at, kind, name)))).single()
        check(store.edit().putInt("next", id + 1).putString("all", encode(all() + alarm)).commit()) { "not saved" }
        schedule(alarm)
        alarm
    }

    /** Null if it was already gone. */
    fun remove(id: Int): Alarm? = synchronized(LOCK) {
        val alarm = all().firstOrNull { it.id == id } ?: return null
        store.edit().putString("all", encode(all() - alarm)).commit()
        clock.cancel(fire(id))
        alarm
    }

    /** The other device knows it by its time and kind, not by our id. */
    fun remove(at: Long, kind: String): List<Alarm> =
        all().filter { it.at == at && it.kind == kind }.mapNotNull { remove(it.id) }

    /** Android forgets alarms when the device restarts. Any that were missed go off at once. */
    fun restore() = all().forEach(::schedule)

    // Exact, even while the device sleeps.
    private fun schedule(alarm: Alarm) = clock.setAlarmClock(AlarmManager.AlarmClockInfo(alarm.at, open), fire(alarm.id))

    private companion object { val LOCK = Any() }
}
