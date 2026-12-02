package com.crushlauncher.ui.theme

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ButtonDefaults
import androidx.compose.animation.core.animate
import androidx.compose.foundation.focusable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick as semanticsClick
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.Surface
import androidx.tv.material3.SwitchDefaults
import androidx.tv.material3.Text
import androidx.compose.ui.zIndex
import com.crushlauncher.ui.dpadLeavesField
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
import kotlin.random.Random

/** One focus treatment for every tile, card and button: a critically damped scale, a light border and a soft glow. */
object CrushFocus {
    const val Scale = 1.06f
    const val CardScale = 1.3f
    private const val Pressed = 0.98f
    val TileShape = RoundedCornerShape(5.dp)
    fun border(shape: Shape = TileShape) = Border(BorderStroke(1.5.dp, Color.White.copy(alpha = 0.85f)), shape = shape)
    fun hairline(shape: Shape) = Border(BorderStroke(1.dp, CrushColors.Hairline), shape = shape)
    val Glow = Glow(Color.White.copy(alpha = 0.18f), 14.dp)
    val ButtonFill = Color.White.copy(alpha = 0.08f)
    val ButtonFillFocused = Color.White.copy(alpha = 0.18f)

    /** The tv-material scale animation is not tunable, so its scale is switched off (1f) and this spring does the work. */
    @Composable
    fun Modifier.scaled(source: MutableInteractionSource, focusedScale: Float = Scale, origin: TransformOrigin = TransformOrigin.Center): Modifier {
        val focused by source.collectIsFocusedAsState()
        val pressed by source.collectIsPressedAsState()
        val s by animateFloatAsState(
            if (focused) focusedScale * (if (pressed) Pressed else 1f) else if (pressed) Pressed else 1f,
            CrushMotion.snap(), label = "scale",
        )
        return graphicsLayer { scaleX = s; scaleY = s; transformOrigin = origin }
    }
}

/** Glass: a translucent fill, a white hairline and a faint highlight along the top edge. No blur (needs API 31). */
fun Modifier.glass(shape: Shape, fill: Color = CrushColors.Glass): Modifier = this
    .background(fill, shape)
    .border(1.dp, CrushColors.Hairline, shape)
    .drawWithCache {
        val line = Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.16f), Color.Transparent))
        onDrawWithContent {
            drawContent()
            drawLine(line, androidx.compose.ui.geometry.Offset(size.width * 0.06f, 0.5f), androidx.compose.ui.geometry.Offset(size.width * 0.94f, 0.5f), 1.5f)
        }
    }

/**
 * Double bezel for large, few containers: an outer glass shell around an inner core with a concentric radius.
 * Never use it per tile.
 */
@Composable
fun Bezel(
    modifier: Modifier = Modifier,
    radius: Dp = 20.dp,
    inset: Dp = 6.dp,
    core: Color = CrushColors.Dialog,
    content: @Composable BoxScope.() -> Unit,
) {
    val inner = RoundedCornerShape(radius - inset)
    // propagateMinConstraints: a sized shell makes its core exactly as big; a wrapping one (dialogs) stays wrapped.
    Box(modifier.glass(RoundedCornerShape(radius)).padding(inset), propagateMinConstraints = true) {
        Box(Modifier.clip(inner).glass(inner, core), content = content)
    }
}

/** A Dialog is its own window and composes with the system density; this carries the app's (overall size and text scale) into it. */
@Composable
fun ScaledDialog(onDismissRequest: () -> Unit, properties: DialogProperties = DialogProperties(), content: @Composable () -> Unit) {
    val density = LocalDensity.current
    Dialog(onDismissRequest, properties) { CompositionLocalProvider(LocalDensity provides density, content = content) }
}

/** Short staggered reveal for menu and dialog items: 30 ms apart, 200 ms at most. It never blocks focus or input. */
@Composable
fun Modifier.reveal(index: Int): Modifier {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(minOf(index * 30L, 100L))
        a.animateTo(1f, tween(100, easing = CrushMotion.Ease))
    }
    return graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 8.dp.toPx() }
}

