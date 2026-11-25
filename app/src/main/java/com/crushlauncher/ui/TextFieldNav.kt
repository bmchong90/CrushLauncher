package com.crushlauncher.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager

/** A BasicTextField swallows D-pad arrows; hand them back to focus navigation so the D-pad can leave the field. */
@Composable
internal fun Modifier.dpadLeavesField(): Modifier {
    val focus = LocalFocusManager.current
    return onPreviewKeyEvent {
        val dir = when (it.key) {
            Key.DirectionDown -> FocusDirection.Down
            Key.DirectionUp -> FocusDirection.Up
            Key.DirectionLeft -> FocusDirection.Left
            Key.DirectionRight -> FocusDirection.Right
            else -> return@onPreviewKeyEvent false
        }
        if (it.type == KeyEventType.KeyDown) focus.moveFocus(dir)
        true
    }
}
