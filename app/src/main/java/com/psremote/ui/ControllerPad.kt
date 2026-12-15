package com.psremote.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.psremote.core.RemoteButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt

/** "Controller" tab: every DualSense button, both sticks and a working touchpad. */
@Composable
fun ControllerPad(sink: ButtonSink, modifier: Modifier = Modifier) {
    val leftHanded = LocalUiSettings.current.leftHanded
    BoxWithConstraints(modifier.fillMaxSize()) {
        // Shrink everything a little on short screens (or when the keyboard is open).
        val fit = (maxHeight / 600.dp).coerceIn(0.72f, 1f) * keyScale
        val s = minOf(fit, (maxWidth / 380.dp) * keyScale)
        Column(
            Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ShoulderKey(RemoteButton.L2, "L2", sink, s)
                    ShoulderKey(RemoteButton.L1, "L1", sink, s)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ShoulderKey(RemoteButton.R1, "R1", sink, s)
                    ShoulderKey(RemoteButton.R2, "R2", sink, s)
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PillKey(RemoteButton.CREATE, "Create", sink, s)
                Touchpad(sink, Modifier.weight(1f).padding(horizontal = 10.dp).height(96.dp * s))
                PillKey(RemoteButton.OPTIONS, "Options", sink, s)
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (leftHanded) {
                    FaceButtons(sink, key = 56.dp * s)
                    DPad(sink, key = 52.dp * s)
                } else {
                    DPad(sink, key = 52.dp * s)
                    FaceButtons(sink, key = 56.dp * s)
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Thumbstick(right = false, click = RemoteButton.L3, sink = sink, size = 118.dp * s)
                HoldKey(RemoteButton.PS, sink, "PS button", Modifier.size(56.dp * s), CircleShape, RemoteColors.SurfaceHigh) {
                    Text("PS", fontWeight = FontWeight.Bold, fontSize = (17 * s).sp, color = RemoteColors.OnKey)
                }
                Thumbstick(right = true, click = RemoteButton.R3, sink = sink, size = 118.dp * s)
            }
        }
    }
}

@Composable
private fun ShoulderKey(b: RemoteButton, label: String, sink: ButtonSink, s: Float) {
    HoldKey(b, sink, label, Modifier.width(68.dp * s).height(42.dp * s), RoundedCornerShape(14.dp)) {
        Text(label, fontWeight = FontWeight.SemiBold, color = RemoteColors.OnKey, fontSize = (15 * s).sp)
    }
}

@Composable
private fun PillKey(b: RemoteButton, label: String, sink: ButtonSink, s: Float) {
    HoldKey(b, sink, label, Modifier.width(72.dp * s).height(36.dp * s), RoundedCornerShape(50)) {
        Text(label, fontSize = (12 * s).sp, color = RemoteColors.OnKey)
    }
}

@Composable
fun DPad(sink: ButtonSink, key: Dp) {
    @Composable
    fun Arrow(b: RemoteButton, icon: ImageVector, label: String) =
        HoldKey(b, sink, label, Modifier.size(key), RoundedCornerShape(14.dp)) {
            Icon(icon, contentDescription = null, tint = RemoteColors.OnKey, modifier = Modifier.size(key * 0.6f))
        }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Arrow(RemoteButton.UP, Icons.Rounded.KeyboardArrowUp, "Up")
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Arrow(RemoteButton.LEFT, Icons.Rounded.KeyboardArrowLeft, "Left")
            Box(Modifier.size(key))
            Arrow(RemoteButton.RIGHT, Icons.Rounded.KeyboardArrowRight, "Right")
        }
        Arrow(RemoteButton.DOWN, Icons.Rounded.KeyboardArrowDown, "Down")
    }
}

enum class Glyph { TRIANGLE, CIRCLE, CROSS, SQUARE }

