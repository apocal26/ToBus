package com.tobus.ui.update

import com.tobus.data.preferences.dismissNotice
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tobus.R
import com.tobus.core.tr
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.remote.AppNotice
import com.tobus.data.remote.SourceSwitch
import com.tobus.ui.glass.AccentIconBadge
import com.tobus.ui.glass.GlassCard
import com.tobus.ui.glass.GlassModalDialog
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LocalGlassModalDismiss
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.ToBusThemeTokens

// Bold first: "**" would otherwise be read as two italics. An asterisk next to a space ("2 * 3") is only an asterisk
private val EMPHASIS = Regex("""\*\*(?!\s)(.+?)(?<!\s)\*\*|\*(?![\s*])(.+?)(?<!\s)\*""")
private const val BULLET = "- "

// The text of Liquid Glass is in Outfit, whose file holds the regular weight only: its declared Bold looks regular. Known as regular,
// Android thickens it itself. Material Expressive writes in the font of the phone, which has a real bold
private val OUTFIT_FOR_BOLD = FontFamily(Font(R.font.outfit, FontWeight.Normal))

/**
 * One line of a notice: bold, italic and a leading "- ", nothing else. Addresses, `[links](…)` and tags stay as they are written and
 * cannot be touched: the text comes from the network, so it must never lead anywhere. Do not replace it with [MarkdownText], which
 * opens links.
 */
internal fun noticeLine(
    line: String,
    bulletColor: Color = Color.Unspecified,
    boldFamily: FontFamily? = null,
): AnnotatedString = buildAnnotatedString {
    fun appendEmphasised(text: String) {
        var end = 0
        for (match in EMPHASIS.findAll(text)) {
            append(text.substring(end, match.range.first))
            val bold = match.groups[1]?.value
            if (bold != null) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontFamily = boldFamily)) { append(bold) }
            } else {
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(match.groupValues[2]) }
            }
            end = match.range.last + 1
        }
        append(text.substring(end))
    }
    if (line.startsWith(BULLET)) {
        withStyle(ParagraphStyle(textIndent = TextIndent(firstLine = 0.sp, restLine = 7.6.sp))) {
            if (bulletColor.isSpecified) withStyle(SpanStyle(color = bulletColor)) { append("•") } else append("•")
            append(" ")
            appendEmphasised(line.removePrefix(BULLET).trimStart())
        }
    } else {
        appendEmphasised(line)
    }
}

@Composable
private fun NoticeBody(lines: List<String>) {
    val boldFamily = if (ToBusThemeTokens.isExpressive) null else OUTFIT_FOR_BOLD
    val accent = ToBusThemeTokens.secondaryAccent
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        lines.forEach { line ->
            if (line.isEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
            } else {
                Text(text = remember(line, accent, boldFamily) { noticeLine(line, accent, boldFamily) }, style = MaterialTheme.typography.bodyMedium, color = TextBody)
            }
        }
    }
}

/** The bus rocks once on its springs as it stops, to call the eye without a sound. Still with reduced motion. */
@Composable
private fun NoticeIcon(size: Dp, iconSize: Dp, rocks: Boolean) {
    val isStill = LocalToBusReducedMotion.current || !rocks
    val tilt = remember { Animatable(if (isStill) 0f else -16f) }
    LaunchedEffect(isStill) {
        if (isStill) tilt.snapTo(0f) else tilt.animateTo(0f, spring(dampingRatio = 0.22f, stiffness = 170f))
    }
    Box(
        modifier = Modifier.graphicsLayer {
            transformOrigin = TransformOrigin(0.5f, 1f)
            rotationZ = tilt.value
        },
    ) {
        AccentIconBadge(ToBusIcons.DirectionsBus, ToBusThemeTokens.secondaryAccent, size = size, iconSize = iconSize)
    }
}

/** Fades the last lines while there is more to read below: cut in half they look like a mistake. */
private fun Modifier.fadeWhileMoreBelow(scroll: ScrollState): Modifier = this
    .graphicsLayer { compositingStrategy = if (scroll.canScrollForward) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
    .drawWithContent {
        drawContent()
        if (scroll.canScrollForward) {
            val top = size.height - 32.dp.toPx()
            drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = top), blendMode = BlendMode.DstIn)
        }
    }

