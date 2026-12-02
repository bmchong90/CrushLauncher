package com.crushlauncher.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text

/** Who gets the dialog's initial focus: the first safe row, never Back and never a destructive one. */
private class Entry { val requester = FocusRequester(); val back = FocusRequester(); var claimed = false }

private val LocalEntry = compositionLocalOf { Entry() }

/**
 * The one dialog shell: a plain dark panel, a title, then [content] (rows from [DialogRow], destructive ones last after
 * a [DialogGap]); BACK closes it. Focus starts on the first non-destructive row unless [autoFocus] is off (a dialog with its own text
 * field). With no safe row at all, a quiet Cancel goes last and takes the focus, so a destructive row is never where focus starts.
 */
@Composable
fun CrushDialog(
    title: String, onBack: () -> Unit, icon: (@Composable () -> Unit)? = null, autoFocus: Boolean = true,
    width: Dp = 340.dp, showBack: Boolean = true, content: @Composable ColumnScope.() -> Unit,
) {
    val entry = remember(title) { Entry() }
    // With no safe row at all (only a destructive one), Cancel is the safest place to start.
    LaunchedEffect(entry) { if (autoFocus) runCatching { (if (entry.claimed) entry.requester else entry.back).requestFocus() } }
    ScaledDialog(onDismissRequest = onBack) {
        Box(Modifier.width(width).background(CrushColors.Dialog, RoundedCornerShape(18.dp))) {
            CompositionLocalProvider(LocalEntry provides entry) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(CrushSpace.M), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(Modifier.padding(start = CrushSpace.S, bottom = CrushSpace.S), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CrushSpace.M)) {
                        icon?.invoke()
                        Text(title, fontSize = CrushType.Heading, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    content()
                    if (showBack && !entry.claimed) DialogRow("Cancel", back = true, onClick = onBack) // claimed is set while content composes, just above
                }
            }
        }
    }
}

/** A small gap before the destructive rows. */
@Composable
fun DialogGap() { Spacer(Modifier.height(CrushSpace.S)) }

/** One row: light text, a soft fill when focused. [destructive] rows never take the initial focus and are tinted. */
@Composable
fun DialogRow(text: String, modifier: Modifier = Modifier, destructive: Boolean = false, back: Boolean = false, icon: ImageVector? = null, onClick: () -> Unit) {
    val entry = LocalEntry.current
    val mine = remember(entry) { !back && !destructive && !entry.claimed && run { entry.claimed = true; true } }
    var focused by remember { mutableStateOf(false) }
    val tint = if (destructive) Danger else CrushColors.Text
    Row(
        modifier.fillMaxWidth()
            .then(if (mine) Modifier.focusRequester(entry.requester) else if (back) Modifier.focusRequester(entry.back) else Modifier)
            .background(if (focused) Color_Focus else Color.Transparent, RoundedCornerShape(8.dp))
            .onFocusChanged { focused = it.hasFocus }
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick)
            .padding(horizontal = CrushSpace.S + 2.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(CrushSpace.S),
    ) {
        val ink = if (focused || destructive) tint else CrushColors.TextDim
        icon?.let { androidx.tv.material3.Icon(it, null, Modifier.size(16.dp), tint = ink) }
        Text(text, fontSize = CrushType.Label, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A row that carries a non-row control (list item, field): lets it take the initial focus when nothing else would. */
@Composable
fun Modifier.dialogEntry(): Modifier {
    val entry = LocalEntry.current
    val mine = remember(entry) { !entry.claimed && run { entry.claimed = true; true } }
    return if (mine) focusRequester(entry.requester) else this
}

private val Color_Focus = Color.White.copy(alpha = 0.10f)
private val Danger = Color(0xFFE59A92) // a muted red: destructive rows stay calm
