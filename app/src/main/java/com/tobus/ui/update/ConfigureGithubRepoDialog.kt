// Modal dialog for overriding or resetting the GitHub repository slug used by the updater.
package com.tobus.ui.update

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.tobus.BuildConfig
import com.tobus.core.tr
import com.tobus.data.update.AppUpdateChecker
import com.tobus.ui.glass.GlassModalDialog
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LocalGlassModalDismiss
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens

@Composable
fun ConfigureGithubRepoDialog(
    initialRepo: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    var repoText by rememberSaveable(initialRepo) { mutableStateOf(initialRepo) }
    val normalized = remember(repoText) { AppUpdateChecker.normalizeRepoSlug(repoText) }
    val hasInvalidInput = repoText.isNotBlank() && normalized == null
    val canSave = repoText.isBlank() || normalized != null

    val primaryAccent = ToBusThemeTokens.primaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
    GlassModalDialog(
        onDismissRequest = onDismiss,
        accentTint = primaryAccent,
        maxWidth = 460.dp,
        modifier = Modifier.testTag("github_repo_dialog"),
    ) {
        val dismissModal = LocalGlassModalDismiss.current ?: onDismiss
        val dismissThen = com.tobus.ui.glass.LocalGlassModalDismissThen.current
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = tr("Repository GitHub", "GitHub Repository"),
                style = MaterialTheme.typography.titleMedium,
                color = TextHero,
            )
            Text(
                text = tr(
                    "Inserisci utente/nome-repo (es. ${BuildConfig.GITHUB_REPO}) o l'URL GitHub. Lascia vuoto per ripristinare il repository predefinito.",
                    "Enter user/repo-name (e.g. ${BuildConfig.GITHUB_REPO}) or GitHub URL. Leave empty to restore the default repository.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
            )
            OutlinedTextField(
                value = repoText,
                onValueChange = { repoText = it },
                singleLine = true,
                placeholder = { Text(tr("utente/repository", "user/repository"), color = TextSubtitle) },
                isError = hasInvalidInput,
                supportingText = if (hasInvalidInput) {
                    {
                        Text(
                            text = tr("Formato richiesto: utente/repository", "Expected format: owner/repo"),
                            style = MaterialTheme.typography.bodySmall,
                            color = ToBusThemeTokens.redTextInk,
                        )
                    }
                } else {
                    null
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedBorderColor = primaryAccent,
                    unfocusedBorderColor = GlassPillBorder,
                    cursorColor = primaryAccent,
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("github_repo_input"),
            )
            val isExpressiveRepo = ToBusThemeTokens.isExpressive
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                val repoCancelInt = remember { MutableInteractionSource() }
                val repoSaveInt = remember { MutableInteractionSource() }
                val repoPillShape = RoundedCornerShape(999.dp)
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(repoPillShape)
                        .then(
                            if (isExpressiveRepo) Modifier else Modifier.liquidGlassSpecularPress(repoCancelInt),
                        )
                        .clickable(
                            interactionSource = repoCancelInt,
                            indication = if (isExpressiveRepo) androidx.compose.foundation.LocalIndication.current else null,
                            onClick = dismissModal,
                        )
                        .padding(horizontal = 16.dp)
                        .testTag("github_repo_cancel_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tr("Annulla", "Cancel"),
                        style = MaterialTheme.typography.labelLarge,
                        color = TextSubtitle,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(repoPillShape)
                        .background(if (canSave) primaryAccent else GlassPillFill, repoPillShape)
                        .then(
                            if (isExpressiveRepo) {
                                Modifier
                            } else {
                                Modifier
                                    .background(LiquidGlassBrushes.PillSpecularSheenBrush, repoPillShape)
                                    .border(
                                        1.dp,
                                        if (canSave) LiquidGlassBrushes.HighContrastCircleRimBrush else LiquidGlassBrushes.TrackRimBrush,
                                        repoPillShape,
                                    )
                                    .liquidGlassSpecularPress(repoSaveInt, tint = Color.White, pressAlpha = 0.24f)
                            },
                        )
                        .clickable(
                            enabled = canSave,
                            interactionSource = repoSaveInt,
                            indication = if (isExpressiveRepo) androidx.compose.foundation.LocalIndication.current else null,
                        ) {
                            performLightHaptic(view, LightHapticKind.SUCCESS)
                            val slug = normalized.orEmpty()
                            if (dismissThen != null) {
                                dismissThen { onSave(slug) }
                            } else {
                                onSave(slug)
                                dismissModal()
                            }
                        }
                        .padding(horizontal = 18.dp)
                        .testTag("github_repo_save_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tr("Salva", "Save"),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (canSave) onPrimaryAccent else TextSubtitle,
                    )
                }
            }
        }
    }
}
