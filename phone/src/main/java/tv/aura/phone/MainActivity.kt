package tv.aura.phone

import android.Manifest
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.Inet4Address
import kotlin.concurrent.thread
import tv.aura.link.Link

/** A TV or box this phone has paired with. */
data class Paired(val name: String, val host: String, val pinned: String)

class MainActivity : ComponentActivity() {
    private val found = mutableStateListOf<Pair<String, String>>() // name to address
    private var device by mutableStateOf<Paired?>(null)
    private var remote: Remote? = null
    private var pairing by mutableStateOf<Pair<String, Pairing>?>(null)
    private var status by mutableStateOf("")
    private var peopleFound by mutableStateOf("")
    private val devices = mutableStateListOf<Paired>()
    private val store by lazy { getSharedPreferences("devices", MODE_PRIVATE) }

    private val discovery = object : NsdManager.DiscoveryListener {
        override fun onServiceFound(service: NsdServiceInfo) {
            @Suppress("DEPRECATION")
            getSystemService(NsdManager::class.java).resolveService(service, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, error: Int) = Unit
                override fun onServiceResolved(info: NsdServiceInfo) {
                    val address = (info.host as? Inet4Address)?.hostAddress ?: return
                    runOnUiThread { seen(info.serviceName, address) }
                }
            })
        }
        override fun onDiscoveryStarted(type: String) = Unit
        override fun onDiscoveryStopped(type: String) = Unit
        override fun onServiceLost(service: NsdServiceInfo) = Unit
        override fun onStartDiscoveryFailed(type: String, error: Int) = Unit
        override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
    }

    private val askNotify = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    private val askContacts = registerForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) checkPeople() }
    private val speak = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(::ask)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        devices += store.all.mapNotNull { (name, value) ->
            (value as? String)?.split(' ')?.takeIf { it.size == 2 }?.let { Paired(name, it[0], it[1]) }
        }
        startForegroundService(Intent(this, PhoneService::class.java))
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { Screen() }
    }

    override fun onStart() {
        super.onStart()
        startService(Intent(this, PhoneService::class.java).setAction("tv.aura.phone.STOP_RINGING"))
        getSystemService(NsdManager::class.java)
            .discoverServices("_androidtvremote2._tcp", NsdManager.PROTOCOL_DNS_SD, discovery)
        (device ?: devices.firstOrNull())?.let(::use)
    }

    override fun onStop() {
        super.onStop()
        runCatching { getSystemService(NsdManager::class.java).stopServiceDiscovery(discovery) }
        remote?.close()
        remote = null
    }

    // A paired device may have a new address since last time.
    private fun seen(name: String, address: String) {
        if (found.none { it.first == name }) found += name to address
        val known = devices.indexOfFirst { it.name == name && it.host != address }
        if (known >= 0) {
            val moved = devices[known].copy(host = address)
            save(moved)
            if (device?.name == name) use(moved)
        }
    }

    private fun save(paired: Paired) {
        store.edit().putString(paired.name, "${paired.host} ${paired.pinned}").apply()
        devices.removeAll { it.name == paired.name }
        devices += paired
    }

    private fun use(paired: Paired) {
        remote?.close()
        device = paired
        status = "Connecting…"
        remote = Remote(paired.host, paired.pinned) { runOnUiThread { status = it } }.also { it.start() }
    }

    private fun startPairing(name: String, host: String) {
        status = "Look at the screen for a code…"
        val attempt = Pairing(host)
        thread {
            val ok = runCatching { attempt.start() }.isSuccess
            runOnUiThread {
                if (ok) pairing = name to attempt
                else status = "Pairing did not start. Is the screen on?"
            }
        }
    }

    private fun finishPairing(code: String) {
        val (name, attempt) = pairing ?: return
        val host = found.firstOrNull { it.first == name }?.second ?: return
        thread {
            val pinned = runCatching { attempt.finish(code.trim()) }.getOrNull()
            runOnUiThread {
                pairing = null
                if (pinned == null) {
                    attempt.close()
                    status = "That code did not work. Try pairing again."
                } else Paired(name, host, pinned).also { save(it); use(it) }
            }
        }
    }

    private fun address(): String? {
        val network = getSystemService(ConnectivityManager::class.java)
        return network.getLinkProperties(network.activeNetwork)?.linkAddresses
            ?.firstNotNullOfOrNull { (it.address as? Inet4Address)?.hostAddress }
    }

    // Tells Jarvis on the screen how to reach this phone. It asks on screen before accepting.
    private fun connectJarvis() {
        val host = address() ?: run { status = "Join your home Wi-Fi first."; return }
        remote?.open("aurajarvis://pair?host=$host&key=${Link.hex(linkKey(this))}")
        device?.let { getSharedPreferences("link", MODE_PRIVATE).edit().putString("tv", it.name).apply() }
        status = "On the TV, press OK to accept this phone."
    }

    private fun ask(words: String) {
        if (words.isBlank()) return
        val sealed = Link.hex(Link.seal(linkKey(this), Link.ASK, words.trim()))
        remote?.open("aurajarvis://ask?m=$sealed")
        status = "Asked Jarvis: $words"
    }

    private fun listen() {
        runCatching {
            speak.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM))
        }.onFailure { status = "Speech is not available on this phone." }
    }

    /** Shows whether the people called most are in the contacts, and under which name. */
    private fun checkPeople() {
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            askContacts.launch(Manifest.permission.READ_CONTACTS)
            return
        }
        thread {
            val people = contacts(this)
            val lines = callOften.map { name ->
                name + ": " + when (val found = find(name, people, callOften)) {
                    is Found.One -> if (found.sure) "ready" + if (letters(found.person.name) == letters(name)) "" else ", saved as ${found.person.name}" else "not found"
                    is Found.Many -> "several, so Jarvis will ask which"
                    Found.None -> "not found"
                }
            }
            runOnUiThread { peopleFound = lines.joinToString("\n") }
        }
    }

    /** Types into whatever field has the cursor on the screen, one key at a time. */
    private fun type(text: String) {
        for (c in text.lowercase()) {
            val code = when (c) {
                in 'a'..'z' -> KeyEvent.KEYCODE_A + (c - 'a')
                in '0'..'9' -> KeyEvent.KEYCODE_0 + (c - '0')
                ' ' -> KeyEvent.KEYCODE_SPACE
                '.' -> KeyEvent.KEYCODE_PERIOD
                '@' -> KeyEvent.KEYCODE_AT
                else -> continue
            }
            remote?.key(code)
        }
    }

    private fun settings(action: String, data: Uri? = null) =
        runCatching { startActivity(Intent(action).apply { if (data != null) setData(data) }) }

    @Composable
    private fun Screen() {
        Column(
            Modifier.fillMaxSize().background(Color(0xFF131314)).safeDrawingPadding()
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Label("J.A.R.V.I.S.", 26)
            if (status.isNotEmpty()) Label(status, 14, Color(0xFFA8C7FA))

            val waitingFor = pairing
            if (waitingFor != null) {
                Label("Type the code shown on ${waitingFor.first}", 16)
                var code by androidx.compose.runtime.remember { mutableStateOf("") }
                Input(code, "6 characters") { code = it }
                Keys(listOf("Pair" to { finishPairing(code) }, "Cancel" to { waitingFor.second.close(); pairing = null }))
                return@Column
            }

            devices.forEach { paired ->
                Button((if (paired.name == device?.name) "● " else "○ ") + paired.name, Modifier.fillMaxWidth()) { use(paired) }
            }
            found.filter { (name, _) -> devices.none { it.name == name } }.forEach { (name, host) ->
                Button("Pair with $name", Modifier.fillMaxWidth()) { startPairing(name, host) }
            }
            if (devices.isEmpty() && found.isEmpty()) Label("Looking for your TV on this Wi-Fi…", 14)

            if (device != null) {
                fun key(code: Int): () -> Unit = { remote?.key(code) }
                Keys(listOf("Mic" to ::listen, "Power" to key(KeyEvent.KEYCODE_POWER), "HDMI 1" to key(KeyEvent.KEYCODE_TV_INPUT_HDMI_1)))
                Keys(listOf("" to null, "▲" to key(KeyEvent.KEYCODE_DPAD_UP), "" to null))
                Keys(listOf("◀" to key(KeyEvent.KEYCODE_DPAD_LEFT), "OK" to key(KeyEvent.KEYCODE_DPAD_CENTER), "▶" to key(KeyEvent.KEYCODE_DPAD_RIGHT)))
                Keys(listOf("Back" to key(KeyEvent.KEYCODE_BACK), "▼" to key(KeyEvent.KEYCODE_DPAD_DOWN), "Home" to key(KeyEvent.KEYCODE_HOME)))
                Keys(listOf("Vol −" to key(KeyEvent.KEYCODE_VOLUME_DOWN), "Mute" to key(KeyEvent.KEYCODE_VOLUME_MUTE), "Vol +" to key(KeyEvent.KEYCODE_VOLUME_UP)))
                Keys(listOf("Prev" to key(KeyEvent.KEYCODE_MEDIA_PREVIOUS), "Play/Pause" to key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE), "Next" to key(KeyEvent.KEYCODE_MEDIA_NEXT)))

                var text by androidx.compose.runtime.remember { mutableStateOf("") }
                Input(text, "A command, a question, or text to type") { text = it }
                Keys(listOf("Ask Jarvis" to { ask(text); text = "" }, "Type it" to { type(text); text = "" }))

                Label("Channels (for the Airtel box)", 14)
                for (row in listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9))) {
                    Keys(row.map { "$it" to key(KeyEvent.KEYCODE_0 + it) })
                }
                Keys(listOf("CH −" to key(KeyEvent.KEYCODE_CHANNEL_DOWN), "0" to key(KeyEvent.KEYCODE_0), "CH +" to key(KeyEvent.KEYCODE_CHANNEL_UP)))
                Keys(listOf("Guide" to key(KeyEvent.KEYCODE_GUIDE), "Menu" to key(KeyEvent.KEYCODE_MENU)))

                Button("Connect Jarvis on this screen to my phone", Modifier.fillMaxWidth(), ::connectJarvis)
            }

            Label("Talk to Jarvis on this phone", 14)
            Button("Try Jarvis", Modifier.fillMaxWidth()) { startActivity(Intent(this@MainActivity, AssistActivity::class.java)) }
            Button("Check the people I call", Modifier.fillMaxWidth(), ::checkPeople)
            if (peopleFound.isNotEmpty()) Label(peopleFound, 14)
            Button("Hold the power button for Jarvis", Modifier.fillMaxWidth()) { settings(Settings.ACTION_VOICE_INPUT_SETTINGS) }

            Label("Phone setup", 14)
            Button("Allow reading notifications", Modifier.fillMaxWidth()) {
                settings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            }
            Button("Let Jarvis run in the background", Modifier.fillMaxWidth()) {
                settings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            }
        }
    }
}

