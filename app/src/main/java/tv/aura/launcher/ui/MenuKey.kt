package tv.aura.launcher.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type

/** The remote's Menu key, where it has one, does what a long press does. */
fun Modifier.onMenuKey(action: () -> Unit): Modifier = onKeyEvent {
    if (it.key != Key.Menu) return@onKeyEvent false
    if (it.type == KeyEventType.KeyUp) action()
    true
}
