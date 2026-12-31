// Front identity face, back commuter stats face, and barcode strip for the secret Turin pass card.
package com.tobus.ui.onboarding

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.BuildConfig
import com.tobus.core.tr
import com.tobus.ui.icons.ToBusIcons

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SecretPassFrontFace(
    colors: SecretPassPalette,
    topLines: List<String>,
    memberSinceLabel: String,
    perforationFraction: Float,
    bellRecoilProvider: () -> Float,
    isReducedMotion: Boolean,
    parallaxXProvider: () -> Float,
    parallaxYProvider: () -> Float,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                if (!isReducedMotion) {
                    translationX = parallaxXProvider()
                    translationY = parallaxYProvider()
                }
            },
    ) {
        // Upper body — generous breathing room above the dashed perforation line
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(perforationFraction)
                .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Header: Turin Tram emblem + clean TOBUS TORINO wordmark + version
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .graphicsLayer {
                                val s = bellRecoilProvider()
                                scaleX = s
                                scaleY = s
                            }
                            .background(colors.badgeBg, RoundedCornerShape(13.dp))
                            .border(1.dp, colors.badgeBorder, RoundedCornerShape(13.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = ToBusIcons.Tram,
                            contentDescription = tr("Campanella tram", "Tram bell"),
                            tint = colors.accent,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "TOBUS",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.6.sp,
                                fontSize = 17.sp,
                            ),
                            color = colors.textPrimary,
                        )
                        Text(
                            text = "TORINO",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 2.0.sp,
                                fontSize = 9.5.sp,
                            ),
                            color = colors.accent.copy(alpha = 0.88f),
                        )
                    }
                }

                Text(
                    text = "v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                        fontSize = 10.sp,
                        letterSpacing = 0.6.sp,
                    ),
                    color = colors.textMuted,
                    maxLines = 1,
                )
            }

            // Balanced lower-mid row: Top lines on the left + member-since stamp on the right
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = tr("TOP LINEE", "TOP LINES"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp,
                        ),
                        color = colors.textMuted,
                    )
                    if (topLines.isEmpty()) {
                        Text(
                            text = tr("Rete urbana", "Urban network"),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                            maxLines = 1,
                        ) {
                            topLines.take(3).forEachIndexed { idx, code ->
                                val isLead = idx == 0
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier
                                        .background(
                                            color = if (isLead) colors.badgeBg else colors.chipNeutralBg,
                                            shape = RoundedCornerShape(9.dp),
                                        )
                                        .border(
                                            width = 1.dp,
                                            color = if (isLead) colors.badgeBorder else colors.chipNeutralBorder,
                                            shape = RoundedCornerShape(9.dp),
                                        )
                                        .padding(horizontal = 9.dp, vertical = 5.dp),
                                ) {
                                    if (isLead) {
                                        Icon(
                                            imageVector = ToBusIcons.vehicleForLine(code),
                                            contentDescription = null,
                                            tint = colors.accent,
                                            modifier = Modifier.size(13.dp),
                                        )
                                    }
                                    Text(
                                        text = code,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (isLead) FontWeight.ExtraBold else FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                        ),
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = tr("DAL", "SINCE"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp,
                        ),
                        color = colors.textMuted,
                    )
                    Text(
                        text = memberSinceLabel.uppercase(),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            letterSpacing = 0.5.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = colors.textSecondary,
                        maxLines = 1,
                    )
                }
            }
        }

        // Lower stub — centered cleanly below the perforation line
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f - perforationFraction)
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SecretCardBarcodeStrip(
                color = colors.textPrimary.copy(alpha = 0.34f),
                modifier = Modifier
                    .width(116.dp)
                    .height(16.dp),
            )
            Text(
                text = "45.07°N · 7.69°E",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.5.sp,
                    letterSpacing = 0.7.sp,
                ),
                color = colors.textMuted,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun SecretPassBackFace(
    colors: SecretPassPalette,
    topLines: List<String>,
    topStopName: String?,
    daysUsed: Int,
    historicTramLabels: List<String>,
    perforationFraction: Float,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        // Upper body: sleek dark magnetic strip + engraved 3-column commuter stats
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(perforationFraction)
                .padding(top = 14.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Subtle dark magnetic band framed by razor-thin specular lines
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.75.dp)
                        .background(colors.magStripeEdge),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                        .background(colors.magStripeBg),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.75.dp)
                        .background(colors.magStripeEdge),
                )
            }

            // Engraved 3-stat strip directly on the back of the card
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 1. Top 3 lines
                Column(
                    modifier = Modifier
                        .weight(1.18f)
                        .padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = if (topStopName != null) tr("LA TUA FERMATA", "YOUR STOP") else tr("TOP 3 LINEE", "TOP 3 LINES"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.7.sp,
                        ),
                        color = colors.textMuted,
                        maxLines = 1,
                    )
                    // The lines are already on the front: they come back here only until a stop has been opened
                    if (topStopName != null) {
                        Text(
                            text = topStopName,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, lineHeight = 18.sp),
                            color = colors.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else if (topLines.isEmpty()) {
                        Text(
                            text = "—",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                            ),
                            color = colors.textPrimary,
                        )
                    } else {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            topLines.take(3).forEachIndexed { idx, code ->
                                val isLead = idx == 0
                                Box(
                                    modifier = Modifier
                                        .background(
                                            color = if (isLead) colors.badgeBg else colors.chipNeutralBg,
                                            shape = RoundedCornerShape(7.dp),
                                        )
                                        .border(
                                            width = 0.9.dp,
                                            color = if (isLead) colors.badgeBorder else colors.chipNeutralBorder,
                                            shape = RoundedCornerShape(7.dp),
                                        )
                                        .padding(horizontal = 6.dp, vertical = 3.dp),
                                ) {
                                    Text(
                                        text = code,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (isLead) FontWeight.ExtraBold else FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                        ),
                                        color = if (isLead) colors.accent else colors.textPrimary,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .width(0.8.dp)
                        .fillMaxHeight(0.78f)
                        .background(colors.divider),
                )

                // 2. Days used
                val safeDays = daysUsed.coerceAtLeast(1)
                Column(
                    modifier = Modifier
                        .weight(0.72f)
                        .padding(horizontal = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = tr("GIORNI", "DAYS"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.7.sp,
                        ),
                        color = colors.textMuted,
                        maxLines = 1,
                    )
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = "$safeDays",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 21.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            color = colors.textPrimary,
                            maxLines = 1,
                        )
                        Text(
                            text = if (safeDays == 1) tr("g", "d") else tr("gg", "d"),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.sp,
                            ),
                            color = colors.textSecondary,
                            modifier = Modifier.padding(bottom = 3.dp),
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .width(0.8.dp)
                        .fillMaxHeight(0.78f)
                        .background(colors.divider),
                )

                // 3. Historic trams spotted
                Column(
                    modifier = Modifier
                        .weight(1.18f)
                        .padding(start = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = tr("TRAM STORICI", "HISTORIC TRAMS"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.4.sp,
                        ),
                        color = colors.textMuted,
                        // Wraps onto two lines at large font scale (e.g. "HISTORIC\nTRAMS" in English at 1.5x)
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "${historicTramLabels.size}",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 21.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            color = if (historicTramLabels.isNotEmpty()) colors.accent else colors.textPrimary,
                            maxLines = 1,
                        )
                        val firstFleet = historicTramLabels.firstOrNull()
                        if (firstFleet != null) {
                            Text(
                                text = "#$firstFleet",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                ),
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(bottom = 3.dp),
                            )
                        }
                    }
                }
            }
        }

        // Lower stub: barcode + quiet understated colophon
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f - perforationFraction)
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SecretCardBarcodeStrip(
                color = colors.textPrimary.copy(alpha = 0.32f),
                modifier = Modifier
                    .width(108.dp)
                    .height(15.dp),
            )
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "TOBUS · TORINO",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        letterSpacing = 1.0.sp,
                    ),
                    color = colors.textSecondary,
                    maxLines = 1,
                )
                Text(
                    text = tr("Non è un titolo di viaggio", "Not a travel ticket"),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = colors.textMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SecretCardBarcodeStrip(
    color: Color,
    modifier: Modifier = Modifier,
) {
    val pattern = remember {
        floatArrayOf(2.2f, 1f, 3.1f, 1.2f, 1.2f, 2.6f, 1f, 1.8f, 3.2f, 1.1f, 2.0f, 1.1f, 2.9f, 1.3f, 1.5f, 2.4f, 1.1f, 2.8f, 1.2f, 1.9f)
    }
    Canvas(modifier = modifier) {
        val totalUnits = pattern.sum() + (pattern.size - 1) * 1.15f
        val unitWidth = size.width / totalUnits
        var x = 0f
        for (i in pattern.indices) {
            val barW = pattern[i] * unitWidth
            drawRoundRect(
                color = color,
                topLeft = Offset(x, 0f),
                size = Size(barW.coerceAtLeast(1.2f), size.height),
                cornerRadius = CornerRadius(1.2f, 1.2f),
            )
            x += barW + 1.15f * unitWidth
        }
    }
}
