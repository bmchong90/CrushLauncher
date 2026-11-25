package com.crushlauncher.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.Text
import com.crushlauncher.ui.dpadLeavesField
import kotlinx.coroutines.android.awaitFrame
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.SwitchDefaults

/** One focus treatment for every tile, card and button: a quick spring scale, a hairline light border and a soft glow. */
object CrushFocus {
    const val Scale = 1.06f
    val TileShape = RoundedCornerShape(10.dp)
    fun border(shape: Shape = TileShape) = Border(BorderStroke(1.5.dp, Color.White.copy(alpha = 0.85f)), shape = shape)
    val Glow = Glow(Color.White.copy(alpha = 0.22f), 12.dp)
}

@Composable
fun CrushCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    container: Color = CrushColors.Surface,
    content: @Composable ColumnScope.() -> Unit,
) = Card(
    onClick = onClick,
    onLongClick = onLongClick,
    modifier = modifier,
    shape = CardDefaults.shape(CrushFocus.TileShape),
    colors = CardDefaults.colors(
        containerColor = container,
        contentColor = CrushColors.Text,
        focusedContainerColor = container,
        focusedContentColor = CrushColors.Text,
        pressedContainerColor = container,
        pressedContentColor = CrushColors.Text,
    ),
    scale = CardDefaults.scale(focusedScale = CrushFocus.Scale),
    border = CardDefaults.border(focusedBorder = CrushFocus.border()),
    glow = CardDefaults.glow(focusedGlow = CrushFocus.Glow),
    content = content,
)

/** Pill button; focus lifts the fill instead of flipping to white. */
@Composable
fun CrushButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = CrushSpace.M, vertical = CrushSpace.S),
    content: @Composable RowScope.() -> Unit,
) = androidx.tv.material3.Button(
    onClick = onClick,
    modifier = modifier,
    enabled = enabled,
    shape = ButtonDefaults.shape(RoundedCornerShape(50)),
    colors = ButtonDefaults.colors(
        containerColor = CrushColors.Surface,
        contentColor = CrushColors.Text,
        focusedContainerColor = CrushColors.SurfaceHigh,
        focusedContentColor = CrushColors.Text,
        pressedContainerColor = CrushColors.SurfaceHigh,
        pressedContentColor = CrushColors.Text,
        disabledContainerColor = CrushColors.Surface.copy(alpha = 0.5f),
        disabledContentColor = CrushColors.TextDim,
    ),
    scale = ButtonDefaults.scale(focusedScale = CrushFocus.Scale),
    border = ButtonDefaults.border(focusedBorder = CrushFocus.border(CircleShape)),
    glow = ButtonDefaults.glow(focusedGlow = CrushFocus.Glow),
    contentPadding = contentPadding,
    content = content,
)

@Composable
fun CrushIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 40.dp,
) = IconButton(
    onClick = onClick,
    modifier = modifier.size(size),
    shape = IconButtonDefaults.shape(CircleShape),
    colors = IconButtonDefaults.colors(
        containerColor = CrushColors.Surface,
        contentColor = CrushColors.Text,
        focusedContainerColor = CrushColors.SurfaceHigh,
        focusedContentColor = CrushColors.Text,
        pressedContainerColor = CrushColors.SurfaceHigh,
        pressedContentColor = CrushColors.Text,
    ),
    scale = IconButtonDefaults.scale(focusedScale = CrushFocus.Scale),
    border = IconButtonDefaults.border(focusedBorder = CrushFocus.border(CircleShape)),
    glow = IconButtonDefaults.glow(focusedGlow = CrushFocus.Glow),
) { Icon(icon, description, Modifier.size(size / 2)) }

/** Clickable container with the shared focus treatment (list rows, pills, pickers). */
@Composable
fun CrushSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = CrushFocus.TileShape,
    onLongClick: (() -> Unit)? = null,
    container: Color = CrushColors.Surface,
    content: @Composable BoxScope.() -> Unit,
) = Surface(
    onClick = onClick,
    onLongClick = onLongClick,
    modifier = modifier,
    shape = ClickableSurfaceDefaults.shape(shape),
    colors = ClickableSurfaceDefaults.colors(
        containerColor = container,
        contentColor = CrushColors.Text,
        focusedContainerColor = CrushColors.SurfaceHigh,
        focusedContentColor = CrushColors.Text,
        pressedContainerColor = CrushColors.SurfaceHigh,
        pressedContentColor = CrushColors.Text,
    ),
    scale = ClickableSurfaceDefaults.scale(focusedScale = CrushFocus.Scale),
    border = ClickableSurfaceDefaults.border(focusedBorder = CrushFocus.border(shape)),
    glow = ClickableSurfaceDefaults.glow(focusedGlow = CrushFocus.Glow),
    content = content,
)