/**
 * Focusable, with CENTER / ENTER clicking on key up (so the key press that opened a screen never clicks here) and a long press
 * on the first key repeat; [onPress] follows the key. One semantics node (children merged), like a tv-material Surface. Light:
 * no interaction source, no animation, no CompositionLocal read.
 */
@Composable
internal fun Modifier.tvClick(onClick: () -> Unit, onLongClick: (() -> Unit)?, onPress: (Boolean) -> Unit = {}): Modifier {
    val key = remember { BooleanArray(2) } // [0] the key is down, [1] its long press already fired
    return onKeyEvent { e ->
        if (e.key != Key.DirectionCenter && e.key != Key.Enter && e.key != Key.NumPadEnter) return@onKeyEvent false
        when (e.type) {
            KeyEventType.KeyDown -> {
                if (e.nativeKeyEvent.repeatCount == 0) { key[0] = true; key[1] = false; onPress(true) }
                else if (key[0] && !key[1] && onLongClick != null) { key[1] = true; onLongClick() }
                true
            }
            KeyEventType.KeyUp -> {
                val click = key[0] && !key[1]
                key[0] = false
                onPress(false)
                if (click) onClick()
                true
            }
            else -> false
        }
    }.focusable().semantics(mergeDescendants = true) {
        role = Role.Button
        semanticsClick { onClick(); true }
        if (onLongClick != null) onLongClick { onLongClick(); true }
    }
}

private val CardBorder = Color.White.copy(alpha = 0.22f)
private val CardOrigin = TransformOrigin(0f, 0.5f)

/** A soft light around the shape, outside its bounds: a shadow layer behind it, cached per size. */
private fun Modifier.glowBehind(color: Color, radius: Dp, corner: Dp) = drawWithCache {
    val paint = android.graphics.Paint().apply {
        this.color = color.copy(alpha = 0f).toArgb() // only the shadow shows
        setShadowLayer(radius.toPx(), 0f, 0f, color.toArgb())
    }
    val r = corner.toPx()
    onDrawBehind { drawIntoCanvas { it.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, paint) } }
}

/**
 * A card grows to the right from its left edge (one graphicsLayer, read at draw time) and draws over its right neighbour. An
 * unfocused card is just a clipped, filled box with the click handling: the layer, the border and the glow exist only once it
 * has had focus (the glow and the border only while it has it).
 */
@Composable
fun CrushCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    container: Color = CrushColors.Surface,
    glow: Color = Color.White,
    focusScale: Float = CrushFocus.CardScale,
    content: @Composable BoxScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val pressed = remember { mutableStateOf(false) } // read at draw time only
    val scale = remember { mutableFloatStateOf(1f) }
    val everFocused = remember { BooleanArray(1) }
    if (focused) everFocused[0] = true
    if (everFocused[0]) LaunchedEffect(focused) {
        animate(scale.floatValue, if (focused) focusScale else 1f, animationSpec = CrushMotion.snap()) { v, _ -> scale.floatValue = v }
    }
    val shape = CrushFocus.TileShape
    Box(
        modifier
            .then(if (focused) Modifier.zIndex(1f) else Modifier)
            .then(if (everFocused[0]) Modifier.graphicsLayer {
                val s = scale.floatValue * (if (pressed.value) 0.98f else 1f)
                scaleX = s; scaleY = s; transformOrigin = CardOrigin
            } else Modifier)
            .then(if (focused) Modifier.glowBehind(glow.copy(alpha = 0.24f), 14.dp, 5.dp) else Modifier)
            .clip(shape).background(container)
            .then(if (focused) Modifier.border(0.75.dp, CardBorder, shape) else Modifier)
            .onFocusChanged { focused = it.hasFocus; if (!it.hasFocus) pressed.value = false }
            .tvClick(onClick, onLongClick) { pressed.value = it },
        content = content,
    )
}

