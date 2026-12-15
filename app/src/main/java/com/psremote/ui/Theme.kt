package com.psremote.ui

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.psremote.data.HapticLevel
import com.psremote.data.ThemeMode
import com.psremote.data.UiSettings

@Immutable
data class RemotePalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val key: Color,
    val keyPressed: Color,
    val accent: Color,
    val onAccent: Color,
    val onKey: Color,
    val muted: Color,
    val outline: Color,
    val danger: Color,
    val ok: Color,
    val triangle: Color,
    val circle: Color,
    val cross: Color,
    val square: Color,
)

val DarkPalette = RemotePalette(
    isDark = true,
    background = Color(0xFF0B0D12),
    surface = Color(0xFF151922),
    surfaceHigh = Color(0xFF212733),
    key = Color(0xFF252B37),
    keyPressed = Color(0xFF3A4458),
    accent = Color(0xFF3B82F6),
    onAccent = Color.White,
    onKey = Color(0xFFE8ECF4),
    muted = Color(0xFF8A93A6),
    outline = Color.White.copy(alpha = 0.07f),
    danger = Color(0xFFEF5350),
    ok = Color(0xFF34B27B),
    triangle = Color(0xFF3CC8A8),
    circle = Color(0xFFF2545B),
    cross = Color(0xFF7CA7F8),
    square = Color(0xFFE58BC8),
)

val LightPalette = RemotePalette(
    isDark = false,
    background = Color(0xFFF3F5F9),
    surface = Color(0xFFFFFFFF),
    surfaceHigh = Color(0xFFE9EDF4),
    key = Color(0xFFE6EAF1),
    keyPressed = Color(0xFFCCD5E3),
    accent = Color(0xFF2563EB),
    onAccent = Color.White,
    onKey = Color(0xFF151922),
    muted = Color(0xFF636C7E),
    outline = Color.Black.copy(alpha = 0.07f),
    danger = Color(0xFFD93D42),
    ok = Color(0xFF1F9157),
    triangle = Color(0xFF15967A),
    circle = Color(0xFFD9363E),
    cross = Color(0xFF3F6FD6),
    square = Color(0xFFB64F98),
)

val LocalRemotePalette = staticCompositionLocalOf { DarkPalette }
val LocalUiSettings = staticCompositionLocalOf { UiSettings() }

/** Theme-aware colours. Read them in composable code; capture them in a val before drawing in a Canvas. */
object RemoteColors {
    val Background: Color @Composable @ReadOnlyComposable get() = LocalRemotePalette.current.background
    val Surface: Color @Composable @ReadOnlyComposable get() = LocalRemotePalette.current.surface
    val SurfaceHigh: Color @Composable @ReadOnlyComposable get() = LocalRemotePalette.current.surfaceHigh
    val Key: Color @Composable @ReadOnlyComposable get() = LocalRemotePalette.current.key
    val KeyPressed: Color @Composable @ReadOnlyComposable get() = LocalRemotePalette.current.keyPressed
    val Accent: Color @Composable @ReadOnlyComposable get() = LocalRemotePalette.current.accent
    val OnAccent: Color @Composable @ReadOnlyComposable get() = LocalRemotePalette.current.onAccent
    val OnKey: Color @Composable @ReadOnlyComposable get() = LocalRemotePalette.current.onKey
    val Muted: Color @Composable @ReadOnlyComposable get() = LocalRemotePalette.current.muted
    val Outline: Color @Composable @ReadOnlyComposable get() = LocalRemotePalette.current.outline
    val Danger: Color @Composable @ReadOnlyComposable get() = LocalRemotePalette.current.danger
    val Ok: Color @Composable @ReadOnlyComposable get() = LocalRemotePalette.current.ok

    // Face button glyph colours.
    val Triangle: Color @Composable @ReadOnlyComposable get() = LocalRemotePalette.current.triangle
    val Circle: Color @Composable @ReadOnlyComposable get() = LocalRemotePalette.current.circle
    val Cross: Color @Composable @ReadOnlyComposable get() = LocalRemotePalette.current.cross
    val Square: Color @Composable @ReadOnlyComposable get() = LocalRemotePalette.current.square
}

/** Size multiplier for keys, from the "Large buttons" setting. */
val keyScale: Float @Composable @ReadOnlyComposable get() = if (LocalUiSettings.current.largeButtons) 1.15f else 1f

val hapticLevel: HapticLevel @Composable @ReadOnlyComposable get() = LocalUiSettings.current.haptics

@Composable
fun PsRemoteTheme(settings: UiSettings, content: @Composable () -> Unit) {
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val target = if (dark) DarkPalette else LightPalette
    val palette = target.animated()

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    val scheme = if (dark) darkColorScheme(
        primary = palette.accent, onPrimary = palette.onAccent,
        background = palette.background, onBackground = palette.onKey,
        surface = palette.surface, onSurface = palette.onKey,
        surfaceVariant = palette.surfaceHigh, onSurfaceVariant = palette.muted,
        surfaceContainer = palette.surface, surfaceContainerHigh = palette.surfaceHigh,
        surfaceContainerHighest = palette.surfaceHigh, surfaceContainerLow = palette.surface,
        outline = palette.muted, outlineVariant = palette.surfaceHigh,
        error = palette.danger,
    ) else lightColorScheme(
        primary = palette.accent, onPrimary = palette.onAccent,
        background = palette.background, onBackground = palette.onKey,
        surface = palette.surface, onSurface = palette.onKey,
        surfaceVariant = palette.surfaceHigh, onSurfaceVariant = palette.muted,
        surfaceContainer = palette.surface, surfaceContainerHigh = palette.surface,
        surfaceContainerHighest = palette.surfaceHigh, surfaceContainerLow = palette.surface,
        outline = palette.muted, outlineVariant = palette.surfaceHigh,
        error = palette.danger,
    )

    CompositionLocalProvider(LocalRemotePalette provides palette, LocalUiSettings provides settings) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

/** Cross-fades every colour when switching between light and dark, instead of snapping. */
@Composable
private fun RemotePalette.animated(): RemotePalette {
    @Composable
    fun Color.anim(label: String): Color = animateColorAsState(this, tween(350), label = label).value
    return copy(
        background = background.anim("bg"),
        surface = surface.anim("surface"),
        surfaceHigh = surfaceHigh.anim("surfaceHigh"),
        key = key.anim("key"),
        keyPressed = keyPressed.anim("keyPressed"),
        accent = accent.anim("accent"),
        onKey = onKey.anim("onKey"),
        muted = muted.anim("muted"),
        outline = outline.anim("outline"),
        danger = danger.anim("danger"),
        ok = ok.anim("ok"),
        triangle = triangle.anim("triangle"),
        circle = circle.anim("circle"),
        cross = cross.anim("cross"),
        square = square.anim("square"),
    )
}