@Composable
fun FaceButtons(sink: ButtonSink, key: Dp) {
    @Composable
    fun Face(b: RemoteButton, glyph: Glyph, label: String) =
        HoldKey(b, sink, label, Modifier.size(key), CircleShape) { FaceGlyph(glyph, Modifier.size(key * 0.42f)) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Face(RemoteButton.TRIANGLE, Glyph.TRIANGLE, "Triangle")
        Row {
            Face(RemoteButton.SQUARE, Glyph.SQUARE, "Square")
            Box(Modifier.size(key * 0.9f))
            Face(RemoteButton.CIRCLE, Glyph.CIRCLE, "Circle")
        }
        Face(RemoteButton.CROSS, Glyph.CROSS, "Cross")
    }
}

@Composable
fun FaceGlyph(glyph: Glyph, modifier: Modifier = Modifier) {
    val color: Color = when (glyph) {
        Glyph.TRIANGLE -> RemoteColors.Triangle
        Glyph.CIRCLE -> RemoteColors.Circle
        Glyph.CROSS -> RemoteColors.Cross
        Glyph.SQUARE -> RemoteColors.Square
    }
    Canvas(modifier) {
        val w = size.minDimension
        val stroke = Stroke(width = w * 0.11f, cap = StrokeCap.Round)
        when (glyph) {
            Glyph.CIRCLE -> drawCircle(color, radius = w * 0.42f, style = stroke)
            Glyph.SQUARE -> drawRect(color, topLeft = Offset(w * 0.12f, w * 0.12f), size = Size(w * 0.76f, w * 0.76f), style = stroke)
            Glyph.CROSS -> {
                drawLine(color, Offset(w * 0.12f, w * 0.12f), Offset(w * 0.88f, w * 0.88f), w * 0.11f, StrokeCap.Round)
                drawLine(color, Offset(w * 0.88f, w * 0.12f), Offset(w * 0.12f, w * 0.88f), w * 0.11f, StrokeCap.Round)
            }
            Glyph.TRIANGLE -> drawPath(Path().apply {
                moveTo(w * 0.5f, w * 0.08f)
                lineTo(w * 0.94f, w * 0.86f)
                lineTo(w * 0.06f, w * 0.86f)
                close()
            }, color, style = stroke)
        }
    }
}

/**
 * Analog stick: drag the knob; it springs back to the centre when you let go.
 * A quick tap without moving clicks the stick (L3 / R3).
 */