/** Says who is speaking: these words must never pass for a notice of GTT or of the phone. */
@Composable
private fun NoticeBadge(text: String) {
    val accent = ToBusThemeTokens.secondaryAccent
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = accent,
        modifier = Modifier
            .background(accent.copy(alpha = 0.16f), RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

/**
 * The notice in force, shown once at the opening of the app. "Got it" and the back key both mean it was read: it does not come back,
 * but stays among the alerts until it expires.
 */
@Composable
internal fun AppNoticeHost(canShow: Boolean, nowMillis: Long) {
    val context = LocalContext.current
    val preferences = remember(context) { ToBusPreferences.getInstance(context) }
    val notice by SourceSwitch.notice.collectAsStateWithLifecycle()
    val dismissedIds by preferences.dismissedNoticeIds.collectAsStateWithLifecycle()
    val shown = notice?.takeIf { canShow && it.id !in dismissedIds && it.isCurrent(nowMillis) } ?: return
    AppNoticeDialog(notice = shown, onDismiss = { preferences.dismissNotice(shown.id) })
}

@Composable
internal fun AppNoticeDialog(notice: AppNotice, onDismiss: () -> Unit) {
    val accent = ToBusThemeTokens.secondaryAccent
    val isExpressive = ToBusThemeTokens.isExpressive
    val text = notice.text
    GlassModalDialog(
        onDismissRequest = onDismiss,
        accentTint = accent,
        maxWidth = 460.dp,
        // A finger already on its way to the map would close it unread
        dismissOnClickOutside = false,
        modifier = Modifier.testTag("app_notice_dialog"),
    ) {
        val dismiss = LocalGlassModalDismiss.current ?: onDismiss
        val scroll = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .fadeWhileMoreBelow(scroll)
                .verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NoticeIcon(size = 48.dp, iconSize = 25.dp, rocks = true)
                NoticeBadge(tr("Avviso ToBus", "ToBus notice"))
            }
            Text(
                text = text.title,
                style = MaterialTheme.typography.titleLarge,
                color = TextHero,
                modifier = Modifier.semantics { heading() },
            )
            NoticeBody(text.lines)
        }
        Spacer(modifier = Modifier.height(18.dp))
        val interaction = remember { MutableInteractionSource() }
        val shape = RoundedCornerShape(999.dp)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .clickable(
                    interactionSource = interaction,
                    indication = if (isExpressive) LocalIndication.current else null,
                    role = Role.Button,
                    onClick = dismiss,
                )
                .testTag("app_notice_ok"),
            shape = shape,
            color = if (isExpressive) MaterialTheme.colorScheme.primary else accent,
            border = if (isExpressive) null else BorderStroke(1.dp, LiquidGlassBrushes.HighContrastCircleRimBrush),
        ) {
            Box(
                modifier = Modifier
                    .then(
                        if (isExpressive) {
                            Modifier
                        } else {
                            Modifier
                                .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                                .liquidGlassSpecularPress(interaction, tint = Color.White, pressAlpha = 0.24f)
                        },
                    )
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = tr("Ho capito", "Got it"),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isExpressive) MaterialTheme.colorScheme.onPrimary else ToBusThemeTokens.onSecondaryAccent,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** The same notice above the GTT alerts, for whoever closed the window without reading it. */
@Composable
internal fun AppNoticeCard(notice: AppNotice, modifier: Modifier = Modifier) {
    val text = notice.text
    val accent = ToBusThemeTokens.secondaryAccent
    val cardModifier = modifier.fillMaxWidth().testTag("app_notice_card")
    NoticeSurface(accent, cardModifier) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NoticeIcon(size = 34.dp, iconSize = 18.dp, rocks = false)
                NoticeBadge("ToBus")
            }
            Text(
                text = text.title,
                style = MaterialTheme.typography.titleMedium,
                color = TextHero,
                modifier = Modifier.semantics { heading() },
            )
            NoticeBody(text.lines)
        }
    }
}

@Composable
private fun NoticeSurface(accent: Color, modifier: Modifier, content: @Composable () -> Unit) {
    if (ToBusThemeTokens.isExpressive) {
        Box(modifier = modifier.background(accent.copy(alpha = 0.14f), RoundedCornerShape(24.dp))) { content() }
    } else {
        GlassCard(modifier = modifier, borderColor = accent.copy(alpha = 0.5f)) { content() }
    }
}
