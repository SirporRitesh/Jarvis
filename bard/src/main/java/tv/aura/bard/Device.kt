package tv.aura.bard

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import kotlin.concurrent.thread

/** What to say after an action, what to show if that differs, and whether there is something to read. */
data class Done(val say: String, val show: String = say, val stay: Boolean = false)

// One voice for both screens, kept for the life of the process so a confirmation outlasts its screen.
@SuppressLint("StaticFieldLeak") // Speaker keeps only the application context
private var voice: Speaker? = null

fun speaker(app: Context): Speaker = voice ?: Speaker(app).also { voice = it }

fun connect(chat: ChatViewModel, context: Context) {
    val app = context.applicationContext
    chat.speaker = speaker(app)
    chat.device = { command, last, reply ->
        if (command is Command.Phone) {
            val main = Handler(Looper.getMainLooper())
            thread { runCatching { phone(app, command, last) }.getOrElse {
                Log.w("jarvis", "$command failed", it)
                Done("I could not do that, Sir.")
            }.let { done -> main.post { reply(done) } } }
        } else reply(run(app, command))
    }
    chat.audio = app.getSystemService(AudioManager::class.java)
}

private fun run(context: Context, command: Command): Done = Done(
    try {
        val audio = context.getSystemService(AudioManager::class.java)
        when (command) {
            is Command.Open -> open(context, command.app)
            is Command.SetVolume, is Command.StepVolume -> volume(audio, command)
            is Command.Mute -> {
                val way = if (command.on) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, way, AudioManager.FLAG_SHOW_UI)
                if (command.on) "Muted" else "Unmuted"
            }
            is Command.Media -> press(audio, command.action)
            Command.Home -> {
                context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Going home"
            }
            Command.Hdmi1 -> hdmi1(context)
            is Command.Uninstall -> uninstall(context, command.app)
            is Command.Install -> install(context, command)
            is Command.Phone, is Command.Clean -> error("handled elsewhere")
        }
    } catch (e: Exception) {
        Log.w("jarvis", "$command failed", e)
        "The TV would not let me do that."
    },
)

// Only the first line is read out: messages themselves must not go to the online voice.
private fun listed(reply: String) = Done(reply.substringBefore('\n'), reply, stay = '\n' in reply)

private fun phone(context: Context, command: Command.Phone, last: String): Done = when (command) {
    is Command.Vacuum -> Done(moveVacuum(context, command.move))
    is Command.RunClean -> Done(startVacuum(context, command.clean))
    Command.RingPhone -> Done(callPhone(context, "ring"))
    Command.StopRinging -> Done(callPhone(context, "stop"))
    Command.PhoneBattery -> Done(callPhone(context, "battery"))
    Command.PhoneMessages -> listed(callPhone(context, "messages"))
    Command.PhoneMail -> listed(callPhone(context, "mail"))
    is Command.Timer -> Done(keep(context, System.currentTimeMillis() + command.seconds * 1000L, "timer", command.name, command.seconds))
    is Command.Remind -> {
        val at = command.at.atZone(india).toInstant().toEpochMilli()
        Done(keep(context, at, if (command.alarm) "alarm" else "reminder", command.text))
    }
    is Command.CancelAlarms -> listed(cancel(context, command))
    is Command.AlarmStatus -> listed(left(context, command.kind, command.name))
    is Command.SendToPhone -> {
        val words = if (command.text.lowercase() in setOf("this", "that", "it")) last else command.text
        Done(if (words.isBlank()) "There is nothing to send yet." else callPhone(context, "send\n$words"))
    }
}

private fun open(context: Context, app: TvApp): String {
    val packages = context.packageManager
    val intent = packages.getLeanbackLaunchIntentForPackage(app.pkg)
        ?: packages.getLaunchIntentForPackage(app.pkg)
        // TV Settings usually has no launcher entry of its own.
        ?: (if (app == TvApp.SETTINGS) Intent(Settings.ACTION_SETTINGS) else null)
        ?: return if (app == TvApp.ZEE5 || app == TvApp.HOTSTAR) onTheBox(context, app)
        else "${app.label} is not installed."
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    return "Opening ${app.label}"
}

// This TV's port 1, from its own hardware list. Its input names do not otherwise say which port they are.
private const val TCL_HDMI1 = "com.tcl.tvinput/.TvPassThroughService/HW15"
private val hdmi1Label = Regex("hdmi ?1\\b", RegexOption.IGNORE_CASE)

private fun hdmi1(context: Context): String {
    // Entries with a parent are devices reported over HDMI control, not the ports themselves.
    val ports = context.getSystemService(TvInputManager::class.java).tvInputList
        .filter { it.type == TvInputInfo.TYPE_HDMI && it.parentId == null }
    val port = ports.firstOrNull { it.id == TCL_HDMI1 }
        ?: ports.firstOrNull { hdmi1Label.containsMatchIn(it.loadLabel(context).toString()) }
    if (port == null) {
        Log.w("jarvis", "No HDMI 1 among ${ports.map { it.id }}")
        return "I couldn't find HDMI 1. Please use the remote's source button."
    }
    context.startActivity(Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(port.id))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    return "Switching to HDMI 1"
}

// These subscriptions work only on the Airtel box, whose apps cannot be opened from the TV.
private fun onTheBox(context: Context, app: TvApp): String {
    val switched = hdmi1(context)
    return if (switched.startsWith("Switching")) "${app.label} is on the Airtel box. Please open it with the Airtel remote."
    else switched
}

private fun installed(context: Context, app: TvApp) =
    runCatching { context.packageManager.getPackageInfo(app.pkg, 0) }.isSuccess

// Android asks before anything is removed.
private fun uninstall(context: Context, app: TvApp): String {
    if (!installed(context, app)) return "${app.label} is not installed."
    context.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.pkg}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    return "Please confirm removing ${app.label}"
}

private fun install(context: Context, command: Command.Install): String {
    val app = command.app
    // TizenTube is not on the Play Store, so there is no page to show.
    if (app == TvApp.TIZENTUBE) return "TizenTube is not on the Play Store."
    if (app != null && installed(context, app)) return "${app.label} is already installed."
    val uri = if (app != null) "market://details?id=${app.pkg}" else "market://search?q=${Uri.encode(command.name)}&c=apps"
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    return "Opening the Play Store for ${app?.label ?: command.name}"
}

private fun volume(audio: AudioManager, command: Command): String {
    if (audio.isVolumeFixed) return "This TV does not let apps change the volume."
    val stream = AudioManager.STREAM_MUSIC
    if (audio.isStreamMute(stream)) audio.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0)
    val level = newLevel(command, audio.getStreamVolume(stream), audio.getStreamMaxVolume(stream))
    audio.setStreamVolume(stream, level, AudioManager.FLAG_SHOW_UI)
    return "Volume set to ${audio.getStreamVolume(stream)}"
}

// The TV's remote has one play/pause key, and so does this: "pause" and "play" both toggle.
private fun press(audio: AudioManager, action: MediaAction): String {
    val (code, say) = when (action) {
        MediaAction.PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE to "Playing"
        MediaAction.PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE to "Paused"
        MediaAction.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT to "Next"
        MediaAction.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS to "Previous"
    }
    audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
    audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    return say
}