@Composable
private fun Thumbstick(right: Boolean, click: RemoteButton, sink: ButtonSink, size: Dp) {
    val haptics = LocalHapticFeedback.current
    val level by rememberUpdatedState(hapticLevel)
    val scope = rememberCoroutineScope()
    val knob = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val density = LocalDensity.current
    val tapSlop = with(density) { 10.dp.toPx() }
    val enabled = sink.isSupported(click)
    val surface = RemoteColors.Surface
    val ring = RemoteColors.SurfaceHigh
    val label = if (right) "Right stick" else "Left stick"

    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(surface)
            .border(1.dp, RemoteColors.Outline, CircleShape)
            .semantics { contentDescription = "$label. Drag to move, tap to press ${click.name}" }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val travel = this.size.width / 2f * 0.62f
                awaitEachGesture {
                    // The stick moves relative to where the finger lands, so a tap (L3/R3) never nudges it.
                    val down = awaitFirstDown()
                    haptics.tick(level)
                    val start = System.currentTimeMillis()
                    var maxMove = 0f
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        if (change.positionChange() != Offset.Zero) {
                            change.consume()
                            var d = change.position - down.position
                            val len = hypot(d.x, d.y)
                            maxMove = maxOf(maxMove, len)
                            if (len > travel) d *= travel / len
                            scope.launch { knob.snapTo(d) }
                            sink.stick(right, d.x / travel, d.y / travel)
                        }
                    }
                    sink.stick(right, 0f, 0f)
                    scope.launch { knob.animateTo(Offset.Zero, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium)) }
                    if (maxMove < tapSlop && System.currentTimeMillis() - start < 250) {
                        sink.press(click)
                        scope.launch {
                            delay(70)
                            sink.release(click)
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(ring, radius = this.size.minDimension * 0.31f, style = Stroke(width = 2.dp.toPx()))
        }
        Box(
            Modifier
                .offset { IntOffset(knob.value.x.roundToInt(), knob.value.y.roundToInt()) }
                .size(size * 0.46f)
                .clip(CircleShape)
                .background(RemoteColors.Key)
                .border(1.dp, RemoteColors.Outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(if (right) "R" else "L", color = RemoteColors.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/**
 * The DualSense touchpad: up to two fingers are tracked and sent to the PS5.
 * A quick tap without moving clicks the touchpad, like pressing it down on the controller.
 */
@Composable
private fun Touchpad(sink: ButtonSink, modifier: Modifier) {
    val haptics = LocalHapticFeedback.current
    val level by rememberUpdatedState(hapticLevel)
    val scope = rememberCoroutineScope()
    val fingers = remember { mutableStateListOf<Offset>() }
    val dot = RemoteColors.Accent
    val tapSlop = with(LocalDensity.current) { 12.dp.toPx() }
    val enabled = sink.isSupported(RemoteButton.TOUCHPAD)
    val shape = RoundedCornerShape(18.dp)

    Box(
        modifier
            .clip(shape)
            .background(RemoteColors.Key)
            .border(1.dp, RemoteColors.Outline, shape)
            .semantics { contentDescription = "Touchpad. Drag to swipe, tap to click" }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val first = awaitFirstDown()
                    haptics.tick(level)
                    val start = System.currentTimeMillis()
                    val slots = HashMap<PointerId, Int>()
                    val positions = HashMap<PointerId, Offset>()
                    var moved = false
                    var maxFingers = 0
                    fun norm(p: Offset) = Offset(
                        (p.x / this.size.width).coerceIn(0f, 1f),
                        (p.y / this.size.height).coerceIn(0f, 1f),
                    )
                    fun send(id: PointerId, p: Offset, down: Boolean) {
                        val slot = slots[id] ?: return
                        val n = norm(p)
                        sink.touch(slot, n.x, n.y, down)
                    }
                    slots[first.id] = 0
                    positions[first.id] = first.position
                    send(first.id, first.position, true)
                    fingers.clear(); fingers.add(first.position)
                    maxFingers = 1
                    while (slots.isNotEmpty()) {
                        val event = awaitPointerEvent()
                        for (c in event.changes) {
                            if (c.pressed && c.id !in slots) {
                                val free = (0..1).firstOrNull { it !in slots.values } ?: continue
                                slots[c.id] = free
                                positions[c.id] = c.position
                                send(c.id, c.position, true)
                                maxFingers = maxOf(maxFingers, slots.size)
                            } else if (c.id in slots) {
                                if (!c.pressed) {
                                    send(c.id, c.position, false)
                                    slots.remove(c.id)
                                    positions.remove(c.id)
                                } else if (c.positionChange() != Offset.Zero) {
                                    c.consume()
                                    if ((c.position - first.position).getDistance() > tapSlop) moved = true
                                    positions[c.id] = c.position
                                    send(c.id, c.position, true)
                                }
                            }
                        }
                        fingers.clear(); fingers.addAll(positions.values)
                    }
                    fingers.clear()
                    if (!moved && maxFingers == 1 && System.currentTimeMillis() - start < 250) {
                        sink.press(RemoteButton.TOUCHPAD)
                        scope.launch {
                            delay(70)
                            sink.release(RemoteButton.TOUCHPAD)
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (fingers.isEmpty()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Touchpad", color = RemoteColors.OnKey, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text("swipe · tap to click", color = RemoteColors.Muted, fontSize = 11.sp)
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            fingers.forEach { p ->
                drawCircle(dot.copy(alpha = 0.25f), radius = 22.dp.toPx(), center = p)
                drawCircle(dot, radius = 7.dp.toPx(), center = p)
            }
        }
    }
}