/** Pill button; focus lifts the glass fill instead of flipping to white. [primary] is the one filled action of a menu. */
@Composable
fun CrushButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = CrushSpace.M, vertical = 6.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val on = if (primary) CrushColors.OnAccent else CrushColors.Text
    with(CrushFocus) {
        androidx.tv.material3.Button(
            onClick = onClick,
            modifier = modifier.scaled(source),
            enabled = enabled,
            shape = ButtonDefaults.shape(RoundedCornerShape(50)),
            colors = ButtonDefaults.colors(
                containerColor = if (primary) CrushColors.Accent else ButtonFill,
                contentColor = on,
                focusedContainerColor = if (primary) Color(0xFFB6D0EA) else ButtonFillFocused,
                focusedContentColor = on,
                pressedContainerColor = if (primary) Color(0xFFB6D0EA) else ButtonFillFocused,
                pressedContentColor = on,
                disabledContainerColor = ButtonFill.copy(alpha = 0.04f),
                disabledContentColor = CrushColors.TextDim,
            ),
            scale = ButtonDefaults.scale(focusedScale = 1f),
            border = ButtonDefaults.border(border = hairline(CircleShape), focusedBorder = border(CircleShape)),
            glow = ButtonDefaults.glow(focusedGlow = Glow),
            contentPadding = contentPadding,
            interactionSource = source,
            content = content,
        )
    }
}

@Composable
fun CrushIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    val source = remember { MutableInteractionSource() }
    with(CrushFocus) {
        IconButton(
            onClick = onClick,
            modifier = modifier.size(size).scaled(source),
            shape = IconButtonDefaults.shape(CircleShape),
            colors = IconButtonDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = CrushColors.Text,
                focusedContainerColor = ButtonFillFocused,
                focusedContentColor = CrushColors.Text,
                pressedContainerColor = ButtonFillFocused,
                pressedContentColor = CrushColors.Text,
            ),
            scale = IconButtonDefaults.scale(focusedScale = 1f),
            border = IconButtonDefaults.border(focusedBorder = border(CircleShape)),
            glow = IconButtonDefaults.glow(focusedGlow = Glow),
            interactionSource = source,
        ) { Icon(icon, description, Modifier.size(size * 0.55f)) }
    }
}

/** Clickable container with the shared focus treatment (list rows, pills, pickers). */
@Composable
fun CrushSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = CrushFocus.TileShape,
    onLongClick: (() -> Unit)? = null,
    container: Color = CrushColors.Surface,
    focusScale: Float = CrushFocus.Scale,
    content: @Composable BoxScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    with(CrushFocus) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = modifier.scaled(source, focusScale),
            shape = ClickableSurfaceDefaults.shape(shape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = container,
                contentColor = CrushColors.Text,
                focusedContainerColor = CrushColors.SurfaceHigh,
                focusedContentColor = CrushColors.Text,
                pressedContainerColor = CrushColors.SurfaceHigh,
                pressedContentColor = CrushColors.Text,
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            border = ClickableSurfaceDefaults.border(focusedBorder = border(shape)),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow),
            interactionSource = source,
            content = content,
        )
    }
}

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

/** Settings list row: compact, accent tint when selected, the shared focus treatment. */
@Composable
fun CrushListItem(
    selected: Boolean,
    onClick: () -> Unit,
    headlineContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    supportingContent: (@Composable () -> Unit)? = null,
    leadingContent: (@Composable BoxScope.() -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) = CrushSurface(
    onClick = onClick,
    modifier = modifier.fillMaxWidth(),
    container = if (selected) CrushColors.Accent.copy(alpha = 0.16f) else Color.Transparent,
    focusScale = 1.02f,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = CrushSpace.M, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(CrushSpace.M),
    ) {
        leadingContent?.let { Box(content = it) }
        Column(Modifier.weight(1f)) {
            headlineContent()
            supportingContent?.let {
                androidx.compose.runtime.CompositionLocalProvider(androidx.tv.material3.LocalContentColor provides CrushColors.TextDim) { it() }
            }
        }
        trailingContent?.invoke()
    }
}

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