/** Accent track with a dark thumb when on; a quiet grey pair when off. The tv Switch draws no focus mark, so it gets the shared ring. */
@Composable
fun CrushSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    androidx.tv.material3.Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier.onFocusChanged { focused = it.isFocused }
            .then(if (focused) Modifier.border(CrushFocus.border(CircleShape).border, CircleShape) else Modifier),
        colors = SwitchDefaults.colors(
            checkedThumbColor = CrushColors.OnAccent,
            checkedTrackColor = CrushColors.Accent,
            checkedBorderColor = CrushColors.Accent,
            uncheckedThumbColor = CrushColors.TextDim,
            uncheckedTrackColor = CrushColors.SurfaceHigh,
            uncheckedBorderColor = CrushColors.TextDim, // SurfaceHigh would vanish on a focused row
        ),
    )
}

/** Settings list row: calm type, accent tint when selected, the shared focus treatment. */
@Composable
fun CrushListItem(
    selected: Boolean,
    onClick: () -> Unit,
    headlineContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    supportingContent: (@Composable () -> Unit)? = null,
    leadingContent: (@Composable BoxScope.() -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) = ListItem(
    selected = selected,
    onClick = onClick,
    headlineContent = headlineContent,
    modifier = modifier,
    supportingContent = supportingContent?.let { c -> { CompositionLocalProvider(LocalContentColor provides CrushColors.TextDim) { c() } } },
    leadingContent = leadingContent,
    trailingContent = trailingContent,
    shape = ListItemDefaults.shape(CrushFocus.TileShape),
    colors = ListItemDefaults.colors(
        containerColor = Color.Transparent,
        contentColor = CrushColors.Text,
        focusedContainerColor = CrushColors.SurfaceHigh,
        focusedContentColor = CrushColors.Text,
        pressedContainerColor = CrushColors.SurfaceHigh,
        pressedContentColor = CrushColors.Text,
        selectedContainerColor = CrushColors.Accent.copy(alpha = 0.16f),
        selectedContentColor = CrushColors.Text,
        focusedSelectedContainerColor = CrushColors.SurfaceHigh,
        focusedSelectedContentColor = CrushColors.Text,
    ),
    scale = ListItemDefaults.scale(focusedScale = 1.02f),
    border = ListItemDefaults.border(focusedBorder = CrushFocus.border()),
    glow = ListItemDefaults.glow(focusedGlow = CrushFocus.Glow),
)

/**
 * A text field that is only a focusable box until it is clicked (CENTER); then it becomes the editor and the keyboard
 * opens. D-pad focus can pass over it freely. Done, or leaving the field with the D-pad, closes the editor.
 */
@Composable
fun CrushField(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    onDone: () -> Unit = {},
) {
    var editing by remember { mutableStateOf(false) }
    val box = remember { FocusRequester() }
    val field = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val shape = RoundedCornerShape(8.dp)
    val pad = Modifier.padding(horizontal = CrushSpace.M - 4.dp, vertical = CrushSpace.S + 2.dp)
    // The box stays composed the whole time (removing the focused node would drop focus to the first control on the
    // page); the editor only appears inside it.
    CrushSurface(
        onClick = { editing = true },
        shape = shape,
        modifier = modifier.focusRequester(box).onFocusChanged { if (!it.hasFocus) editing = false }, // leaving, by any route, closes the editor
    ) {
        if (!editing) {
            Text(
                value.ifEmpty { hint }, fontSize = CrushType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (value.isEmpty()) CrushColors.TextDim else CrushColors.Text, modifier = pad,
            )
        } else {
            LaunchedEffect(Unit) { runCatching { field.requestFocus() }; keyboard?.show() }
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { editing = false; runCatching { box.requestFocus() }; onDone() }), // the TV keyboard's check key
                textStyle = LocalTextStyle.current.copy(color = CrushColors.Text, fontSize = CrushType.Body),
                cursorBrush = SolidColor(CrushColors.Text),
                modifier = Modifier.fillMaxWidth().focusRequester(field).dpadLeavesField()
                    .border(BorderStroke(1.5.dp, CrushColors.Accent), shape).then(pad),
            )
        }
    }
}

private fun icon(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
    .addPath(addPathNodes(path), fill = SolidColor(Color.White)).build()

/** Simple vector glyphs, no icon dependency. */
object CrushIcons {
    val Apps = icon("apps", "M4,4h6v6H4z M14,4h6v6h-6z M4,14h6v6H4z M14,14h6v6h-6z")
    val Settings = icon(
        "settings",
        "M3,17v2h6v-2H3zM3,5v2h10V5H3zM13,21v-2h8v-2h-8v-2h-2v6h2zM7,9v2H3v2h4v2h2V9H7zM21,13v-2H11v2h10zM15,9h2V7h4V5h-4V3h-2v6z",
    )
    val Play = icon("play", "M8,5v14l11,-7z")
    val Pause = icon("pause", "M6,19h4V5H6v14zM14,5v14h4V5h-4z")
    val Previous = icon("previous", "M6,6h2v12H6zM9.5,12l8.5,6V6z")
    val Next = icon("next", "M6,18l8.5,-6L6,6v12zM16,6v12h2V6h-2z")
}
