package com.maestro.app.data

import android.content.Context
import com.maestro.app.gesture.Gesture
import com.maestro.app.gesture.GestureConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The ways of turning pages without hands, each a pair of movements. */
enum class GestureStyle(val next: Gesture, val back: Gesture) {
    HEAD(Gesture.FLICK_RIGHT, Gesture.FLICK_LEFT),
    MOUTH(Gesture.MOUTH_RIGHT, Gesture.MOUTH_LEFT),
    WINK(Gesture.WINK_RIGHT, Gesture.WINK_LEFT),
    BLINK(Gesture.DOUBLE_BLINK, Gesture.LONG_BLINK)
}

enum class Paper { PARCHMENT, WHITE, DARK }

data class Settings(
    val gesturesOn: Boolean = true,
    val style: GestureStyle = GestureStyle.HEAD,
    val swapped: Boolean = false,
    val sensitivity: Float = 0.5f,
    val halfPages: Boolean = false,
    val trimMargins: Boolean = false,
    val paper: Paper = Paper.PARCHMENT
) {
    val gestures: GestureConfig
        get() = if (swapped) GestureConfig(style.back, style.next, sensitivity) else GestureConfig(style.next, style.back, sensitivity)
}

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read())

    val settings: StateFlow<Settings> = state.asStateFlow()

    fun update(change: (Settings) -> Settings) {
        val new = change(state.value)
        state.value = new
        prefs.edit()
            .putBoolean("gestures_on", new.gesturesOn)
            .putString("style", new.style.name)
            .putBoolean("swapped", new.swapped)
            .putFloat("sensitivity", new.sensitivity)
            .putBoolean("half_pages", new.halfPages)
            .putBoolean("trim_margins", new.trimMargins)
            .putString("paper", new.paper.name)
            .apply()
    }

    private fun read(): Settings {
        val usual = Settings()
        return Settings(
            gesturesOn = prefs.getBoolean("gestures_on", usual.gesturesOn),
            style = GestureStyle.entries.firstOrNull { it.name == prefs.getString("style", null) } ?: usual.style,
            swapped = prefs.getBoolean("swapped", usual.swapped),
            sensitivity = prefs.getFloat("sensitivity", usual.sensitivity),
            halfPages = prefs.getBoolean("half_pages", usual.halfPages),
            trimMargins = prefs.getBoolean("trim_margins", usual.trimMargins),
            paper = Paper.entries.firstOrNull { it.name == prefs.getString("paper", null) } ?: usual.paper
        )
    }
}