/** 1.5 stroke, round caps: drawn as lines, not filled glyphs. */
internal fun icon(name: String, vararg paths: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
    paths.forEach {
        addPath(addPathNodes(it), stroke = SolidColor(Color.White), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    }
}.build()

/** A 7-unit rounded square with its corner at (x, y). */
private fun square(x: Int, y: Int) =
    "M${x + 1.5f},$y h4 a1.5,1.5 0 0 1 1.5,1.5 v4 a1.5,1.5 0 0 1 -1.5,1.5 h-4 a1.5,1.5 0 0 1 -1.5,-1.5 v-4 a1.5,1.5 0 0 1 1.5,-1.5z"

/** Thin vector line icons, no icon dependency. */
object CrushIcons {
    val Fullscreen = icon("fullscreen", "M4,9V4h5 M20,9V4h-5 M4,15v5h5 M20,15v5h-5")
    val Apps = icon("apps", square(4, 4), square(13, 4), square(4, 13), square(13, 13))
    val Settings = icon(
        "settings",
        "M18.53,10.49 L21.19,10.55 L21.19,13.45 L18.53,13.51 L17.68,15.55 L19.52,17.47 L17.47,19.52 L15.55,17.68 L13.51,18.53 L13.45,21.19 L10.55,21.19 L10.49,18.53 L8.45,17.68 L6.53,19.52 L4.48,17.47 L6.32,15.55 L5.47,13.51 L2.81,13.45 L2.81,10.55 L5.47,10.49 L6.32,8.45 L4.48,6.53 L6.53,4.48 L8.45,6.32 L10.49,5.47 L10.55,2.81 L13.45,2.81 L13.51,5.47 L15.55,6.32 L17.47,4.48 L19.52,6.53 L17.68,8.45z",
        "M9,12a3,3 0 1 0 6,0a3,3 0 1 0 -6,0z",
    )
    val Play = icon("play", "M8,5.5v13l10.5,-6.5z")
    val Pause = icon("pause", "M9,5.5v13 M15,5.5v13")
    val Previous = icon("previous", "M7,6v12 M18,6.5v11l-8,-5.5z")
    val Next = icon("next", "M17,6v12 M6,6.5v11l8,-5.5z")
    val ChevronLeft = icon("chevron-left", "M14.5,6l-6,6l6,6")
    val ChevronRight = icon("chevron-right", "M9.5,6l6,6l-6,6")
    val Note = icon("note", "M9,18V6l10,-2v12 M9,18a2.5,2.5 0 1 1 -5,0a2.5,2.5 0 1 1 5,0z M19,16a2.5,2.5 0 1 1 -5,0a2.5,2.5 0 1 1 5,0z")
    val Wallpaper = icon("wallpaper", "M4,6h16v12h-16z", "M4,16l5,-5l4,4l3,-3l4,4", "M15,9a1.2,1.2 0 1 0 2.4,0a1.2,1.2 0 1 0 -2.4,0z")
    val WallpaperOff = icon("wallpaper-off", "M4,6h16v12h-16z", "M4,16l5,-5l4,4l3,-3l4,4", "M15,9a1.2,1.2 0 1 0 2.4,0a1.2,1.2 0 1 0 -2.4,0z", "M4,4l16,16")
    val Home = icon("home", "M4,11l8,-6.5l8,6.5", "M6,9.5V19h12V9.5", "M10,19v-5h4v5")
    val Look = icon("look", "M12,4a8,8 0 1 0 0,16a8,8 0 1 0 0,-16z", "M12,4v16", "M12,8h4.5 M12,12h8 M12,16h4.5")
    val Moon = icon("moon", "M19,14.5A7.5,7.5 0 1 1 9.5,5a6,6 0 0 0 9.5,9.5z")
    val Plus = icon("plus", "M12,5v14 M5,12h14")
    val ListPlus = icon("list-plus", "M4,7h10 M4,12h10 M4,17h6 M17,14v6 M14,17h6")
    val Remove = icon("remove", "M12,4a8,8 0 1 0 0,16a8,8 0 1 0 0,-16z", "M8.5,12h7")
    val Move = icon("move", "M3,12h18 M7,8l-4,4l4,4 M17,8l4,4l-4,4")
    val Info = icon("info", "M12,4a8,8 0 1 0 0,16a8,8 0 1 0 0,-16z", "M12,11v5 M12,8v0.01")
    val Hide = icon("hide", "M3,12s3.5,-6 9,-6s9,6 9,6s-3.5,6 -9,6s-9,-6 -9,-6z", "M12,9.5a2.5,2.5 0 1,0 0.01,0z", "M4.5,4.5l15,15")
    val Trash = icon("trash", "M5,7h14 M10,7V5h4v2 M7,7l0.8,12h8.4l0.8,-12")
    val Pin = icon("pin", "M12,21s-6,-5.5 -6,-11a6,6 0 0 1 12,0c0,5.5 -6,11 -6,11z", "M10,10a2,2 0 1 0 4,0a2,2 0 1 0 -4,0z")
}

/**
 * Text wider than its box drifts slowly to its end and back, pausing at each end; text that fits stays still. Only the
 * draw layer moves (no recomposition while it runs). Put it on a single-line Text that has a bounded width. A side where
 * the text continues out of view shows a fixed "…" (drawn in [style] and [color], the same ones the Text has).
 */
fun Modifier.pingPongMarquee(style: TextStyle, color: Color, speed: Dp = 8.dp, pauseMs: Long = 2_500): Modifier = composed {
    val measurer = rememberTextMeasurer()
    val base = LocalTextStyle.current
    val dots = remember(style, base) { measurer.measure("…", base.merge(style)) }
    val overflow = remember { mutableIntStateOf(0) }
    val shift = remember { Animatable(0f) }
    val pxPerSec = with(LocalDensity.current) { speed.toPx() }
    LaunchedEffect(overflow.intValue) {
        shift.snapTo(0f)
        val o = overflow.intValue.toFloat()
        if (o <= 0f) return@LaunchedEffect
        val ms = (o / pxPerSec * 1000).toInt().coerceAtLeast(4_000) // a few letters still glide, never snap
        while (true) {
            delay(pauseMs); shift.animateTo(-o, tween(ms, easing = CrushMotion.Ease))
            delay(pauseMs); shift.animateTo(0f, tween(ms, easing = CrushMotion.Ease))
        }
    }
    clipToBounds().drawWithContent {
        val o = overflow.intValue
        if (o <= 0) return@drawWithContent drawContent()
        val ew = dots.size.width.toFloat()
        val y = (size.height - dots.size.height) / 2
        // Zone widths grow with what is hidden, so the ellipsis fades in instead of popping.
        val left = minOf(ew, -shift.value).coerceAtLeast(0f)
        val right = minOf(ew, o + shift.value).coerceAtLeast(0f)
        clipRect(left = left, right = size.width - right) { this@drawWithContent.drawContent() }
        if (left > 0f) drawText(dots, color, Offset(0f, y), alpha = left / ew)
        if (right > 0f) drawText(dots, color, Offset(size.width - ew, y), alpha = right / ew)
    }.layout { m, c ->
        val p = m.measure(c.copy(minWidth = 0, maxWidth = Constraints.Infinity))
        val w = if (c.hasBoundedWidth) minOf(p.width, c.maxWidth) else p.width
        val o = p.width - w
        if (overflow.intValue != o) overflow.intValue = o
        layout(maxOf(w, c.minWidth), p.height) { p.placeWithLayer(0, 0) { translationX = shift.value } }
    }
}

