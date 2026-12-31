package com.tobus.launcher

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.tobus.MainActivity
import com.tobus.R
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.isTurinTramLine
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.widget.BusMapWidgetProvider
import com.tobus.widget.StopArrivalsWidgetProvider

enum class AppShortcutKind {
    STOP,
    LINE,
}

data class AppShortcutSpec(
    val id: String,
    val kind: AppShortcutKind,
    val targetValue: String,
    val shortLabel: String,
    val longLabel: String,
    val isTram: Boolean = false,
)

/**
 * Publishes dynamic Android launcher App Shortcuts (long-press on the ToBus icon)
 * synchronized with the user's favorite stops and favorite lines.
 */
object AppShortcutsManager {
    const val MAX_DYNAMIC_SHORTCUTS = 4
    private const val MAX_SHORT_LABEL_LEN = 18

    /**
     * Pure deterministic selection of up to [maxCount] launcher shortcuts.
     * When both favorite stops and favorite lines exist, gives up to 2 slots to favorite stops
     * (expanding if there are fewer than 2 lines) and fills the remaining slots with favorite lines
     * so commuters always get balanced one-tap access to both stops and live lines.
     */
    fun buildShortcutSpecs(
        favoriteStops: List<FavoriteStop>,
        favoriteLines: List<String>,
        maxCount: Int = MAX_DYNAMIC_SHORTCUTS,
    ): List<AppShortcutSpec> {
        val cap = maxCount.coerceIn(0, MAX_DYNAMIC_SHORTCUTS)
        if (cap == 0) return emptyList()

        val cleanStops = favoriteStops
            .filter { it.stopId.isNotBlank() }
            .distinctBy { it.stopId.trim().lowercase() }

        val cleanLines = favoriteLines
            .map { it.trim().uppercase() }
            .filter { it.isNotEmpty() }
            .distinct()

        if (cleanStops.isEmpty() && cleanLines.isEmpty()) return emptyList()

        val stopQuota = when {
            cleanStops.isEmpty() -> 0
            cleanLines.isEmpty() -> minOf(cleanStops.size, cap)
            else -> minOf(cleanStops.size, maxOf(2, cap - cleanLines.size))
        }
        val pickedStops = cleanStops.take(stopQuota)
        val pickedLines = cleanLines.take((cap - pickedStops.size).coerceAtLeast(0))

        val specs = ArrayList<AppShortcutSpec>(pickedStops.size + pickedLines.size)

        pickedStops.forEach { stop ->
            val cleanName = shortTurinPlaceName(stop.name).trim()
                .ifBlank { "#${stop.stopCode.ifBlank { stop.stopId }}" }
            val shortLabel = ellipsizeLabel(cleanName, MAX_SHORT_LABEL_LEN)
            val codeSuffix = stop.stopCode.trim()
                .takeIf { it.isNotEmpty() && !cleanName.contains("#$it") }
                ?.let { " (#$it)" }
                .orEmpty()
            val longLabel = "$cleanName$codeSuffix"
            specs += AppShortcutSpec(
                id = "stop_${sanitizeShortcutId(stop.stopId)}",
                kind = AppShortcutKind.STOP,
                targetValue = stop.stopId.trim(),
                shortLabel = shortLabel,
                longLabel = longLabel,
            )
        }

        pickedLines.forEach { lineCode ->
            val isTram = isTurinTramLine(lineCode)
            val lineLabel = if (isTram) {
                tr("Tram ${lineDisplayName(lineCode)}", "Tram ${lineDisplayName(lineCode)}")
            } else {
                tr("Linea ${lineDisplayName(lineCode)}", "Line ${lineDisplayName(lineCode)}")
            }
            specs += AppShortcutSpec(
                id = "line_${sanitizeShortcutId(lineCode)}",
                kind = AppShortcutKind.LINE,
                targetValue = lineCode,
                shortLabel = lineLabel,
                longLabel = lineLabel,
                isTram = isTram,
            )
        }

        return specs
    }

    fun syncDynamicShortcuts(
        context: Context,
        favoriteStops: List<FavoriteStop>,
        favoriteLines: List<String>,
    ) {
        runCatching {
            val appContext = context.applicationContext
            val systemMax = runCatching {
                ShortcutManagerCompat.getMaxShortcutCountPerActivity(appContext)
            }.getOrDefault(MAX_DYNAMIC_SHORTCUTS)
            val effectiveMax = minOf(
                MAX_DYNAMIC_SHORTCUTS,
                if (systemMax > 0) systemMax else MAX_DYNAMIC_SHORTCUTS,
            )
            val specs = buildShortcutSpecs(
                favoriteStops = favoriteStops,
                favoriteLines = favoriteLines,
                maxCount = effectiveMax,
            )
            if (specs.isEmpty()) {
                ShortcutManagerCompat.removeAllDynamicShortcuts(appContext)
                return
            }

            val shortcuts = specs.mapIndexed { rank, spec ->
                val intent = Intent(appContext, MainActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    when (spec.kind) {
                        AppShortcutKind.STOP -> putExtra(
                            StopArrivalsWidgetProvider.EXTRA_OPEN_STOP_ID,
                            spec.targetValue,
                        )
                        AppShortcutKind.LINE -> putExtra(
                            BusMapWidgetProvider.EXTRA_OPEN_WIDGET_LINE,
                            spec.targetValue,
                        )
                    }
                }
                val iconRes = when (spec.kind) {
                    AppShortcutKind.STOP -> R.drawable.ic_shortcut_stop
                    AppShortcutKind.LINE -> if (spec.isTram) R.drawable.ic_shortcut_tram else R.drawable.ic_shortcut_bus
                }
                ShortcutInfoCompat.Builder(appContext, spec.id)
                    .setShortLabel(spec.shortLabel)
                    .setLongLabel(spec.longLabel)
                    .setIcon(IconCompat.createWithResource(appContext, iconRes))
                    .setRank(rank)
                    .setIntent(intent)
                    .build()
            }

            ShortcutManagerCompat.setDynamicShortcuts(appContext, shortcuts)
        }
    }

    private fun ellipsizeLabel(text: String, maxLen: Int): String {
        if (text.length <= maxLen) return text
        return text.take((maxLen - 1).coerceAtLeast(1)).trimEnd() + "…"
    }

    private fun sanitizeShortcutId(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[^A-Za-z0-9._-]"), "_")
        return cleaned.ifBlank { "item" }.take(40)
    }
}
