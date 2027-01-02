package com.tobus.ui.stopcard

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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tobus.core.isTurinTramLine
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.detours.DetourAtStop
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.theme.visualStyle

/** One thing to tell who waits at a stop, and who says so. */
internal data class DetourStopMessage(val text: String, val proof: String, val isEstimate: Boolean)

/**
 * What to tell who waits at a stop touched by a drawn detour, one message for each case with its own proof under it: with a single
 * "estimated" at the bottom, what GTT had confirmed looked uncertain too (02/01/2027). Never more than is known: the road is worked out
 * from the vehicles, and that a bus stops at another line's stop only GTT can say.
 */
internal fun detourStopMessages(at: List<DetourAtStop>): List<DetourStopMessage> = DetourAtStop.Kind.entries.mapNotNull { kind ->
    val codes = at.filter { it.kind == kind }.map { it.lineCode }.distinct()
    if (codes.isEmpty()) return@mapNotNull null
    val names = codes.map(::lineDisplayName)
    val many = names.size > 1
    fun joined(and: String) = if (many) names.dropLast(1).joinToString(", ") + " $and " + names.last() else names.single()
    val it = if (many) "Le linee ${joined("e")}" else "La ${joined("e")}"
    val en = if (many) "Lines ${joined("and")}" else "Line ${joined("and")}"
    when (kind) {
        DetourAtStop.Kind.SKIPPED -> DetourStopMessage(
            text = tr(
                "$it per ora non ${if (many) "dovrebbero" else "dovrebbe"} fermare qui",
                "$en should not stop here for now",
            ),
            proof = when {
                codes.all(::isTurinTramLine) -> tr("Stima dal percorso dei tram", "Estimated from the route of the trams")
                codes.none(::isTurinTramLine) -> tr("Stima dal percorso dei bus", "Estimated from the route of the buses")
                else -> tr("Stima dal percorso dei mezzi", "Estimated from the route of the vehicles")
            },
            isEstimate = true,
        )
        DetourAtStop.Kind.SERVED_FOR_NOW -> DetourStopMessage(
            text = tr("$it per ora ${if (many) "fermano" else "ferma"} anche qui", "$en also ${if (many) "stop" else "stops"} here for now"),
            proof = tr("Confermato da GTT", "Confirmed by GTT"),
            isEstimate = false,
        )
        DetourAtStop.Kind.MAYBE_SERVED -> DetourStopMessage(
            text = tr(
                "$it ${if (many) "passano" else "passa"} di qui, ma non sappiamo se ${if (many) "fermano" else "ferma"}",
                "$en ${if (many) "pass" else "passes"} here, but we do not know if ${if (many) "they stop" else "it stops"}",
            ),
            proof = tr("GTT non lo conferma", "Not confirmed by GTT"),
            isEstimate = false,
        )
    }
}

/** On what is worked out and not yet proven by weeks of recordings. The only place: emptied here, it goes from everywhere. */
@Composable
internal fun BetaPill(modifier: Modifier = Modifier) {
    val ink = if (ToBusThemeTokens.isDarkSurface) Color(0xFF7DD3FC) else Color(0xFF075985)
    Text(
        text = "Beta",
        style = MaterialTheme.typography.labelSmall,
        color = ink,
        maxLines = 1,
        modifier = modifier
            .background(Color(0xFF38BDF8).copy(alpha = if (ToBusThemeTokens.isDarkSurface) 0.18f else 0.24f), CircleShape)
            .padding(horizontal = 7.dp, vertical = 1.dp)
            .testTag("beta_pill"),
    )
}

/** A tap opens GTT's own words in place, as [com.tobus.ui.servicealerts.TimetableServiceNotice] does. Without [notices] it is only read. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DetourStopNote(
    at: List<DetourAtStop>,
    notices: List<ServiceAlertInfo>,
    isShortWindow: Boolean,
    playHaptics: Boolean,
    modifier: Modifier = Modifier,
) {
    if (at.isEmpty()) return
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val style = remember(isDarkSurface) { ServiceAlertCategory.DISRUPTION.visualStyle(isDarkSurface = isDarkSurface) }
    val shape = RoundedCornerShape(if (isExpressive) 20.dp else 14.dp)
    val messages = remember(at) { detourStopMessages(at) }
    val canOpen = notices.isNotEmpty()
    var isOpen by rememberSaveable(at.first().noticeId) { mutableStateOf(false) }
    val turn by animateFloatAsState(
        targetValue = if (isOpen) 180f else 0f,
        animationSpec = if (isReducedMotion) snap() else spring(dampingRatio = 0.55f, stiffness = 420f),
        label = "detour_note_chevron",
    )
    val state = if (isOpen) tr("Avviso GTT aperto", "GTT notice expanded") else tr("Apri l'avviso GTT", "Open the GTT notice")
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (canOpen) {
                    Modifier.glassInteractive(
                        interactionSource = remember { MutableInteractionSource() },
                        hapticKind = if (!playHaptics) null else if (isOpen) LightHapticKind.TOGGLE_OFF else LightHapticKind.TOGGLE_ON,
                    ) { isOpen = !isOpen }
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .background(style.accent.copy(alpha = if (isDarkSurface) 0.16f else 0.10f))
            .then(if (isExpressive) Modifier else Modifier.border(0.95.dp, liquidGlassTintedRimBrush(style.accent), shape))
            .semantics(mergeDescendants = true) { if (canOpen) stateDescription = state }
            .testTag("detour_stop_note"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(style.icon, contentDescription = null, tint = style.softText, modifier = Modifier.size(18.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                messages.forEach { message ->
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(message.text, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(message.proof, style = MaterialTheme.typography.bodySmall, color = style.softText)
                            if (message.isEstimate) BetaPill(Modifier.align(Alignment.CenterVertically))
                        }
                    }
                }
            }
            if (canOpen) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = style.softText,
                    modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = turn },
                )
            }
        }
        AnimatedVisibility(
            visible = isOpen && canOpen,
            enter = if (isReducedMotion) EnterTransition.None else fadeIn() + expandVertically(spring(dampingRatio = 0.78f, stiffness = 420f)),
            exit = if (isReducedMotion) ExitTransition.None else fadeOut() + shrinkVertically(),
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = if (isShortWindow) 110.dp else 200.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 42.dp, end = 14.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                notices.forEach { notice ->
                    Text(
                        notice.headerText.trim(),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = TextPrimary,
                    )
                    if (notice.descriptionText.isNotBlank() && notice.descriptionText != notice.headerText) {
                        Text(notice.descriptionText.trim(), style = MaterialTheme.typography.bodySmall, color = TextBody)
                    }
                }
            }
        }
    }
}