@Composable
private fun Label(text: String, size: Int, color: Color = Color(0xFFE3E3E3)) =
    BasicText(text, style = TextStyle(color = color, fontSize = size.sp))

@Composable
private fun Button(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.heightIn(min = 52.dp).background(Color(0xFF1E1F20), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(12.dp),
        contentAlignment = Alignment.Center,
    ) { BasicText(text, style = TextStyle(color = Color(0xFFE3E3E3), fontSize = 16.sp, textAlign = TextAlign.Center)) }
}

/** A row of equal buttons; a null action leaves a gap. */
@Composable
private fun Keys(keys: List<Pair<String, (() -> Unit)?>>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((label, action) in keys) {
            if (action == null) Box(Modifier.weight(1f)) else Button(label, Modifier.weight(1f), action)
        }
    }
}

@Composable
private fun Input(value: String, hint: String, change: (String) -> Unit) {
    Box(Modifier.fillMaxWidth().background(Color(0xFF1E1F20), RoundedCornerShape(16.dp)).padding(16.dp)) {
        if (value.isEmpty()) Label(hint, 16, Color(0xFF9A9B9C))
        BasicTextField(value, change, Modifier.fillMaxWidth(), singleLine = true,
            textStyle = TextStyle(color = Color(0xFFE3E3E3), fontSize = 16.sp), cursorBrush = SolidColor(Color(0xFFA8C7FA)))
    }
}
