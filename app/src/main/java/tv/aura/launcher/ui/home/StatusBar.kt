package tv.aura.launcher.ui.home

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import tv.aura.launcher.ui.SideMargin
import tv.aura.launcher.ui.TextDim
import tv.aura.launcher.ui.TextPrimary
import tv.aura.launcher.ui.TopMargin
import tv.aura.launcher.ui.backdrop.glass
import tv.aura.launcher.ui.sound.withClickSound
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

private enum class Link { NONE, WIFI, ETHERNET }

@Composable
fun StatusBar(onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val now by produceState(Date()) {
        while (true) {
            value = Date()
            delay(60_000 - System.currentTimeMillis() % 60_000)
        }
    }
    val time = DateFormat.getTimeFormat(context).format(now)
    val date = DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEdMMM"), now).toString()

    Box(modifier.fillMaxWidth().padding(end = SideMargin, top = TopMargin), contentAlignment = Alignment.CenterEnd) {
        Row(
            Modifier.glass(CircleShape).padding(start = 18.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(date, color = TextPrimary.copy(alpha = 0.75f), fontSize = 13.sp)
            Text(time, color = TextPrimary, fontSize = 16.sp)
            NetworkIcon()
            Surface(
                onClick = withClickSound(onSettings),
                modifier = Modifier.size(30.dp).testTag("settings").semantics { contentDescription = "Settings" },
                shape = ClickableSurfaceDefaults.shape(CircleShape),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = Color.Transparent,
                    focusedContainerColor = Color(0x40FFFFFF),
                    pressedContainerColor = Color(0x40FFFFFF),
                ),
            ) {
                // Our own gear: a ring with eight teeth.
                Canvas(Modifier.padding(7.dp).size(16.dp)) {
                    val r = size.minDimension / 2
                    drawCircle(TextPrimary, r * 0.55f, style = Stroke(r * 0.28f))
                    for (i in 0 until 8) {
                        val a = Math.PI / 4 * i
                        val dir = Offset(cos(a).toFloat(), sin(a).toFloat())
                        drawLine(TextPrimary, center + dir * (r * 0.68f), center + dir * r, r * 0.26f, StrokeCap.Round)
                    }
                }
            }
        }
    }
}

@Composable
private fun NetworkIcon() {
    val context = LocalContext.current
    var link by remember { mutableStateOf(Link.NONE) }
    DisposableEffect(Unit) {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                link = when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> Link.ETHERNET
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Link.WIFI
                    else -> Link.NONE
                }
            }

            override fun onLost(network: Network) {
                link = Link.NONE
            }
        }
        manager.registerDefaultNetworkCallback(callback)
        onDispose { manager.unregisterNetworkCallback(callback) }
    }
    val description = when (link) {
        Link.WIFI -> "Wi-Fi connected"
        Link.ETHERNET -> "Ethernet connected"
        Link.NONE -> "No network"
    }
    Canvas(Modifier.size(17.dp).semantics { contentDescription = description }) {
        val w = size.width
        val h = size.height
        val color = if (link == Link.NONE) TextDim.copy(alpha = 0.4f) else TextPrimary
        if (link == Link.ETHERNET) {
            drawRect(color, Offset(w * 0.15f, h * 0.2f), Size(w * 0.7f, h * 0.45f), style = Stroke(w * 0.1f))
            drawLine(color, Offset(w * 0.5f, h * 0.65f), Offset(w * 0.5f, h * 0.9f), w * 0.1f, StrokeCap.Round)
        } else {
            for (i in 1..3) {
                val r = w * 0.2f * i
                drawArc(
                    color, -135f, 90f, false,
                    topLeft = Offset(w / 2 - r, h * 0.85f - r), size = Size(r * 2, r * 2),
                    style = Stroke(w * 0.1f, cap = StrokeCap.Round),
                )
            }
            drawCircle(color, w * 0.07f, Offset(w / 2, h * 0.85f))
        }
    }
}
