package com.psremote.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.psremote.core.RemoteButton
import com.psremote.data.HapticLevel

/** Sends button-down on touch and button-up on release, so holding a key auto-scrolls on the PS5. */
interface ButtonSink {
    fun isSupported(b: RemoteButton): Boolean
    fun press(b: RemoteButton)
    fun release(b: RemoteButton)
    /** Analog stick, x and y in -1..1 (y down is positive). */
    fun stick(right: Boolean, x: Float, y: Float) {}
    /** Touchpad finger [slot] (0 or 1) at x, y in 0..1; [down] false lifts it. */
    fun touch(slot: Int, x: Float, y: Float, down: Boolean) {}
}

/** A short vibration that follows the Haptics setting. */
fun HapticFeedback.tick(level: HapticLevel) {
    when (level) {
        HapticLevel.OFF -> Unit
        HapticLevel.LIGHT -> performHapticFeedback(HapticFeedbackType.VirtualKey)
        HapticLevel.STRONG -> performHapticFeedback(HapticFeedbackType.LongPress)
    }
}

@Composable
fun HoldKey(
    button: RemoteButton,
    sink: ButtonSink,
    label: String,
    modifier: Modifier = Modifier,
    shape: Shape,
    color: Color = RemoteColors.Key,
    content: @Composable () -> Unit,
) {
    val enabled = sink.isSupported(button)
    HoldSurface(
        onPress = { sink.press(button) },
        onRelease = { sink.release(button) },
        enabled = enabled,
        label = label,
        modifier = modifier,
        shape = shape,
        color = color,
        content = content,
    )
}

@Composable
fun HoldSurface(
    onPress: () -> Unit,
    onRelease: () -> Unit,
    enabled: Boolean,
    label: String,
    modifier: Modifier = Modifier,
    shape: Shape,
    color: Color = RemoteColors.Key,
    content: @Composable () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val level = hapticLevel
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        if (pressed) 0.92f else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessHigh),
        label = "keyScale",
    )
    val bg by animateColorAsState(if (pressed) RemoteColors.KeyPressed else color, label = "keyColor")
    val currentPress by rememberUpdatedState(onPress)
    val currentRelease by rememberUpdatedState(onRelease)
    val currentLevel by rememberUpdatedState(level)
    Box(
        modifier = modifier
            .scale(scale)
            .clip(shape)
            .background(bg)
            .border(1.dp, RemoteColors.Outline, shape)
            .alpha(if (enabled) 1f else 0.35f)
            .semantics {
                contentDescription = label
                role = Role.Button
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    haptics.tick(currentLevel)
                    currentPress()
                    try {
                        waitForUpOrCancellation()
                    } finally {
                        pressed = false
                        currentRelease()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) { content() }
}

// ------------------------------------------------------------------------ button catalogue

/** How a button is shown on an editable key: a name and either an icon, a face glyph or short text. */
data class ButtonInfo(val label: String, val icon: ImageVector? = null, val glyph: Glyph? = null, val text: String? = null)

fun RemoteButton.info(): ButtonInfo = when (this) {
    RemoteButton.UP -> ButtonInfo("Up", Icons.Rounded.KeyboardArrowUp)
    RemoteButton.DOWN -> ButtonInfo("Down", Icons.Rounded.KeyboardArrowDown)
    RemoteButton.LEFT -> ButtonInfo("Left", Icons.Rounded.KeyboardArrowLeft)
    RemoteButton.RIGHT -> ButtonInfo("Right", Icons.Rounded.KeyboardArrowRight)
    RemoteButton.CROSS -> ButtonInfo("Select (✕)", glyph = Glyph.CROSS)
    RemoteButton.CIRCLE -> ButtonInfo("Back", Icons.AutoMirrored.Rounded.ArrowBack)
    RemoteButton.SQUARE -> ButtonInfo("Square", glyph = Glyph.SQUARE)
    RemoteButton.TRIANGLE -> ButtonInfo("Triangle", glyph = Glyph.TRIANGLE)
    RemoteButton.L1 -> ButtonInfo("L1", text = "L1")
    RemoteButton.R1 -> ButtonInfo("R1", text = "R1")
    RemoteButton.L2 -> ButtonInfo("L2", text = "L2")
    RemoteButton.R2 -> ButtonInfo("R2", text = "R2")
    RemoteButton.L3 -> ButtonInfo("L3", text = "L3")
    RemoteButton.R3 -> ButtonInfo("R3", text = "R3")
    RemoteButton.OPTIONS -> ButtonInfo("Menu", Icons.Rounded.Menu)
    RemoteButton.CREATE -> ButtonInfo("Create", Icons.Rounded.IosShare)
    RemoteButton.TOUCHPAD -> ButtonInfo("Touchpad", Icons.Rounded.TouchApp)
    RemoteButton.PS -> ButtonInfo("Home", Icons.Rounded.Home)
    RemoteButton.PLAY_PAUSE -> ButtonInfo("Play / pause", Icons.Rounded.PlayArrow)
    RemoteButton.REWIND -> ButtonInfo("Rewind", Icons.Rounded.FastRewind)
    RemoteButton.FAST_FORWARD -> ButtonInfo("Fast forward", Icons.Rounded.FastForward)
}

/** Buttons offered when the user edits a TV remote key (the d-pad and OK already have their own). */
val ASSIGNABLE_BUTTONS = listOf(
    RemoteButton.CIRCLE, RemoteButton.PS, RemoteButton.OPTIONS,
    RemoteButton.REWIND, RemoteButton.PLAY_PAUSE, RemoteButton.FAST_FORWARD,
    RemoteButton.TRIANGLE, RemoteButton.SQUARE, RemoteButton.CROSS,
    RemoteButton.L1, RemoteButton.R1, RemoteButton.L2, RemoteButton.R2,
    RemoteButton.L3, RemoteButton.R3, RemoteButton.CREATE, RemoteButton.TOUCHPAD,
)

/** Draws a button's icon, glyph or text at [size]. */
@Composable
fun ButtonFace(b: RemoteButton, size: Dp, tint: Color = RemoteColors.OnKey) {
    val info = b.info()
    when {
        info.icon != null -> Icon(info.icon, null, tint = tint, modifier = Modifier.size(size))
        info.glyph != null -> FaceGlyph(info.glyph, Modifier.size(size * 0.85f))
        else -> Text(info.text.orEmpty(), color = tint, fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.6f).sp)
    }
}

