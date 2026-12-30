package com.tobus.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.tobus.ui.viewmodel.ToBusUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val LINE_SWIPE_SETTLE_MS = 300L

/**
 * Swiping quickly through the favourite lines, only the first and the one where the finger stops are really opened. Every line
 * opened flies the map, asks for its route and draws a new row of glass vehicles: thirty swipes in nine seconds were 23 flights
 * and 128 new pieces of glass, and on a Pixel 6 (30/12/2026) the graphics memory could not grow any more and Android closed the
 * app (VK_ERROR_DEVICE_LOST, MEM_GROWTH_FAILED). The pill shows [passing] at once, so it still follows every swipe.
 */
internal class PassingLines(private val scope: CoroutineScope, private val open: (String) -> Unit) {
    /** The line under the finger, not opened yet. */
    var passing by mutableStateOf<String?>(null)
        private set
    private var lastOpened: String? = null
    private var isBusy = false
    private var settling: Job? = null

    /** A finger is moving: people swipe about as often as [LINE_SWIPE_SETTLE_MS], so the wait starts when it is lifted. */
    fun hold() {
        settling?.cancel()
    }

    /** The finger left without changing line. */
    fun release() {
        if (isBusy) settle()
    }

    fun swipeTo(line: String) {
        if (isBusy) passing = line.takeIf { it != lastOpened } else openNow(line)
        settle()
    }

    /** Opens the line shown by the pill, if it is still waiting: something else is about to use it. */
    fun flush() {
        val line = passing ?: return
        passing = null
        openNow(line)
    }

    /** A line chosen elsewhere (the list, a stop) wins over one that was only passing. */
    fun onSelected(line: String) {
        if (line != lastOpened) passing = null
        lastOpened = line
    }

    private fun openNow(line: String) {
        lastOpened = line
        open(line)
    }

    private fun settle() {
        settling?.cancel()
        isBusy = true
        settling = scope.launch {
            delay(LINE_SWIPE_SETTLE_MS)
            flush()
            delay(LINE_SWIPE_SETTLE_MS)
            isBusy = false
        }
    }
}

@Composable
internal fun rememberPassingLines(selectedLine: String, enabled: Boolean, onSelectLine: (String) -> Unit): PassingLines {
    val scope = rememberCoroutineScope()
    val latestOnSelectLine by rememberUpdatedState(onSelectLine)
    val lines = remember(scope) { PassingLines(scope) { latestOnSelectLine(it) } }
    LaunchedEffect(lines, selectedLine) { lines.onSelected(selectedLine) }
    // Leaving the map in that moment must not lose the line the pill was already showing
    DisposableEffect(lines, enabled) { onDispose { lines.flush() } }
    return lines
}

/** What the pill shows while [line] is only passing: its number, never the vehicles of the line before. */
internal fun ToBusUiState.withPassingLine(line: String?): ToBusUiState =
    if (line == null) this else copy(settings = settings.copy(selectedLine = line), lineVehicles = emptyList())
