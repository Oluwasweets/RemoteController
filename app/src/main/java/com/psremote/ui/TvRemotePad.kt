package com.psremote.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.psremote.core.RemoteButton
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** "TV remote" tab: a simple media-remote look for Netflix, YouTube and the PS5 menus. */
@Composable
fun TvRemotePad(sink: ButtonSink, onPower: () -> Unit, modifier: Modifier = Modifier) {
    var swipeMode by rememberSaveable { mutableStateOf(false) }
    val keys = LocalUiSettings.current.tvKeys
    val s = keyScale
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(RemoteColors.SurfaceHigh).clickable(onClickLabel = "Power") { onPower() },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.PowerSettingsNew, "Power", tint = RemoteColors.Danger, modifier = Modifier.size(22.dp)) }

            SegmentedSwitch(
                options = listOf(false, true),
                selected = swipeMode,
                label = { if (it) "Swipe" else "Buttons" },
                icon = { if (it) Icons.Rounded.Swipe else Icons.Rounded.Gamepad },
                onSelect = { swipeMode = it },
                modifier = Modifier.weight(1f),
            )
        }

        // The d-pad takes whatever height is left, so it can never crowd the buttons below it.
        BoxWithConstraints(
            Modifier.weight(1f).fillMaxWidth().padding(vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            val side = minOf(maxWidth, maxHeight, 360.dp)
            Box(Modifier.size(side), contentAlignment = Alignment.Center) {
                if (swipeMode) SwipePad(sink) else NavPad(sink)
            }
        }

        // Six keys the user can change in Settings › TV remote buttons. The middle of the bottom row is the big one.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            keys.take(3).forEach { RemoteIconKey(it, sink, size = 58.dp * s) }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            keys.drop(3).forEachIndexed { i, b ->
                if (i == 1) RemoteIconKey(b, sink, size = 70.dp * s, accent = true) else RemoteIconKey(b, sink, size = 58.dp * s)
            }
        }
    }
}

