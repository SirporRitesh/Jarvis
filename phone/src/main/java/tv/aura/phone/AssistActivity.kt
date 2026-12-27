package tv.aura.phone

import android.Manifest.permission.CALL_PHONE
import android.Manifest.permission.READ_CONTACTS
import android.Manifest.permission.RECORD_AUDIO
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.RawContacts
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.telecom.TelecomManager
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.FutureTask
import kotlin.concurrent.thread
import tv.aura.link.AlarmOrder
import tv.aura.link.choose
import tv.aura.link.clock
import tv.aura.link.confirmation
import tv.aura.link.none
import tv.aura.link.status

internal val callOften = BuildConfig.CALL_OFTEN.split(',').map(String::trim).filter(String::isNotEmpty)

private val messengers = listOf("com.whatsapp", "org.telegram", "org.thoughtcrime", "com.viber", "com.truecaller", "com.google.android.apps.tachyon")

/** Everyone with a number. Needs the contacts permission. */
internal fun contacts(context: Context): List<Person> {
    // Those with an entry of the owner's own; the rest were added by a messaging app.
    val saved = mutableSetOf<Long>()
    context.contentResolver.query(RawContacts.CONTENT_URI, arrayOf(RawContacts.CONTACT_ID, RawContacts.ACCOUNT_TYPE), "${RawContacts.DELETED}=0", null, null)?.use { row ->
        while (row.moveToNext()) if (messengers.none { row.getString(1).orEmpty().startsWith(it) }) saved += row.getLong(0)
    }
    val people = mutableListOf<Person>()
    context.contentResolver.query(Phone.CONTENT_URI,
        arrayOf(Phone.DISPLAY_NAME_PRIMARY, Phone.NUMBER, Phone.TYPE, Phone.LABEL, Phone.IS_SUPER_PRIMARY, Phone.CONTACT_ID), null, null, null)?.use { row ->
        while (row.moveToNext()) {
            val label = Phone.getTypeLabel(context.resources, row.getInt(2), row.getString(3)).toString()
            people += Person(row.getString(0) ?: continue, listOf(Number(row.getString(1) ?: continue, label, row.getInt(4) != 0)), row.getLong(5) in saved)
        }
    }
    return merge(people)
}

enum class Mood { LISTENING, SPEAKING, CALLING, RESTING }

/** Jarvis over whatever is on the screen: opened by holding the power button. */
class AssistActivity : ComponentActivity() {
    internal var mood by mutableStateOf(Mood.RESTING)
    internal var heard by mutableStateOf("")
    internal var reply by mutableStateOf("")
    internal var options by mutableStateOf(listOf<String>())
    internal var level by mutableFloatStateOf(0f)
    internal var leaving by mutableStateOf(false)

