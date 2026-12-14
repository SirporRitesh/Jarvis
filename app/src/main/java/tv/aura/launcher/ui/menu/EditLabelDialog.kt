package tv.aura.launcher.ui.menu

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.aura.launcher.config.Badge
import tv.aura.launcher.ui.Accent
import tv.aura.launcher.ui.TextPrimary

/** Name entry, with an optional corner-dot switch, inside a [SidePanel]. [badge] null hides the switch. */
@Composable
fun ColumnScope.EditLabelFields(
    initialName: String,
    badge: Badge?,
    onSave: (name: String, badge: Badge?) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var dot by remember { mutableStateOf(badge) }
    // The on-screen keyboard takes over the D-pad, so the text box exists only after OK on the name.
    var typing by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf(false) }
    val field = remember { FocusRequester() }
    val nameButton = remember { FocusRequester() }
    val save = remember { FocusRequester() }

    LaunchedEffect(typing) {
        withFrameNanos {}
        when {
            typing -> field.requestFocus()
            typed -> save.requestFocus()
            else -> nameButton.requestFocus()
        }
    }
    if (typing) {
        BasicTextField(
            value = name,
            onValueChange = { name = it.take(40) },
            singleLine = true,
            textStyle = TextStyle(color = TextPrimary, fontSize = 16.sp),
            cursorBrush = SolidColor(Accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                typed = true
                typing = false
            }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(field)
                .testTag("edit:field")
                .border(1.5.dp, Accent, RoundedCornerShape(12.dp))
                .padding(12.dp),
        )
    } else {
        PanelItem(
            "Name: $name",
            onClick = { typing = true },
            modifier = Modifier.focusRequester(nameButton).testTag("edit:name"),
        )
    }
    dot?.let { current ->
        PanelItem(
            if (current == Badge.DOT) "Corner dot: on" else "Corner dot: off",
            onClick = { dot = if (current == Badge.DOT) Badge.NONE else Badge.DOT },
            modifier = Modifier.testTag("edit:dot"),
        )
    }
    PanelItem("Save", onClick = { onSave(name, dot) }, modifier = Modifier.focusRequester(save).testTag("edit:save"))
}