@Composable
private fun RemoteIconKey(b: RemoteButton, sink: ButtonSink, size: Dp, accent: Boolean = false) {
    val info = b.info()
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(84.dp)) {
        // Fixed-height slot so labels line up even when one key is bigger.
        Box(Modifier.height(70.dp * keyScale), contentAlignment = Alignment.Center) {
            HoldKey(b, sink, info.label, Modifier.size(size), CircleShape, if (accent) RemoteColors.Accent else RemoteColors.Key) {
                ButtonFace(b, size * 0.42f, tint = if (accent) RemoteColors.OnAccent else RemoteColors.OnKey)
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(info.label, fontSize = 11.sp, color = RemoteColors.Muted, maxLines = 1)
    }
}

/**
 * Square remote d-pad: the pad is split along its diagonals, so each arrow is a wedge that
 * fills its whole side (Up runs corner to corner until it meets Left and Right), around a
 * square OK key. One touch handler picks the arrow by which wedge the finger lands in, so
 * the wedges' overlapping bounds never fight over a touch.
 */
@Composable
private fun NavPad(sink: ButtonSink) {
    val haptics = LocalHapticFeedback.current
    val level by rememberUpdatedState(hapticLevel)
    var pressedDir by remember { mutableStateOf<RemoteButton?>(null) }
    val okFraction = 0.38f
    val band = (1f - okFraction) / 2f
    val gap = 6.dp
    val padShape = RoundedCornerShape(32.dp)
    val okShape = RoundedCornerShape(20.dp)
    // Theme colours, read here because the Canvas below isn't composable.
    val surface = RemoteColors.Surface
    val keyColor = RemoteColors.Key
    val keyPressed = RemoteColors.KeyPressed

    Box(
        Modifier
            .fillMaxSize()
            .clip(padShape)
            .background(surface)
            .border(1.dp, RemoteColors.Outline, padShape)
            .padding(gap)
            .clip(RoundedCornerShape(32.dp - gap)),
        contentAlignment = Alignment.Center,
    ) {
        // Wedges, with surface-coloured seams drawn over them along the diagonals and around OK.
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h / 2f
            val half = size.minDimension * okFraction / 2f
            val seam = gap.toPx()
            fun wedge(b: RemoteButton, p0: Offset, p1: Offset, p2: Offset, p3: Offset) {
                val path = Path().apply {
                    moveTo(p0.x, p0.y)
                    lineTo(p1.x, p1.y)
                    lineTo(p2.x, p2.y)
                    lineTo(p3.x, p3.y)
                    close()
                }
                val base = if (pressedDir == b) keyPressed else keyColor
                drawPath(path, if (sink.isSupported(b)) base else base.copy(alpha = 0.35f))
            }
            val tl = Offset(cx - half, cy - half)
            val tr = Offset(cx + half, cy - half)
            val br = Offset(cx + half, cy + half)
            val bl = Offset(cx - half, cy + half)
            wedge(RemoteButton.UP, Offset(0f, 0f), Offset(w, 0f), tr, tl)
            wedge(RemoteButton.RIGHT, Offset(w, 0f), Offset(w, h), br, tr)
            wedge(RemoteButton.DOWN, Offset(w, h), Offset(0f, h), bl, br)
            wedge(RemoteButton.LEFT, Offset(0f, h), Offset(0f, 0f), tl, bl)
            drawLine(surface, Offset(0f, 0f), tl, seam)
            drawLine(surface, Offset(w, 0f), tr, seam)
            drawLine(surface, Offset(w, h), br, seam)
            drawLine(surface, Offset(0f, h), bl, seam)
            val r = 20.dp.toPx() + seam
            drawRoundRect(
                surface,
                topLeft = Offset(tl.x - seam, tl.y - seam),
                size = Size(2 * (half + seam), 2 * (half + seam)),
                cornerRadius = CornerRadius(r, r),
            )
        }

        // Arrow icons, centred in each side's band; these also carry the accessibility nodes.
        @Composable
        fun ArrowLabel(b: RemoteButton, icon: ImageVector, label: String, align: Alignment, bandModifier: Modifier) =
            Box(Modifier.fillMaxSize(), contentAlignment = align) {
                Box(
                    bandModifier.semantics {
                        contentDescription = label
                        role = Role.Button
                        onClick {
                            sink.press(b)
                            sink.release(b)
                            true
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        icon, null,
                        tint = RemoteColors.OnKey.copy(alpha = if (sink.isSupported(b)) 1f else 0.35f),
                        modifier = Modifier.size(48.dp),
                    )
                }
            }
        ArrowLabel(RemoteButton.UP, Icons.Rounded.KeyboardArrowUp, "Up", Alignment.TopCenter, Modifier.fillMaxWidth().fillMaxHeight(band))
        ArrowLabel(RemoteButton.DOWN, Icons.Rounded.KeyboardArrowDown, "Down", Alignment.BottomCenter, Modifier.fillMaxWidth().fillMaxHeight(band))
        ArrowLabel(RemoteButton.LEFT, Icons.Rounded.KeyboardArrowLeft, "Left", Alignment.CenterStart, Modifier.fillMaxHeight().fillMaxWidth(band))
        ArrowLabel(RemoteButton.RIGHT, Icons.Rounded.KeyboardArrowRight, "Right", Alignment.CenterEnd, Modifier.fillMaxHeight().fillMaxWidth(band))

        // Touch layer for the four wedges. OK sits above it, so touches on OK never reach here.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(sink) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val dx = down.position.x - size.width / 2f
                        val dy = down.position.y - size.height / 2f
                        val dir = if (abs(dx) > abs(dy)) {
                            if (dx > 0) RemoteButton.RIGHT else RemoteButton.LEFT
                        } else {
                            if (dy > 0) RemoteButton.DOWN else RemoteButton.UP
                        }
                        if (!sink.isSupported(dir)) return@awaitEachGesture
                        pressedDir = dir
                        haptics.tick(level)
                        sink.press(dir)
                        try {
                            waitForUpOrCancellation()
                        } finally {
                            pressedDir = null
                            sink.release(dir)
                        }
                    }
                },
        )

        HoldKey(RemoteButton.CROSS, sink, "OK", Modifier.fillMaxSize(okFraction), okShape, RemoteColors.SurfaceHigh) {
            Text("OK", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = RemoteColors.OnKey)
        }
    }
}

/**
 * Swipe to move, tap to select. Swiping and keeping the finger down holds that direction,
 * so the PS5 keeps scrolling until you lift your finger.
 */
@Composable
private fun SwipePad(sink: ButtonSink) {
    val haptics = LocalHapticFeedback.current
    val level by rememberUpdatedState(hapticLevel)
    Box(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(32.dp))
            .background(RemoteColors.Surface)
            .border(1.dp, RemoteColors.Outline, RoundedCornerShape(32.dp))
            .pointerInput(Unit) {
                val threshold = 36.dp.toPx()
                coroutineScope {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        var origin: Offset = down.position
                        var held: RemoteButton? = null
                        var moved = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            if (change.positionChange() != Offset.Zero) change.consume()
                            val d = change.position - origin
                            if (abs(d.x) < threshold && abs(d.y) < threshold) continue
                            val dir = if (abs(d.x) > abs(d.y)) {
                                if (d.x > 0) RemoteButton.RIGHT else RemoteButton.LEFT
                            } else {
                                if (d.y > 0) RemoteButton.DOWN else RemoteButton.UP
                            }
                            moved = true
                            if (dir != held) {
                                held?.let { sink.release(it) }
                                sink.press(dir)
                                haptics.tick(level)
                                held = dir
                            } else {
                                // Same direction again: release and re-press to step one more item.
                                sink.release(dir)
                                sink.press(dir)
                                haptics.tick(level)
                            }
                            origin = change.position
                        }
                        held?.let { sink.release(it) }
                        if (!moved) {
                            haptics.tick(level)
                            sink.press(RemoteButton.CROSS)
                            launch {
                                delay(60)
                                sink.release(RemoteButton.CROSS)
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.Swipe, null, tint = RemoteColors.Muted, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(8.dp))
            Text("Swipe to move · tap to select", color = RemoteColors.Muted, fontSize = 14.sp)
        }
    }
}