    private val main = Handler(Looper.getMainLooper())
    private val ears by lazy { Ears(this, callOften) }
    private var voice: TextToSpeech? = null
    private var fishReq: FishRequest? = null
    private var fishPlayer: android.media.MediaPlayer? = null
    private var fishJob = 0
    private var voiceReady = false
    private var online: Voice? = null // sounds more natural
    private var offline: Voice? = null
    private var retry: (() -> Unit)? = null // the same words with the voice on the phone
    private var voiceFailed = false
    private var waiting: Pair<String, () -> Unit>? = null // said once the voice has loaded
    private var waitingPrivate = false
    private var afterwards: (() -> Unit)? = null
    private var people = FutureTask { emptyList<Person>() }
    private var answering: ((List<String>) -> Unit)? = null // set while a question of ours is open
    private var asked = 0
    private var away = false // a system screen we opened is in front
    private var granted: (Boolean) -> Unit = {}
    private val permit = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { away = false; granted(it.values.all { ok -> ok }) }

    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).build()).build()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        getSystemService(AudioManager::class.java).requestAudioFocus(focus)
        voice = TextToSpeech(this) { state -> main.post { voiceLoaded(state == TextToSpeech.SUCCESS) } }
        setContent { AssistScreen(this) }
        begin()
    }

    // The button was held again.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        begin()
    }

    override fun onStop() {
        super.onStop()
        // Also ends a call that has not been placed: it must not happen out of sight.
        if (!away && !isChangingConfigurations) finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        main.removeCallbacksAndMessages(null)
        stopFish()
        ears.stop()
        voice?.shutdown()
        getSystemService(AudioManager::class.java).abandonAudioFocusRequest(focus)
    }

    private fun has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun allow(vararg permissions: String, then: (Boolean) -> Unit) {
        if (permissions.all(::has)) return then(true)
        away = true
        granted = then
        permit.launch(arrayOf(*permissions))
    }

    private fun begin() {
        // Something ringing would drown the voice, and is usually why he was called.
        startService(Intent(this, PhoneService::class.java).setAction(STOP))
        quiet()
        leaving = false
        reply = ""
        answering = null
        loadPeople()
        allow(RECORD_AUDIO) { ok -> if (ok) listen() else show("I need the microphone to hear you, Sir. You can type instead.") }
    }

    private fun loadPeople() {
        people = FutureTask { if (has(READ_CONTACTS)) runCatching { contacts(this) }.getOrDefault(emptyList()) else emptyList() }
        people.let { thread(block = it::run) }
    }

    /** Stops talking, listening and any countdown. */
    private fun quiet() {
        main.removeCallbacksAndMessages(null)
        stopFish()
        afterwards = null
        waiting = null
        retry = null
        voice?.stop()
        ears.stop()
        options = emptyList()
        level = 0f
        mood = Mood.RESTING
    }

    fun listen() {
        quiet()
        heard = ""
        if (answering == null) reply = ""
        mood = Mood.LISTENING
        ears.listen({ heard = it }, { level = it }, ::show) { guesses ->
            heard = guesses.firstOrNull().orEmpty()
            if (guesses.isEmpty()) {
                if (answering != null) finishWith("I did not catch that, Sir.") else { mood = Mood.RESTING; leaveIn(1500) }
            } else take(guesses)
        }
    }

    /** Also for what is typed. */
    fun take(guesses: List<String>) {
        quiet()
        heard = guesses.first()
        val question = answering
        answering = null
        if (question != null) return question(guesses)
        thread {
            val everyone = people.get()
            val (words, order) = best(guesses, LocalDateTime.now(), everyone, callOften)
            main.post { heard = words; obey(order) }
        }
    }

    private fun obey(order: Order?) {
        when (order) {
            null -> finishWith(UNKNOWN)
            is Order.Answer -> finishWith(order.say)
            is Order.Timed -> finishWith(runCatching { timed(order.order) }.getOrElse { Log.w("jarvis", "alarm: $it"); "That did not work, Sir. Nothing was set." })
            is Order.Torch -> finishWith(torch(order.on))
            Order.Battery -> finishWith(battery())
            is Order.Notices -> {
                val all = notices(this)
                // Other people's words, so the voice that needs no internet reads them.
                finishWith(if (all == null) NO_ACCESS else readOut(all, order, getSystemService(KeyguardManager::class.java).isKeyguardLocked), private = true)
            }
            Order.Nothing -> leave()
            // Ordinary apps may only put a number such as 112 in the dialler; the owner presses the button.
            is Order.Dial -> unlocked { startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", order.number, null))); leave() }
            is Order.Call -> allow(READ_CONTACTS, CALL_PHONE) { ok ->
                if (!ok) return@allow finishWith("I need your permission for contacts and calls to do that, Sir.")
                if (people.get().isEmpty()) loadPeople()
                thread { val found = find(order.name, people.get(), callOften); main.post { call(order, found) } }
            }
        }
    }

    private fun call(order: Order.Call, found: Found) {
        when (found) {
            Found.None -> finishWith("I could not find ${order.name.replaceFirstChar(Char::uppercase)} in your contacts, Sir.")
            is Found.One -> if (found.sure) pickNumber(found.person, order.speaker)
                else ask("Do you mean ${found.person.name}, Sir?", listOf("Yes", "No")) { answers ->
                    if (answers.any(::isYes)) pickNumber(found.person, order.speaker) else other(answers, "All right, Sir. I have not called anyone.")
                }
            is Found.Many -> {
                val some = found.people.take(4)
                val names = some.map { it.name }
                ask("Which one, Sir: ${names.joinToString(", ").replaceLast(", ", " or ")}?", names) { answers ->
                    val chosen = answers.firstNotNullOfOrNull { choice(it, names) }
                    if (chosen != null) pickNumber(some[chosen], order.speaker) else other(answers, "I was not sure who, Sir, so I have not called anyone.")
                }
            }
        }
    }

    private fun pickNumber(person: Person, speaker: Boolean) {
        val number = person.numbers.singleOrNull() ?: person.numbers.firstOrNull { it.main }
        if (number != null) return countDown(person.name, number.number, speaker)
        val some = person.numbers.take(4)
        val alike = some.map { it.label }.distinct().size < some.size
        val labels = some.map { if (alike) "${it.label} …${it.number.filter(Char::isDigit).takeLast(3)}" else it.label }
        ask("Which number for ${person.name}, Sir?", labels) { answers ->
            val chosen = answers.firstNotNullOfOrNull { choice(it, labels) }
            if (chosen != null) countDown(person.name, some[chosen].number, speaker) else other(answers, "I was not sure which, Sir, so I have not called.")
        }
    }

    /** An answer that is not one of the options may be a new order: "no, call Papa". */
    private fun other(answers: List<String>, otherwise: String) {
        val rest = answers.map { it.replace(Regex("(?i)^(?:(?:no|nope|wait|stop|sorry)\\b[ ,.!]*)+"), "") }.filter { it.isNotBlank() }
        val (words, order) = best(rest, LocalDateTime.now(), people.get(), callOften)
        if (order == null || order == Order.Nothing) finishWith(otherwise) else { heard = words; obey(order) }
    }

    /** Says who it is, then waits a few seconds, in which "no", a tap or closing Jarvis stops the call. */
    private fun countDown(name: String, number: String, speaker: Boolean) {
        quiet()
        val turn = ++asked
        say("Calling $name, Sir.") {
            if (turn != asked) return@say
            mood = Mood.CALLING
            var ended = false
            fun place() {
                if (ended || turn != asked) return
                ended = true
                ears.stop()
                runCatching {
                    // Works on a locked phone too, as the owner wants.
                    getSystemService(TelecomManager::class.java).placeCall(Uri.fromParts("tel", number, null),
                        Bundle().apply { putBoolean(TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, speaker) })
                }.onSuccess { leave() }.onFailure { Log.w("jarvis", "call: $it"); finishWith("The call did not start, Sir.") }
            }
            fun answered(words: List<String>) {
                if (ended || turn != asked) return
                if (words.any(::isNo)) { ended = true; asked++; quiet(); other(words, "Cancelled, Sir. I have not called.") } else if (words.any(::isYes)) place()
            }
            ears.listen({ heard = it; if (isNo(it) && it.trim().contains(' ').not()) answered(listOf(it)) }, { level = it }, {}) { answered(it) }
            // Someone speaking as time runs out may be saying no, so they are heard out first.
            main.postDelayed({ if (ears.hearing) main.postDelayed(::place, 1500) else place() }, COUNTDOWN_MS)
        }
    }

    fun cancelCall() {
        asked++
        finishWith("Cancelled, Sir. I have not called.")
    }

    /** The dialler does not open over the lock screen. */
    private fun unlocked(then: () -> Unit) {
        val lock = getSystemService(KeyguardManager::class.java)
        if (!lock.isKeyguardLocked) return then()
        away = true
        show("Please unlock your phone, Sir.")
        main.removeCallbacksAndMessages(null)
        lock.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { away = false; then() }
            override fun onDismissCancelled() { away = false; finishWith("I have not called, Sir.") }
            override fun onDismissError() { away = false; finishWith("I have not called, Sir.") }
        })
    }

    private fun ask(question: String, choices: List<String>, answer: (List<String>) -> Unit) {
        quiet()
        say(question) { listen(); options = choices }
        options = choices
        answering = answer
    }

    private fun timed(order: AlarmOrder): String {
        val store = phoneAlarms(this)
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        fun keep(at: Long, kind: String, name: String, seconds: Int? = null): String {
            if (at <= now) return "That time has already passed, Sir."
            val alarm = store.add(at, kind, name)
            showRunning(this, alarm)
            return confirmation(alarm, seconds, clock(at, now, zone))
        }
        return when (order) {
            is AlarmOrder.Timer -> keep(now + order.seconds * 1000L, "timer", order.name, order.seconds)
            is AlarmOrder.Remind -> keep(order.at.atZone(zone).toInstant().toEpochMilli(), if (order.alarm) "alarm" else "reminder", order.text)
            is AlarmOrder.AlarmStatus -> status(store.all(), order.kind, order.name, now, zone)
            is AlarmOrder.CancelAlarms -> {
                val found = choose(store.all(), order.kind, order.name)
                if (found.isEmpty()) return none(order.kind, order.name)
                if (found.size > 1 && !order.all) return "Which one, Sir? " + status(store.all(), order.kind, order.name, now, zone)
                // The service also takes down its notice and tells the TV.
                found.forEach { alarmIntent(this, CANCEL, it.id).send() }
                if (found.size == 1) "${order.kind.replaceFirstChar(Char::uppercase)} cancelled." else "All ${found.size} ${order.kind}s cancelled."
            }
        }
    }

    private fun battery(): String {
        val battery = getSystemService(BatteryManager::class.java)
        return "Your phone is at ${battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)} percent" + if (battery.isCharging) ", and charging." else ", Sir."
    }

    private fun torch(on: Boolean): String = runCatching {
        val cameras = getSystemService(CameraManager::class.java)
        val light = cameras.cameraIdList.first { cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        cameras.setTorchMode(light, on)
        if (on) "The torch is on." else "The torch is off."
    }.getOrElse { Log.w("jarvis", "torch: $it"); "I could not reach the torch, Sir." }

    // Speaking

    private fun voiceLoaded(ok: Boolean) {
        val voice = voice ?: return
        voiceReady = ok
        voiceFailed = !ok
        if (ok) {
            voice.language = Locale.UK
            // One British voice in two forms: Google's servers make the better one, the phone the other.
            val have = runCatching { voice.voices }.getOrNull().orEmpty()
            online = have.firstOrNull { it.name == "en-gb-x-rjs-network" }
            offline = have.filter { !it.isNetworkConnectionRequired && "notInstalled" !in it.features }
                .let { local -> local.firstOrNull { it.name == "en-gb-x-rjs-local" } ?: local.firstOrNull { it.locale == Locale.UK } }
            voice.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            voice.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String) = Unit
                override fun onDone(id: String) = spoken()
                @Deprecated("Deprecated in Java") override fun onError(id: String) { main.post { retry?.let { retry = null; it() } ?: spoken() } }
                private fun spoken() { main.post { afterwards?.let { afterwards = null; it() } } }
            })
        }
        waiting?.let { (words, then) -> waiting = null; say(words, waitingPrivate, then) }
    }

    private fun connected(): Boolean = getSystemService(ConnectivityManager::class.java)
        .run { getNetworkCapabilities(activeNetwork) }?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

    private fun say(words: String, private: Boolean = false, then: () -> Unit) {
        stopFish()
        reply = words
        mood = Mood.SPEAKING
        // What is spoken leaves out the marks that only help the eye.
        val aloud = words.replace("\n- ", ". ").replace("…", " ending ")
        fun fallback() {
            if (!voiceReady && !voiceFailed) {
                waiting = words to then
                waitingPrivate = private
                main.postDelayed({ if (waiting != null) { voiceFailed = true; waiting = null; then() } }, 2500)
                return
            }
            afterwards = then
            fun speak(with: Voice?): Boolean {
                with?.let { voice?.voice = it }
                return voiceReady && voice?.speak(aloud, TextToSpeech.QUEUE_FLUSH, null, "say") == TextToSpeech.SUCCESS
            }
            fun failed() { afterwards = null; main.postDelayed(then, 1500) }
            val better = online?.takeIf { !private && connected() }
            retry = if (better == null) null else ({ if (!speak(offline)) failed() })
            if (!speak(better ?: offline)) failed()
        }

        val useFish = !private && connected() && BuildConfig.FISH_API_KEY.isNotEmpty()
        if (!useFish) {
            fallback()
            return
        }

        val job = ++fishJob
        val req = FishRequest(aloud)
        fishReq = req
        thread {
            try {
                val mp3 = req.mp3()
                val file = java.io.File.createTempFile("fish_", ".mp3", cacheDir)
                file.writeBytes(mp3)
                main.post {
                    if (job != fishJob) { file.delete(); return@post }
                    fishReq = null
                    val player = android.media.MediaPlayer()
                    try {
                        player.setDataSource(file.absolutePath)
                        player.setOnCompletionListener {
                            file.delete()
                            stopFish()
                            then()
                        }
                        player.setOnErrorListener { _, _, _ ->
                            file.delete()
                            stopFish()
                            fallback()
                            true
                        }
                        player.prepare()
                        fishPlayer = player
                        player.start()
                    } catch (_: Exception) {
                        file.delete()
                        player.release()
                        fallback()
                    }
                }
            } catch (_: Exception) {
                main.post {
                    if (job == fishJob) {
                        fishReq = null
                        fallback()
                    }
                }
            }
        }
    }

    private fun stopFish() {
        fishJob++
        fishReq?.cancel()
        fishReq = null
        fishPlayer?.let {
            try { it.stop() } catch (_: Exception) {}
            it.release()
        }
        fishPlayer = null
    }

    private fun show(words: String) {
        reply = words
        mood = Mood.RESTING
    }

    private fun finishWith(words: String, private: Boolean = false) {
        quiet()
        answering = null
        say(words, private) { mood = Mood.RESTING; leaveIn(if (words.length > 150) 8000 else 3500) }
    }

    private fun leaveIn(ms: Long) { main.postDelayed(::leave, ms) }

    /** The owner is about to type, so Jarvis stays. */
    fun hold() {
        val open = answering
        val choices = options
        quiet()
        answering = open
        options = choices
    }

    /** The screen slides away, then calls [finish]. */
    fun leave() {
        asked++
        quiet()
        leaving = true
        main.postDelayed(::finish, 420)
    }

    companion object { const val COUNTDOWN_MS = 4000L }
}

private fun String.replaceLast(old: String, new: String) = lastIndexOf(old).let { if (it < 0) this else replaceRange(it, it + old.length, new) }
