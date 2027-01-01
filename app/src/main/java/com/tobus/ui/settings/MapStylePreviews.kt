package com.tobus.ui.settings

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.R
import com.tobus.data.model.settings.MapStyle
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens

/** Size of the four pictures: the same corner of Turin, from Via Po to the Gran Madre, 5 metres per pixel. */
private const val PICTURE_WIDTH = 480f
private const val PICTURE_HEIGHT = 240f

/** Where line 61 really runs in that corner (GTT timetable of 24/12/2026), in pixels of the picture. */
private val LINE_61 = floatArrayOf(
    -11f, 173f, 5f, 176f, 38f, 193f, 37f, 195f, 86f, 220f, 90f, 220f, 147f, 106f, 144f, 96f, 148f, 89f, 157f, 86f,
    173f, 55f, 299f, 170f, 303f, 171f, 323f, 152f, 444f, 86f, 470f, 74f, 500f, 60f,
)

/**
 * The map styles, each a small real map with its name below. The pictures are in the app, so nothing is downloaded; streets are
 * from OpenStreetMap, the photo from Regione Piemonte, both named in the credits. Choosing one lifts it, and its line draws
 * itself behind the vehicle that runs along it. A bar with the same four names used to repeat the choice right below.
 */
@Composable
internal fun MapStylePreviews(
    selected: MapStyle,
    palette: RouteColorPalette,
    onSelect: (MapStyle) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Four names side by side do not fit with large text
    val columns = if (LocalDensity.current.fontScale >= 1.25f) 2 else 4
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp).testTag("map_style_previews"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (row in MapStyle.entries.chunked(columns)) {
            Row(modifier = Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (style in row) {
                    val isSelected = style == selected
                    val interaction = remember { MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .semantics(mergeDescendants = true) {
                                role = Role.RadioButton
                                this.selected = isSelected
                            }
                            .glassInteractive(
                                interactionSource = interaction,
                                hapticKind = LightHapticKind.TAP_SOFT,
                                onClick = { onSelect(style) },
                            )
                            .testTag("map_style_${style.ordinal}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        MapStylePreview(
                            style = style,
                            isSelected = isSelected,
                            lineColor = Color(palette.lineArgb(0, style.isDark)),
                        )
                        Text(
                            text = style.labelIt,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = if (isSelected) TextPrimary else TextSubtitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MapStylePreview(
    style: MapStyle,
    isSelected: Boolean,
    lineColor: Color,
) {
    val still = LocalToBusReducedMotion.current
    val accent = ToBusThemeTokens.primaryAccent
    val lift by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = if (still) snap() else spring(dampingRatio = 0.48f, stiffness = Spring.StiffnessMediumLow),
        label = "map_preview_lift",
    )
    // The preview already chosen when the page opens stays as it is: the run answers a tap, it does not call for attention
    val run = remember { Animatable(1f) }
    val wasSelected = remember { booleanArrayOf(isSelected) }
    LaunchedEffect(isSelected) {
        val isNew = isSelected && !wasSelected[0]
        wasSelected[0] = isSelected
        if (isNew && !still) {
            run.snapTo(0f)
            run.animateTo(1f, tween(durationMillis = 1100, easing = FastOutSlowInEasing))
        } else {
            run.snapTo(1f)
        }
    }

    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .height(64.dp)
            .graphicsLayer {
                val scale = 0.94f + 0.10f * lift
                scaleX = scale
                scaleY = scale
                translationY = -2.dp.toPx() * lift
                alpha = 0.86f + 0.14f * lift.coerceIn(0f, 1f)
            }
            .clip(shape)
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) accent else TextSubtitle.copy(alpha = 0.30f),
                shape = shape,
            ),
    ) {
        Image(
            painter = painterResource(style.previewPicture()),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier.fillMaxSize().drawWithCache {
                val route = previewRoute(size)
                val measure = PathMeasure().apply { setPath(route, false) }
                val edge = if (style.isDark) Color(0xCC06080E) else Color(0xE6FFFFFF)
                val drawn = Path()
                val wide = Stroke(5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val narrow = Stroke(2.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                onDrawBehind {
                    val end = measure.length * run.value
                    drawn.rewind()
                    measure.getSegment(0f, end, drawn, true)
                    drawPath(drawn, edge, style = wide)
                    drawPath(drawn, lineColor, style = narrow)
                    // At rest the vehicle has left the picture, like the line
                    if (run.isRunning && run.value > 0f) {
                        val at = measure.getPosition(end)
                        drawCircle(edge, 6.dp.toPx(), at)
                        drawCircle(lineColor, 4.4.dp.toPx(), at)
                        drawCircle(edge, 1.6.dp.toPx(), at)
                    }
                }
            },
        )
    }
}

/** The line laid over the picture as [ContentScale.Crop] shows it: filling the box, centred. */
internal fun previewRoute(box: Size): Path {
    val scale = maxOf(box.width / PICTURE_WIDTH, box.height / PICTURE_HEIGHT)
    val left = (box.width - PICTURE_WIDTH * scale) / 2f
    val top = (box.height - PICTURE_HEIGHT * scale) / 2f
    return Path().apply {
        for (i in LINE_61.indices step 2) {
            val x = left + LINE_61[i] * scale
            val y = top + LINE_61[i + 1] * scale
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
    }
}

@DrawableRes
private fun MapStyle.previewPicture(): Int = when (this) {
    MapStyle.DARK -> R.drawable.map_style_preview_dark
    MapStyle.POSITRON -> R.drawable.map_style_preview_positron
    MapStyle.VOYAGER -> R.drawable.map_style_preview_voyager
    MapStyle.SATELLITE -> R.drawable.map_style_preview_satellite
}
