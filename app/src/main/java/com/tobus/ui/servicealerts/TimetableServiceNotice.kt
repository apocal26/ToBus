package com.tobus.ui.servicealerts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.servicealerts.ServiceAlertOrganizer
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.theme.visualStyle
import java.util.Calendar
import java.util.TimeZone

/**
 * Suspensions and detours of [line] in force in what is left of the day [dayOffset] days from now, worst first.
 *
 * The timetable cannot tell them: on 25/12/2026 the GTFS still had 51 of the 58 evening runs that GTT's notices call
 * suspended on 31 December. The times are left as published, the reader is told.
 *
 * [older] are the detours open for more than two weeks ([ServiceAlertInfo.isLongRunning]): real ones like that of line 68
 * since 16/09/2026, but also some GTT forgot to close. They come last and only the timetable passes them.
 *
 * "Fermata n. 1276 sospesa" also names its lines, but matters only at that stop: it is told where [stopNumber] is 1276.
 */
internal fun timetableNotices(
    alerts: List<ServiceAlertInfo>,
    line: String,
    dayOffset: Int,
    nowMillis: Long,
    older: List<ServiceAlertInfo> = emptyList(),
    stopNumber: String? = null,
): List<ServiceAlertInfo> {
    val nowSec = nowMillis / 1000L
    fun midnight(days: Int): Long = Calendar.getInstance(TimeZone.getTimeZone("Europe/Rome")).apply {
        timeInMillis = nowMillis
        add(Calendar.DAY_OF_YEAR, days)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis / 1000L

    val from = maxOf(nowSec, midnight(dayOffset))
    val to = midnight(dayOffset + 1)
    fun List<ServiceAlertInfo>.ofTheDay() = filter { alert ->
        ServiceAlertOrganizer.matchesLine(alert, line) &&
            (!alert.isAboutSingleStops || (stopNumber != null && alert.isAboutStop(stopNumber))) &&
            alert.classifyCategory().let { it == ServiceAlertCategory.CRITICAL || it == ServiceAlertCategory.DISRUPTION } &&
            (
                alert.activePeriods.isEmpty() || alert.activePeriods.any { p ->
                    (p.startEpochSeconds ?: 0L) < to && (p.endEpochSeconds?.takeIf { it > 0L } ?: Long.MAX_VALUE) >= from
                }
                )
    }
    return ServiceAlertOrganizer.cleanAndDeduplicate(alerts.ofTheDay(), nowEpochSeconds = nowSec)
        .sortedByDescending { it.classifyCategory().priority } + older.ofTheDay()
}

/**
 * What GTT says today about the stop itself: suspended, or moved some metres away. It is only told, never used to hide
 * arrivals: on 25/12/2026 GTT's own board was empty at 3244 and 2823, but at 2686 and 3538 it still listed the buses.
 */
internal fun stopNotices(
    alerts: List<ServiceAlertInfo>,
    older: List<ServiceAlertInfo>,
    stopNumber: String,
    nowMillis: Long,
): List<ServiceAlertInfo> = (alerts + older)
    .filter { it.isAboutStop(stopNumber) && it.isActiveNow(nowMillis / 1000L) }
    .distinctBy { it.id }

/**
 * Small warning beside a line of the stop card: its arrivals, above all the estimated ones, come from times that ignore
 * suspensions and detours. A tap opens the timetable, where [TimetableServiceNotice] says what is going on.
 */
@Composable
internal fun LineNoticeMark(notice: ServiceAlertInfo, lineCode: String, playHaptics: Boolean, onClick: () -> Unit) {
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val category = notice.classifyCategory()
    val style = remember(category, isDarkSurface) { category.visualStyle(isDarkSurface = isDarkSurface) }
    val description = tr(
        "${category.label} sulla linea ${lineDisplayName(lineCode)}: apri orari e avviso",
        "${category.label} on line ${lineDisplayName(lineCode)}: open timetable and notice",
    )
    Box(
        modifier = Modifier
            .size(width = 36.dp, height = 48.dp)
            .glassInteractive(
                interactionSource = remember(lineCode) { MutableInteractionSource() },
                hapticKind = if (playHaptics) LightHapticKind.SELECT_BUS else null,
                onClick = onClick,
            )
            .semantics { contentDescription = description }
            .testTag("line_notice_mark_$lineCode"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(style.icon, contentDescription = null, tint = style.softText, modifier = Modifier.size(18.dp))
    }
}

/**
 * One quiet row above the times with the title of the worst notice; a tap opens GTT's text in place.
 * [showsFirstWords] adds the start of that text: at a stop it says where the bus calls instead, or on which days.
 */
@Composable
internal fun TimetableServiceNotice(
    notices: List<ServiceAlertInfo>,
    nowSec: Long,
    isShortWindow: Boolean,
    modifier: Modifier = Modifier,
    showsFirstWords: Boolean = false,
) {
    val worst = notices.firstOrNull() ?: return
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val isReducedMotion = LocalToBusReducedMotion.current
    val category = worst.classifyCategory()
    val style = remember(category, isDarkSurface) { category.visualStyle(isDarkSurface = isDarkSurface) }
    // Same wording and caution as the "older notices" of the alerts sheet: never shown as a fresh alert
    val isOld = remember(worst, nowSec) { worst.isLongRunning(nowSec) }
    val accent = if (isOld) TextSubtitle else style.accent
    val ink = if (isOld) TextSubtitle else style.softText
    val rim = remember(accent) { liquidGlassTintedRimBrush(accent) }
    val shape = RoundedCornerShape(if (isExpressive) 20.dp else 14.dp)
    val interaction = remember { MutableInteractionSource() }
    var isOpen by rememberSaveable(worst.id) { mutableStateOf(false) }
    val turn by animateFloatAsState(
        targetValue = if (isOpen) 180f else 0f,
        animationSpec = if (isReducedMotion) snap() else spring(dampingRatio = 0.55f, stiffness = 420f),
        label = "timetable_notice_chevron",
    )
    val state = if (isOpen) tr("Aperto", "Expanded") else tr("Chiuso", "Collapsed")

    Column(
        modifier = modifier
            .fillMaxWidth()
            .glassInteractive(
                interactionSource = interaction,
                hapticKind = if (isOpen) LightHapticKind.TOGGLE_OFF else LightHapticKind.TOGGLE_ON,
            ) { isOpen = !isOpen }
            .clip(shape)
            .background(accent.copy(alpha = if (isDarkSurface) 0.16f else 0.10f))
            .then(if (isExpressive) Modifier else Modifier.border(0.95.dp, rim, shape))
            .semantics(mergeDescendants = true) { stateDescription = state }
            .testTag("timetable_service_notice"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (isShortWindow) 40.dp else 48.dp)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // "Detour" would be wrong for a suspended stop, and its title says it all
            Icon(style.icon, contentDescription = category.label.takeUnless { worst.isAboutSingleStops }, tint = ink, modifier = Modifier.size(18.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = worst.headerText.trim(),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = TextPrimary,
                    // One line more only with large text: at the usual size it would push the arrivals down for nothing
                    maxLines = if (isOpen) Int.MAX_VALUE else (if (isShortWindow) 1 else 2) + (if (LocalDensity.current.fontScale >= 1.25f) 1 else 0),
                    overflow = TextOverflow.Ellipsis,
                )
                if (showsFirstWords && !isOpen && worst.descriptionText.isNotBlank()) {
                    Text(
                        text = remember(worst) { worst.descriptionText.trim().replace(Regex("\\s+"), " ") },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextBody,
                        maxLines = if (isShortWindow) 1 else 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                OldNoticeLabel(worst, nowSec)
            }
            if (notices.size > 1 && !isOpen) {
                Text("+${notices.size - 1}", style = MaterialTheme.typography.labelMedium, color = ink)
            }
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = ink,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = turn },
            )
        }
        AnimatedVisibility(
            visible = isOpen,
            enter = if (isReducedMotion) EnterTransition.None else fadeIn() + expandVertically(spring(dampingRatio = 0.78f, stiffness = 420f)),
            exit = if (isReducedMotion) ExitTransition.None else fadeOut() + shrinkVertically(),
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = if (isShortWindow) 110.dp else 220.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 42.dp, end = 14.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                notices.forEachIndexed { index, notice ->
                    if (index > 0) {
                        Text(
                            text = notice.headerText.trim(),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = TextPrimary,
                        )
                        OldNoticeLabel(notice, nowSec)
                    }
                    if (notice.descriptionText.isNotBlank() && notice.descriptionText != notice.headerText) {
                        Text(notice.descriptionText.trim(), style = MaterialTheme.typography.bodySmall, color = TextBody)
                    }
                }
            }
        }
    }
}

@Composable
private fun OldNoticeLabel(notice: ServiceAlertInfo, nowSec: Long) {
    if (!remember(notice, nowSec) { notice.isLongRunning(nowSec) }) return
    val doubt = tr("potrebbe non valere più", "may no longer apply")
    Text(
        text = listOfNotNull(notice.activeSinceLabel(nowSec), doubt).joinToString(" · "),
        style = MaterialTheme.typography.labelSmall,
        color = TextSubtitle,
    )
}