// ------------------------------------------------------------------------ segmented switch

/** A pill-shaped switch with a sliding highlight, used for tabs and settings choices. */
@Composable
fun <T> SegmentedSwitch(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    icon: ((T) -> ImageVector?)? = null,
    height: Dp = 44.dp,
) {
    val haptics = LocalHapticFeedback.current
    val level = hapticLevel
    BoxWithConstraints(
        modifier
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(RemoteColors.SurfaceHigh)
            .padding(4.dp),
    ) {
        val segment = maxWidth / options.size
        val index = options.indexOf(selected).coerceAtLeast(0)
        val offset by animateDpAsState(
            segment * index,
            spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
            label = "segment",
        )
        Box(
            Modifier
                .offset(x = offset)
                .width(segment)
                .fillMaxHeight()
                .clip(RoundedCornerShape(50))
                .background(RemoteColors.Surface)
                .border(1.dp, RemoteColors.Outline, RoundedCornerShape(50)),
        )
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            options.forEach { option ->
                val isSelected = option == selected
                val color by animateColorAsState(if (isSelected) RemoteColors.OnKey else RemoteColors.Muted, label = "segText")
                Row(
                    Modifier
                        .width(segment)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .semantics { this.selected = isSelected; role = Role.Tab }
                        .clickable {
                            if (!isSelected) haptics.tick(level)
                            onSelect(option)
                        },
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    icon?.invoke(option)?.let {
                        Icon(it, null, tint = color, modifier = Modifier.size(18.dp))
                        Box(Modifier.width(6.dp))
                    }
                    Text(
                        label(option), color = color, fontSize = 14.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
