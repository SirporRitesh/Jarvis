package tv.aura.bard

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import tv.aura.link.Alarm
import tv.aura.link.AlarmStore
import tv.aura.link.Link
import tv.aura.link.announcement
import tv.aura.link.choose
import tv.aura.link.clock
import tv.aura.link.confirmation
import tv.aura.link.none
import tv.aura.link.status

// Keeps the TV's timers, alarms and reminders. The phone gets a copy, to ring when the TV is off.

private const val FIRE = "tv.aura.bard.FIRE"
private const val STALE_MS = 10 * 60_000L // too late to be worth saying
private const val RINGS_MS = 5 * 60_000L // the longest the phone rings

@Volatile private var lastFired = 0L

fun alarms(context: Context) = AlarmStore(context,
    PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)) { id ->
    PendingIntent.getBroadcast(context, id, Intent(context, AlarmReceiver::class.java).setAction(FIRE).putExtra("id", id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}

fun keep(context: Context, at: Long, kind: String, name: String, seconds: Int? = null): String {
    val now = System.currentTimeMillis()
    if (at <= now) return "That time has already passed."
    val alarm = alarms(context).add(at, kind, name)
    val kept = askPhone(context, "remind\n$at\n$kind\n${alarm.name}") == Link.KEPT
    return confirmation(alarm, seconds, clock(at, now, india)) + if (kept) "" else " Your phone does not have it, so please keep the TV on."
}

fun cancel(context: Context, command: Command.CancelAlarms): String {
    val (kind, name, all) = command
    // Just after one goes off, "stop the timer" means the phone's ringing, not another still running.
    if (name.isEmpty() && !all && System.currentTimeMillis() - lastFired < RINGS_MS &&
        askPhone(context, "stop") == Link.STOPPED) return Link.STOPPED
    val store = alarms(context)
    val found = choose(store.all(), kind, name)
    if (found.isEmpty()) return none(kind, name)
    if (found.size > 1 && !all) return "Which one, Sir?\n" + left(context, kind, name).substringAfter('\n')
    found.forEach { store.remove(it.id) }
    val told = phoneKey(context) == null || found.all { askPhone(context, "drop\n${it.at}\n${it.kind}") == Link.KEPT }
    return (if (found.size == 1) "$kind cancelled.".replaceFirstChar(Char::uppercase) else "All ${found.size} ${kind}s cancelled.") +
        if (told) "" else " I could not reach your phone, so it may still ring."
}

fun left(context: Context, kind: String, name: String) =
    status(alarms(context).all(), kind, name, System.currentTimeMillis(), india)

/** Goes off when a timer is due, and sets them all again after the TV restarts or Jarvis is updated. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != FIRE) {
            if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) alarms(context).restore()
            return
        }
        val alarm = alarms(context).remove(intent.getIntExtra("id", 0)) ?: return
        lastFired = System.currentTimeMillis()
        val awake = context.getSystemService(PowerManager::class.java).isInteractive
        Log.i("jarvis", "${alarm.kind} due, ${lastFired - alarm.at} ms late, screen on: $awake")
        // With the screen off nobody is watching; the phone rings.
        if (!awake || lastFired - alarm.at > STALE_MS) return
        // Android may end a background app at once, so it is held until the words are out.
        val hold = goAsync()
        Handler(Looper.getMainLooper()).postDelayed({ hold.finish() }, 9_000)
        announce(context.applicationContext, announcement(alarm))
    }
}

internal fun announce(app: Context, words: String) {
    val audio = app.getSystemService(AudioManager::class.java)
    val duck = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).build()
    audio.requestAudioFocus(duck)
    Handler(Looper.getMainLooper()).postDelayed({ audio.abandonAudioFocusRequest(duck) }, 9_000)
    // Showing the card from the background needs "display over other apps"; the voice does not.
    if (Settings.canDrawOverlays(app)) {
        FromPhone.news = words
        app.startActivity(Intent(app, OverlayActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } else speaker(app).say(words)
}
