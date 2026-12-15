package com.psremote.data

import android.content.Context
import com.psremote.core.RemoteButton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

enum class HapticLevel(val label: String) { OFF("Off"), LIGHT("Light"), STRONG("Strong") }

enum class VolumeKeyAction(val label: String, val description: String) {
    OFF("Off", "Volume buttons change the phone's volume"),
    SKIP("Skip back / forward", "Volume down rewinds, volume up fast-forwards"),
    UP_DOWN("Move up / down", "Volume up and down move through PS5 menus"),
}

/** Everything the user can change in Settings. */
data class UiSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val haptics: HapticLevel = HapticLevel.LIGHT,
    val volumeKeys: VolumeKeyAction = VolumeKeyAction.SKIP,
    val leftHanded: Boolean = false,
    val largeButtons: Boolean = false,
    /** The six keys under the TV remote's d-pad, top row then bottom row. */
    val tvKeys: List<RemoteButton> = DEFAULT_TV_KEYS,
    val showNowPlaying: Boolean = true,
) {
    companion object {
        val DEFAULT_TV_KEYS = listOf(
            RemoteButton.CIRCLE, RemoteButton.PS, RemoteButton.OPTIONS,
            RemoteButton.REWIND, RemoteButton.PLAY_PAUSE, RemoteButton.FAST_FORWARD,
        )
    }
}

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<UiSettings> = _settings.asStateFlow()
    val value: UiSettings get() = _settings.value

    fun update(change: (UiSettings) -> UiSettings) {
        val next = change(_settings.value)
        if (next == _settings.value) return
        _settings.value = next
        prefs.edit()
            .putString("theme", next.themeMode.name)
            .putString("haptics", next.haptics.name)
            .putString("volume_keys", next.volumeKeys.name)
            .putBoolean("left_handed", next.leftHanded)
            .putBoolean("large_buttons", next.largeButtons)
            .putString("tv_keys", next.tvKeys.joinToString(",") { it.name })
            .putBoolean("now_playing", next.showNowPlaying)
            .apply()
    }

    private fun load(): UiSettings {
        val d = UiSettings()
        val keys = prefs.getString("tv_keys", null)
            ?.split(',')
            ?.mapNotNull { name -> RemoteButton.entries.firstOrNull { it.name == name } }
            ?.takeIf { it.size == d.tvKeys.size }
        return UiSettings(
            themeMode = enumOr(prefs.getString("theme", null), d.themeMode),
            haptics = enumOr(prefs.getString("haptics", null), d.haptics),
            volumeKeys = enumOr(prefs.getString("volume_keys", null), d.volumeKeys),
            leftHanded = prefs.getBoolean("left_handed", d.leftHanded),
            largeButtons = prefs.getBoolean("large_buttons", d.largeButtons),
            tvKeys = keys ?: d.tvKeys,
            showNowPlaying = prefs.getBoolean("now_playing", d.showNowPlaying),
        )
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: default
}
