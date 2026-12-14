package tv.aura.launcher.ui.sound

import android.view.SoundEffectConstants
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView

/** Plays one of [SoundEffectConstants]. */
fun interface UiSound {
    fun play(effect: Int)
}

/** Replaced in tests; on the TV the sound comes from the view, which obeys the system setting. */
val LocalUiSound = staticCompositionLocalOf<UiSound?> { null }

@Composable
fun rememberUiSound(): UiSound {
    LocalUiSound.current?.let { return it }
    val view = LocalView.current
    return remember(view) { UiSound { view.playSoundEffect(it) } }
}

@Composable
fun withClickSound(onClick: () -> Unit): () -> Unit {
    val sound = rememberUiSound()
    return {
        sound.play(SoundEffectConstants.CLICK)
        onClick()
    }
}

private val MOVES = mapOf(
    Key.DirectionLeft to (FocusDirection.Left to SoundEffectConstants.NAVIGATION_LEFT),
    Key.DirectionRight to (FocusDirection.Right to SoundEffectConstants.NAVIGATION_RIGHT),
    Key.DirectionUp to (FocusDirection.Up to SoundEffectConstants.NAVIGATION_UP),
    Key.DirectionDown to (FocusDirection.Down to SoundEffectConstants.NAVIGATION_DOWN),
)

/**
 * Compose moves D-pad focus without a sound. Put this on the root of each window: it moves focus
 * itself and plays the direction's sound only when focus really moved.
 */
fun Modifier.dpadSounds(): Modifier = composed {
    val focus = LocalFocusManager.current
    val sound = rememberUiSound()
    onKeyEvent {
        val move = MOVES[it.key]
        if (move == null || it.type != KeyEventType.KeyDown || !focus.moveFocus(move.first)) {
            false
        } else {
            sound.play(move.second)
            true
        }
    }
}
