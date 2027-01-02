package com.tobus.ui.debug

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.tobus.core.tr
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal const val MAX_SCREENSHOTS = 3
private const val SENT_SIDE_PX = 2_000

/** What was already chosen stays, and nothing is counted twice. */
internal fun addScreenshots(chosen: List<String>, added: List<String>): List<String> = (chosen + added).distinct().take(MAX_SCREENSHOTS)

/** Up to three pictures for the report. Android's own picker shows them: the app asks no permission and sees only the chosen ones. */
@Composable
internal fun BugReportScreenshots(chosen: List<String>, onChange: (List<String>) -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_SCREENSHOTS)) { uris ->
        if (uris.isNotEmpty()) onChange(addScreenshots(chosen, uris.map(Uri::toString)))
    }
    val isExpressive = ToBusThemeTokens.isExpressive
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(if (isExpressive) 20.dp else 16.dp)
    val isFull = chosen.size >= MAX_SCREENSHOTS
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .then(
                if (isExpressive) {
                    Modifier.background(cs.surfaceContainerLow, shape)
                } else {
                    Modifier
                        .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, shape)
                        .border(0.95.dp, LiquidGlassBrushes.SubtleRowRimBrush, shape)
                },
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .then(
                    if (isFull) {
                        Modifier
                    } else {
                        Modifier.glassInteractive(
                            interactionSource = remember { MutableInteractionSource() },
                            hapticKind = LightHapticKind.TAP_SOFT,
                        ) {
                            // A phone without any picker must not close the report being written
                            runCatching { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                        }
                    },
                )
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .testTag("bug_report_add_screenshot"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = tr("Immagini dello schermo", "Screenshots"),
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (chosen.isEmpty()) tr("fino a $MAX_SCREENSHOTS", "up to $MAX_SCREENSHOTS") else "${chosen.size}/$MAX_SCREENSHOTS",
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
            )
            if (!isFull) {
                Icon(Icons.Rounded.Add, contentDescription = tr("Aggiungi immagini", "Add pictures"), tint = TextPrimary, modifier = Modifier.size(20.dp))
            }
        }
        if (chosen.isNotEmpty()) {
            Row(
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                chosen.forEachIndexed { i, uri -> key(uri) { Thumbnail(uri, i + 1) { onChange(chosen - uri) } } }
            }
        }
    }
}

@Composable
private fun Thumbnail(uri: String, number: Int, onRemove: () -> Unit) {
    val context = LocalContext.current
    val picture by produceState<ImageBitmap?>(null, uri) {
        // Just after the choice a picture that was there could not be read, once on the emulator: a second try, then it stays grey
        for (wait in listOf(0L, 1_500L)) {
            delay(wait)
            value = withContext(Dispatchers.IO) { readScaled(context, Uri.parse(uri), 240)?.asImageBitmap() }
            if (value != null) break
        }
    }
    Box(
        modifier = Modifier
            .size(width = 56.dp, height = 84.dp)
            .glassInteractive(
                interactionSource = remember { MutableInteractionSource() },
                hapticKind = LightHapticKind.TOGGLE_OFF,
                onClick = onRemove,
            )
            .clip(RoundedCornerShape(10.dp))
            .background(TextSubtitle.copy(alpha = 0.18f))
            .semantics { contentDescription = tr("Togli l'immagine $number", "Remove picture $number") }
            .testTag("bug_report_screenshot_$number"),
    ) {
        picture?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        Icon(
            Icons.Rounded.Close,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp)
                .background(Color.Black.copy(alpha = 0.62f), CircleShape)
                .padding(3.dp)
                .size(12.dp),
        )
    }
}

private fun readScaled(context: Context, uri: Uri, side: Int): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    if (longest <= 0) return null
    var sample = 1
    while (longest / (sample * 2) >= side) sample *= 2
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
}.getOrNull()

/** Drawn again before sending: lighter for the mail, and without what a picture carries inside, such as where it was taken. */
internal fun screenshotsToSend(context: Context, chosen: List<String>): List<Uri> {
    val dir = File(context.cacheDir, "bug_reports").apply { mkdirs() }
    dir.listFiles { file -> file.name.startsWith("screenshot_") }?.forEach { it.delete() }
    return chosen.mapIndexedNotNull { i, uri ->
        val picture = readScaled(context, Uri.parse(uri), SENT_SIDE_PX) ?: return@mapIndexedNotNull null
        runCatching {
            val file = File(dir, "screenshot_${i + 1}.jpg")
            file.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()
    }
}
