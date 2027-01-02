package com.tobus.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tobus.BuildConfig
import com.tobus.R
import com.tobus.core.tr
import com.tobus.data.update.AppUpdateChecker
import com.tobus.map.PiedmontOrthophoto
import com.tobus.ui.glass.AccentIconBadge
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.GlassModalDialog
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LocalGlassModalDismiss
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.linepicker.icon
import com.tobus.ui.theme.GlassBandBorder
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens

/** The page is `docs/privacy.html`, served by GitHub Pages; Google Play wants it reachable from inside the app too. */
internal const val PRIVACY_POLICY_URL = "https://apocal26.github.io/ToBus/privacy.html"

@Composable
fun CreditsAndLicensesDialog(
    githubRepoSlug: String,
    onDismiss: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val isExpressive = ToBusThemeTokens.isExpressive
    val cs = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val normalizedSlug = remember(githubRepoSlug) {
        AppUpdateChecker.normalizeRepoSlug(githubRepoSlug) ?: BuildConfig.GITHUB_REPO
    }
    val openUrl: (String) -> Unit = remember(uriHandler) {
        { url -> runCatching { uriHandler.openUri(url) } }
    }
    val cardShape = RoundedCornerShape(if (isExpressive) 20.dp else 14.dp)
    val cardSurfaceModifier = if (isExpressive) {
        Modifier.background(cs.surfaceContainerLow, cardShape)
    } else {
        Modifier
            .clip(cardShape)
            .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, cardShape)
            .border(0.95.dp, LiquidGlassBrushes.SubtleRowRimBrush, cardShape)
    }

    GlassModalDialog(
        onDismissRequest = onDismiss,
        accentTint = primaryAccent,
        maxWidth = 480.dp,
        modifier = Modifier.testTag("credits_licenses_dialog"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val dismissModal = LocalGlassModalDismiss.current ?: onDismiss
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AccentIconBadge(
                    icon = Icons.Rounded.Info,
                    accent = primaryAccent,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Crediti e licenze", "Credits & licenses"),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextHero,
                    )
                    Text(
                        text = "ToBus v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                    )
                }
                GlassCircleIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.cd_close),
                    onClick = dismissModal,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(cardSurfaceModifier)
                    .padding(if (isExpressive) 14.dp else 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = tr("Progetto indipendente e gratuito", "Independent & free project"),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = TextPrimary,
                )
                Text(
                    text = tr(
                        "ToBus è un'app personale senza pubblicità, senza tracciamento e senza scopo di lucro. Non è un'app ufficiale e non è affiliata a GTT S.p.A., 5T o Muoversi a Torino (MaTO).",
                        "ToBus is a personal app with no ads, no tracking, and no commercial purpose. It is an unofficial app and is not affiliated with GTT S.p.A., 5T, or Muoversi a Torino (MaTO).",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextBody,
                )
                CreditLinkItem(
                    title = tr("Informativa privacy", "Privacy policy"),
                    subtitle = tr("Che cosa esce dal telefono e verso chi.", "What leaves your phone, and where it goes."),
                    onClick = { openUrl(PRIVACY_POLICY_URL) },
                )
            }

            CreditsSectionTitle(tr("FONTI DATI E MAPPE", "DATA SOURCES & MAPS"))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(cardSurfaceModifier)
                    .padding(horizontal = if (isExpressive) 14.dp else 12.dp, vertical = 6.dp),
            ) {
                CreditLinkItem(
                    title = tr("Fonte dei dati: GTT S.p.A. – Gruppo Torinese Trasporti", "Data source: GTT S.p.A. – Gruppo Torinese Trasporti"),
                    subtitle = tr(
                        "Dati orari e feed GTFS-RT pubblici (uso non commerciale).",
                        "Public timetables and GTFS-RT feeds (non-commercial use).",
                    ),
                    onClick = { openUrl("https://www.gtt.to.it") },
                )
                CreditsDivider()
                CreditLinkItem(
                    title = "5T / Muoversi a Torino (MaTO)",
                    subtitle = tr(
                        "Fonte pubblica per passaggi, tracciati e stato live.",
                        "Public source for arrivals, routes and live vehicle status.",
                    ),
                    onClick = { openUrl("https://mato.muoversiatorino.it") },
                )
                CreditsDivider()
                CreditLinkItem(
                    title = "BusOne (https://busone.app)",
                    subtitle = tr(
                        "Proxy GTFS e GTFS-RT normalizzati · fonte originale GTT (uso non commerciale).",
                        "Normalized GTFS and GTFS-RT proxy · original source GTT (non-commercial use).",
                    ),
                    onClick = { openUrl("https://busone.app") },
                )
                CreditsDivider()
                CreditLinkItem(
                    title = "© OpenStreetMap contributors",
                    subtitle = tr(
                        "Dati cartografici rilasciati sotto licenza Open Database License (ODbL).",
                        "Map data licensed under the Open Database License (ODbL).",
                    ),
                    onClick = { openUrl("https://www.openstreetmap.org/copyright") },
                )
                CreditsDivider()
                CreditLinkItem(
                    title = "© OpenFreeMap · © OpenMapTiles",
                    subtitle = tr(
                        "Tile vettoriali e font cartografici per la mappa interattiva.",
                        "Vector tiles and map glyphs powering the interactive map.",
                    ),
                    onClick = { openUrl("https://openfreemap.org") },
                )
                CreditsDivider()
                CreditLinkItem(
                    title = "© ${PiedmontOrthophoto.CREDIT}",
                    subtitle = tr(
                        "Ortofoto dello stile Satellite, licenza CC BY 4.0, riproiettata e con colori ritoccati.",
                        "Aerial photo of the Satellite style, CC BY 4.0 licence, reprojected with adjusted colours.",
                    ),
                    onClick = { openUrl(PiedmontOrthophoto.RECORD_URL) },
                )
            }

            CreditsSectionTitle(tr("LIBRERIE E FONT OPEN SOURCE", "OPEN SOURCE LIBRARIES & FONTS"))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(cardSurfaceModifier)
                    .padding(horizontal = if (isExpressive) 14.dp else 12.dp, vertical = 6.dp),
            ) {
                CreditStaticItem(
                    title = "MapLibre Native Android",
                    subtitle = "BSD 2-Clause License · © MapLibre contributors",
                )
                CreditsDivider()
                CreditStaticItem(
                    title = "OkHttp · Kotlin · Coroutines · Jetpack Compose · ZXing",
                    subtitle = "Apache License 2.0",
                )
                CreditsDivider()
                CreditStaticItem(
                    title = "Material Icons",
                    subtitle = "Apache License 2.0 · © Google",
                )
                CreditsDivider()
                CreditStaticItem(
                    title = "Outfit",
                    subtitle = "SIL Open Font License 1.1 (OFL-1.1)",
                )
                CreditsDivider()
                CreditStaticItem(
                    title = "Bricolage Grotesque",
                    subtitle = "SIL Open Font License 1.1 (OFL-1.1) · © Mathieu Triay",
                )
                CreditsDivider()
                CreditLinkItem(
                    title = tr("ToBus · Licenza GNU GPLv3", "ToBus · GNU GPLv3 License"),
                    subtitle = "github.com/$normalizedSlug",
                    onClick = { openUrl("https://github.com/$normalizedSlug") },
                )
            }

            Spacer(modifier = Modifier.height(2.dp))
        }
    }
}

@Composable
private fun CreditsSectionTitle(text: String) {
    val isExpressive = ToBusThemeTokens.isExpressive
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        color = if (isExpressive) MaterialTheme.colorScheme.primary else TextSubtitle,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun CreditsDivider() {
    val isExpressive = ToBusThemeTokens.isExpressive
    HorizontalDivider(
        color = if (isExpressive) {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        } else {
            GlassBandBorder
        },
    )
}

@Composable
private fun CreditLinkItem(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(if (isExpressive) 14.dp else 10.dp))
            .then(
                if (isExpressive) {
                    Modifier
                } else {
                    Modifier.liquidGlassSpecularPress(interaction, pressAlpha = 0.14f, hoverAlpha = 0.06f)
                },
            )
            .clickable(
                interactionSource = interaction,
                indication = if (isExpressive) ripple(bounded = true, color = MaterialTheme.colorScheme.primary) else null,
                onClick = {
                    performLightHaptic(view, LightHapticKind.TAP_SOFT)
                    onClick()
                },
            )
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = TextPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = TextSubtitle,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun CreditStaticItem(
    title: String,
    subtitle: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = TextPrimary,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = TextSubtitle,
        )
    }
}
