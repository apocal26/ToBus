package com.example.data.model

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

enum class DebugLocaleMode(val id: String, val shortLabel: String) {
    AUTO("auto", "Auto"),
    ITALIAN("it", "Italiano"),
    ENGLISH("en", "English"),
}

/**
 * Central locale detector for ToBus:
 * - Uses Italian when the device system language is Italian (`it`, `it-IT`, `it-CH`, etc.).
 * - Automatically falls back to English for every other system language.
 * - Supports an instant reactive debug override (`Auto` / `Italiano` / `English`) from the Debug Menu.
 */
object AppLocale {
    @Volatile
    private var overrideIsItalian: Boolean? = null

    private var composeOverrideState by mutableStateOf<Boolean?>(null)

    fun isItalian(): Boolean {
        // Read Compose state so any Composable calling tr() or isItalian() recomposes immediately on toggle
        val stateOverride = composeOverrideState
        val activeOverride = stateOverride ?: overrideIsItalian
        if (activeOverride != null) return activeOverride
        return isSystemItalian()
    }

    fun isSystemItalian(): Boolean =
        Locale.getDefault().language.equals("it", ignoreCase = true)

    fun currentLocale(): Locale = if (isItalian()) Locale.ITALIAN else Locale.ENGLISH

    fun getTestLocaleOverride(): Boolean? = composeOverrideState ?: overrideIsItalian

    fun setTestLocaleOverride(isItalian: Boolean?) {
        overrideIsItalian = isItalian
        composeOverrideState = isItalian
    }

    fun currentOverrideMode(): DebugLocaleMode = when (getTestLocaleOverride()) {
        true -> DebugLocaleMode.ITALIAN
        false -> DebugLocaleMode.ENGLISH
        null -> DebugLocaleMode.AUTO
    }

    fun setOverrideMode(mode: DebugLocaleMode) {
        when (mode) {
            DebugLocaleMode.AUTO -> setTestLocaleOverride(null)
            DebugLocaleMode.ITALIAN -> setTestLocaleOverride(true)
            DebugLocaleMode.ENGLISH -> setTestLocaleOverride(false)
        }
    }
}

/**
 * Selects [it] when the active app language is Italian, or [en] when English.
 */
fun tr(it: String, en: String): String = if (AppLocale.isItalian()) it else en
