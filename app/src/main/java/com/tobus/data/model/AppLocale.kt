package com.tobus.data.model

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
 *
 * IMPORTANT: Intentionally does NOT hold Compose `MutableState` (`mutableStateOf`).
 * `AppLocale` is a lazily-initialized singleton accessed from both background threads (repositories,
 * widgets, notifications) and Compose `SubcomposeLayout` (`BoxWithConstraints`) during `onMeasure`.
 * Creating a Compose `StateObject` inside `<clinit>` while a nested/unapplied Compose snapshot is
 * active causes `IllegalStateException: Reading a state that was created after the snapshot was
 * taken or in a snapshot that has not yet been applied`.
 * Compose UI observes [overrideModeFlow] via `collectAsStateWithLifecycle()` instead.
 */
object AppLocale {
    @Volatile
    private var overrideIsItalian: Boolean? = null

    private val _overrideModeFlow = MutableStateFlow(DebugLocaleMode.AUTO)
    val overrideModeFlow: StateFlow<DebugLocaleMode> = _overrideModeFlow.asStateFlow()

    fun isItalian(): Boolean {
        val activeOverride = overrideIsItalian
        if (activeOverride != null) return activeOverride
        return isSystemItalian()
    }

    fun isSystemItalian(): Boolean =
        Locale.getDefault().language.equals("it", ignoreCase = true)

    fun currentLocale(): Locale = if (isItalian()) Locale.ITALIAN else Locale.ENGLISH

    fun getTestLocaleOverride(): Boolean? = overrideIsItalian

    fun setTestLocaleOverride(isItalian: Boolean?) {
        overrideIsItalian = isItalian
        _overrideModeFlow.value = when (isItalian) {
            true -> DebugLocaleMode.ITALIAN
            false -> DebugLocaleMode.ENGLISH
            null -> DebugLocaleMode.AUTO
        }
    }

    fun currentOverrideMode(): DebugLocaleMode = _overrideModeFlow.value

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
