package tv.aura.phone

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.BatteryManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.util.Log
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.ServerSocket
import kotlin.concurrent.thread
import tv.aura.link.Alarm
import tv.aura.link.AlarmStore
import tv.aura.link.Link
import tv.aura.link.announcement
import tv.aura.link.clock
import tv.aura.link.hideCodes

private const val QUIET = "quiet"
private const val SENT = "sent"
private const val RUNNING = "running"
private const val GMAIL = "com.google.android.gm"
private const val ALARM_NOTE = 100_000 // plus the alarm's id
private const val FIRE = "tv.aura.phone.FIRE"
internal const val CANCEL = "tv.aura.phone.CANCEL"
internal const val STOP = "tv.aura.phone.STOP_RINGING"

fun linkKey(context: Context): ByteArray {
    val store = context.getSharedPreferences("link", Context.MODE_PRIVATE)
    store.getString("key", null)?.let { return Link.unhex(it) }
    return Link.newKey().also { store.edit().putString("key", Link.hex(it)).apply() }
}

internal fun alarmIntent(context: Context, action: String, id: Int): PendingIntent = PendingIntent.getForegroundService(context, id,
    Intent(context, PhoneService::class.java).setAction(action).putExtra("id", id),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

/** Set here or on the TV. */
internal fun phoneAlarms(context: Context) =
    AlarmStore(context, PendingIntent.getActivity(context, 2, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)) {
        alarmIntent(context, FIRE, it)
    }

/** A timer counts down in the notification shade; anything set can be cancelled there. */
internal fun showRunning(context: Context, alarm: Alarm) {
    val note = Notification.Builder(context, RUNNING)
        .setSmallIcon(R.drawable.jarvis_icon)
        .setContentTitle(if (alarm.kind == "timer") "${alarm.name} timer".trim().replaceFirstChar(Char::uppercase) else alarm.name.ifEmpty { "Alarm" })
        .setContentText(clock(alarm.at, System.currentTimeMillis()))
        .setOngoing(true)
        .setWhen(alarm.at)
        .setShowWhen(alarm.kind == "timer")
        .setUsesChronometer(alarm.kind == "timer")
        .setChronometerCountDown(alarm.kind == "timer")
        .addAction(Notification.Action.Builder(null, "Cancel", alarmIntent(context, CANCEL, alarm.id)).build())
        .build()
    context.getSystemService(NotificationManager::class.java).notify(ALARM_NOTE + alarm.id, note)
}

internal const val NO_ACCESS = "Please turn on notification access for Jarvis on your phone."

/** One notification. Sign-in codes are left out of [words]. */
data class Notice(val pkg: String, val app: String, val words: String, val message: Boolean)

/** What is in the notification shade, newest first, or null if Jarvis may not look. */
internal fun notices(context: Context): List<Notice>? = Notes.live?.let { listener ->
    runCatching { listener.activeNotifications }.getOrNull().orEmpty()
        .filter { it.packageName != context.packageName && !it.isOngoing && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
        .sortedByDescending { it.postTime }
        .mapNotNull { note ->
            val extras = note.notification.extras
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            if (title.isEmpty() && text.isEmpty()) return@mapNotNull null
            val app = runCatching {
                context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(note.packageName, 0)).toString()
            }.getOrDefault("App")
            Notice(note.packageName, app, hideCodes("$title: $text".replace('\n', ' ')), note.notification.category == Notification.CATEGORY_MESSAGE)
        }
}

/** What Jarvis on this phone says about [all]. With the phone [locked], only how many and from which apps. */
fun readOut(all: List<Notice>, order: Order.Notices, locked: Boolean): String {
    val chosen = all.filter { (order.app == null || order.app in it.app.lowercase().replace(" ", "")) && (!order.messages || it.message) }
        .distinctBy { it.app to it.words }
    val kind = if (order.messages) "message" else "notification"
    val source = order.app?.let { app -> " from " + (chosen.firstOrNull()?.app ?: app.replaceFirstChar(Char::uppercase)) }.orEmpty()
    if (chosen.isEmpty()) return "You have no new ${kind}s$source, Sir."
    val count = "You have ${chosen.size} $kind".let { if (chosen.size == 1) it else "${it}s" } + source
    if (locked) {
        val apps = if (order.app != null) "" else ", from " + chosen.map { it.app }.distinct().take(4).joinToString(", ")
        return "$count$apps. Unlock your phone and I will read them, Sir."
    }
    val some = chosen.take(5)
    return "$count, Sir." + (if (chosen.size > some.size) " The latest ${some.size}:" else "") +
        some.joinToString("") { "\n- " + (if (order.app == null) "${it.app}. " else "") + it.words.trimEnd(':', ' ').let { w -> if (w.length > 180) w.take(180).trimEnd() + "…" else w } }
}

/** Waits for Jarvis on the TV. Only a message sealed with the shared key is answered. */
class PhoneService : Service() {
    private var server: ServerSocket? = null
    @Volatile private var silence: (() -> Unit)? = null // set while something rings
    private var volumeBefore = -1
    private val alarms by lazy { phoneAlarms(this) }
    private val advert = object : NsdManager.RegistrationListener {
        override fun onServiceRegistered(info: NsdServiceInfo) = Unit
        override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) { Log.w("jarvis", "not findable: $error") }
        override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
        override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) = Unit
    }
    private val main = Handler(Looper.getMainLooper())
    private val stopRinging = Runnable { quieten() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val notices = getSystemService(NotificationManager::class.java)
        notices.createNotificationChannel(NotificationChannel(QUIET, "Waiting for the TV", NotificationManager.IMPORTANCE_MIN))
        notices.createNotificationChannel(NotificationChannel(SENT, "From the TV", NotificationManager.IMPORTANCE_HIGH))
        notices.createNotificationChannel(NotificationChannel(RUNNING, "Timers", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, waiting())
        thread { serve() }
        getSystemService(NsdManager::class.java).registerService(NsdServiceInfo().apply {
            serviceName = "Jarvis phone"
            serviceType = Link.SERVICE
            port = Link.PORT
        }, NsdManager.PROTOCOL_DNS_SD, advert)
        alarms.restore()
        alarms.all().forEach { showRunning(this, it) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android ends the app if this does not follow every foreground start, even when already running.
        startForeground(1, waiting(ringing = volumeBefore >= 0))
        when (intent?.action) {
            STOP -> quieten()
            FIRE -> alarms.remove(intent.getIntExtra("id", 0))?.let(::fire)
            CANCEL -> drop(intent.getIntExtra("id", 0))
        }
        return START_STICKY
    }

    private fun waiting(ringing: Boolean = false): Notification {
        val stop = PendingIntent.getService(this, 0, Intent(this, PhoneService::class.java).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, if (ringing) SENT else QUIET)
            .setSmallIcon(R.drawable.jarvis_icon)
            .setContentTitle(if (ringing) "Your TV is ringing this phone. Tap to stop." else "Jarvis is ready")
            .apply { if (ringing) setContentIntent(stop) }
            .build()
    }

    private fun serve() {
        try {
            val open = ServerSocket(Link.PORT).also { server = it }
            while (true) {
                val client = open.accept()
                thread {
                    try {
                        client.use {
                            it.soTimeout = 5000
                            val input = DataInputStream(it.getInputStream())
                            val size = input.readInt()
                            if (size !in 13..65_536) return@use
                            val sealed = ByteArray(size).also(input::readFully)
                            val request = Link.open(linkKey(this), Link.REQUEST, sealed) ?: return@use
                            it.inetAddress.hostAddress?.let(::tvIsAt)
                            val reply = Link.seal(linkKey(this), Link.REPLY, answer(request))
                            DataOutputStream(it.getOutputStream()).apply { writeInt(reply.size); write(reply); flush() }
                        }
                    } catch (e: Exception) {
                        Log.w("jarvis", "request failed: $e")
                    }
                }
            }
        } catch (e: Exception) {
            Log.w("jarvis", "server stopped: $e")
        }
    }

    private fun answer(request: String): String {
        val argument = request.substringAfter('\n', "")
        return when (request.substringBefore('\n')) {
            "ring" -> { main.post { ring() }; "Ringing your phone." }
            "stop" -> if (silence == null) "Nothing is ringing." else { main.post { quieten() }; Link.STOPPED }
            "battery" -> battery()
            "messages" -> messages("notification") { true }
            "mail" -> messages("new email") { it == GMAIL }
            "remind" -> {
                val (at, kind, words) = argument.split('\n', limit = 3)
                set(at.toLong(), kind, words)
            }
            // Cancelled on the TV.
            "drop" -> argument.split('\n').let { (at, kind) ->
                alarms.remove(at.toLong(), kind).forEach { clearNote(it.id) }
                Link.KEPT
            }
            "send" -> { show(argument); "Sent to your phone." }
            else -> "The phone app does not know that yet. Please update it."
        }
    }

    private fun battery(): String {
        val battery = getSystemService(BatteryManager::class.java)
        val level = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return "Your phone is at $level percent" + if (battery.isCharging) ", charging." else "."
    }

    /** A backup for when the TV is off. The TV does the talking. */
    private fun set(at: Long, kind: String, name: String): String = try {
        val alarm = alarms.add(at, kind, name)
        main.post { showRunning(this, alarm) }
        Link.KEPT
    } catch (e: Exception) {
        Log.w("jarvis", "not set: $e")
        "not kept"
    }

    private fun clearNote(id: Int) = getSystemService(NotificationManager::class.java).cancel(ALARM_NOTE + id)

    // Cancelled in this phone's notification shade.
    private fun drop(id: Int) {
        val alarm = alarms.remove(id) ?: return
        clearNote(id)
        tellTv("${alarm.at}\n${alarm.kind}")
    }

    private fun fire(alarm: Alarm) {
        val words = announcement(alarm)
        val stop = PendingIntent.getService(this, 0, Intent(this, PhoneService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        // Stays after the sound ends, so a missed one is still seen.
        val note = Notification.Builder(this, SENT)
            .setSmallIcon(R.drawable.jarvis_icon)
            .setContentTitle(words.removePrefix("Sir, ").replaceFirstChar(Char::uppercase))
            .setContentText("Tap to stop the sound")
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(stop)
            .setDeleteIntent(stop)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(ALARM_NOTE + alarm.id, note)
        quieten()
        play(RingtoneManager.TYPE_ALARM)
        main.postDelayed(stopRinging, when (alarm.kind) { "alarm" -> 300_000L; "timer" -> 10_000L; else -> 30_000L })
    }

    private fun tvStore() = getSharedPreferences("devices", MODE_PRIVATE)

    /** The paired screen that Jarvis runs on: the one last connected, or the only one there is. */
    private fun tvName(): String? =
        getSharedPreferences("link", MODE_PRIVATE).getString("tv", null)?.takeIf { it in tvStore().all }
            ?: tvStore().all.keys.singleOrNull()

    // It has just called with the shared key, so this is where it is now.
    private fun tvIsAt(address: String) {
        val name = tvName() ?: return
        val pinned = tvStore().getString(name, null)?.substringAfter(' ', "").orEmpty()
        if (pinned.isNotEmpty() && ':' !in address && !address.startsWith("127.")) tvStore().edit().putString(name, "$address $pinned").apply()
    }

    private fun tellTv(cancelled: String) {
        val saved = tvName()?.let { tvStore().getString(it, null) }?.split(' ')?.takeIf { it.size == 2 } ?: return
        val sealed = Link.hex(Link.seal(linkKey(this), Link.TELL, cancelled))
        Remote(saved[0], saved[1]) {}.openIfOn("aurajarvis://tell?m=$sealed")
    }

    /** Notifications from the apps [wanted]. The first line is what Jarvis says; the rest is only shown. */
    private fun messages(what: String, wanted: (String) -> Boolean): String {
        val lines = (notices(this) ?: return NO_ACCESS).filter { wanted(it.pkg) }.map { "- **${it.app}:** ${it.words.take(160)}" }
        if (lines.isEmpty()) return if (what == "notification") "No new notifications." else "No new mail in your phone’s notifications."
        val count = if (lines.size == 1) "1 $what" else "${lines.size} ${what}s"
        return "You have $count on your phone.\n" + lines.take(6).joinToString("\n")
    }

    private fun show(text: String) {
        val link = text.trim().takeIf { it.startsWith("https://") }
        val note = Notification.Builder(this, SENT)
            .setSmallIcon(R.drawable.jarvis_icon)
            .setContentTitle("From your TV")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .apply {
                if (link != null) setContentIntent(PendingIntent.getActivity(this@PhoneService, 1,
                    Intent(Intent.ACTION_VIEW, Uri.parse(link)), PendingIntent.FLAG_IMMUTABLE))
            }
            .build()
        getSystemService(NotificationManager::class.java).notify(text.hashCode(), note)
    }

    // On the alarm channel, so it is heard with the phone on silent. The old volume comes back afterwards.
    private fun ring() {
        quieten()
        val audio = getSystemService(AudioManager::class.java)
        volumeBefore = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        audio.setStreamVolume(AudioManager.STREAM_ALARM, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        play(RingtoneManager.TYPE_RINGTONE)
        getSystemService(NotificationManager::class.java).notify(1, waiting(ringing = true))
        main.postDelayed(stopRinging, 30_000)
    }

    // A phone may have no sound chosen, or one that no longer opens; a timer must still be heard.
    private fun play(type: Int) {
        val sounds = listOf(type, RingtoneManager.TYPE_ALARM, RingtoneManager.TYPE_RINGTONE, RingtoneManager.TYPE_NOTIFICATION)
            .distinct().flatMap { listOf(RingtoneManager.getActualDefaultRingtoneUri(this, it), RingtoneManager.getDefaultUri(it)) }
        for (sound in sounds.filterNotNull()) {
            val player = MediaPlayer()
            try {
                player.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
                player.setDataSource(this, sound)
                player.isLooping = true
                player.prepare()
                player.start()
                silence = player::release
                return
            } catch (e: Exception) {
                Log.w("jarvis", "cannot play $sound: $e")
                player.release()
            }
        }
        val tone = ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME)
        Log.i("jarvis", "built-in tone: ${tone.startTone(ToneGenerator.TONE_SUP_RINGTONE)}")
        silence = tone::release
    }

    private fun quieten() {
        main.removeCallbacks(stopRinging)
        silence?.invoke()
        silence = null
        if (volumeBefore >= 0) {
            getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, volumeBefore, 0)
            volumeBefore = -1
            getSystemService(NotificationManager::class.java).notify(1, waiting())
        }
    }

    override fun onDestroy() {
        quieten()
        runCatching { getSystemService(NsdManager::class.java).unregisterService(advert) }
        runCatching { server?.close() }
    }
}

/** Lets the app read what is in the notification shade, once the owner allows it. */
class Notes : NotificationListenerService() {
    override fun onListenerConnected() { live = this }
    override fun onListenerDisconnected() { live = null }

    companion object {
        @Volatile var live: Notes? = null
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        context.startForegroundService(Intent(context, PhoneService::class.java))
    }
}
