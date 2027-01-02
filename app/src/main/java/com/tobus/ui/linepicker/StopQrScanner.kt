package com.tobus.ui.linepicker

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tobus.R
import com.tobus.core.tr
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.GlassModalDialog
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LocalGlassModalDismiss
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import kotlinx.coroutines.delay

/** Where there is no camera the button is not shown at all. */
@Composable
internal fun rememberHasCamera(): Boolean {
    val context = LocalContext.current
    return remember(context) { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA) }
}

/** In the empty search field: as soon as something is written its place goes to the cross that clears it. */
@Composable
internal fun ScanStopButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .glassInteractive(remember { MutableInteractionSource() }, hapticKind = LightHapticKind.TAP_SOFT, onClick = onClick)
            .testTag("scan_stop_button"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            ToBusIcons.QrCodeScanner,
            contentDescription = tr("Scansiona il QR della fermata", "Scan the stop's QR code"),
            tint = TextSubtitle,
            modifier = Modifier.size(20.dp),
        )
    }
}

private enum class CameraState { ASK, REFUSED, READING, FAILED }

private fun canUseCamera(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

/**
 * A third way to find a stop, next to its name and its number. What it is for is written before Android asks for the camera, and
 * who says no is told how to go on without it. [onStopCode] has the number of the stop; the address in the code is never opened.
 */
@Composable
internal fun StopQrScannerDialog(onStopCode: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val accent = ToBusThemeTokens.secondaryAccent
    var wasRefused by rememberSaveable { mutableStateOf(false) }
    var hasPermission by remember { mutableStateOf(canUseCamera(context)) }
    var hasFailed by remember { mutableStateOf(false) }
    var isOtherCode by remember { mutableStateOf(false) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        hasPermission = isGranted
        wasRefused = !isGranted
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        // Back from the settings, where it can be given or taken away
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) hasPermission = canUseCamera(context) }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(isOtherCode) {
        if (isOtherCode) {
            delay(3_000L)
            isOtherCode = false
        }
    }
    val state = when {
        hasFailed -> CameraState.FAILED
        hasPermission -> CameraState.READING
        wasRefused -> CameraState.REFUSED
        else -> CameraState.ASK
    }
    GlassModalDialog(onDismissRequest = onDismiss, accentTint = accent, maxWidth = 420.dp, modifier = Modifier.testTag("stop_qr_dialog")) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = tr("QR della fermata", "Stop QR code"),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextHero,
                    modifier = Modifier.weight(1f),
                )
                GlassCircleIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.cd_close),
                    onClick = LocalGlassModalDismiss.current ?: onDismiss,
                )
            }
            Spacer(Modifier.height(12.dp))
            val shape = RoundedCornerShape(24.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    // On a short phone (Huawei, 640 dp) a full width square pushed the button out of the window
                    .widthIn(max = minOf(300.dp, LocalConfiguration.current.screenHeightDp.dp * 0.36f))
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(shape)
                    .background(Color(0xFF0B0F18))
                    .border(1.5.dp, accent.copy(alpha = 0.7f), shape),
                contentAlignment = Alignment.Center,
            ) {
                if (state == CameraState.READING) {
                    CameraPicture(
                        onText = { text ->
                            val code = stopCodeFromQr(text)
                            if (code != null) {
                                performLightHaptic(view, LightHapticKind.SUCCESS)
                                onStopCode(code)
                            } else if (!isOtherCode) {
                                performLightHaptic(view, LightHapticKind.ALERT_NOTICE)
                                isOtherCode = true
                            }
                        },
                        onFailure = { hasFailed = true },
                    )
                } else {
                    Icon(ToBusIcons.QrCodeScanner, contentDescription = null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(72.dp))
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = when {
                    state == CameraState.FAILED -> tr(
                        "La fotocamera non si apre. Nella ricerca puoi scrivere il nome o il numero della fermata.",
                        "The camera does not open. In the search you can type the name or the number of the stop.",
                    )
                    state == CameraState.REFUSED -> tr(
                        "Senza fotocamera puoi scrivere nella ricerca il nome o il numero della fermata.",
                        "Without the camera you can type the name or the number of the stop in the search.",
                    )
                    isOtherCode -> tr("Questo codice non è di una fermata GTT", "This code does not belong to a GTT stop")
                    else -> tr("Inquadra il codice QR della fermata per aprirla subito", "Point at the stop's QR code to open it right away")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (state == CameraState.ASK || state == CameraState.REFUSED) {
                Spacer(Modifier.height(14.dp))
                WideButton(if (state == CameraState.ASK) tr("Usa la fotocamera", "Use the camera") else tr("Apri le impostazioni", "Open settings")) {
                    if (state == CameraState.ASK) {
                        askPermission.launch(Manifest.permission.CAMERA)
                    } else {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WideButton(text: String, onClick: () -> Unit) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .glassInteractive(remember { MutableInteractionSource() }, hapticKind = LightHapticKind.TAP_SOFT, onClick = onClick)
            .clip(shape)
            .background(if (isExpressive) MaterialTheme.colorScheme.primary else ToBusThemeTokens.secondaryAccent, shape)
            .then(if (isExpressive) Modifier else Modifier.border(1.dp, LiquidGlassBrushes.HighContrastCircleRimBrush, shape))
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("stop_qr_button"),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = if (isExpressive) MaterialTheme.colorScheme.onPrimary else ToBusThemeTokens.onSecondaryAccent,
            textAlign = TextAlign.Center,
        )
    }
}

/** On only while the app is in front: in the background it would keep the camera from the others. */
@Composable
private fun CameraPicture(onText: (String) -> Unit, onFailure: () -> Unit) {
    val context = LocalContext.current
    val rotation = LocalView.current.display?.rotation ?: 0
    val texture = remember(context) { TextureView(context) }
    val latestOnText by rememberUpdatedState(onText)
    val latestOnFailure by rememberUpdatedState(onFailure)
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, texture, rotation) {
        var camera: StopQrCamera? = null
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && camera == null) {
                camera = StopQrCamera(texture, rotation, { latestOnText(it) }, { latestOnFailure() }).also { it.start() }
            } else if (event == Lifecycle.Event.ON_PAUSE) {
                camera?.stop()
                camera = null
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            camera?.stop()
        }
    }
    AndroidView(factory = { texture }, modifier = Modifier.fillMaxSize())
}
