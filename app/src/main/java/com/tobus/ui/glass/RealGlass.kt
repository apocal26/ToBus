package com.tobus.ui.glass

import kotlin.math.roundToInt
import androidx.compose.ui.unit.IntSize
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tobus.ui.theme.ToBusThemeTokens

/** One thing glass can lie on, as last drawn, with its place in the window. */
class GlassBackdrop internal constructor(internal val layer: GraphicsLayer) {
    internal var origin = Offset.Zero
}

/**
 * What lies behind the glass, for it to bend and blur. The [map] is under everything; a page opened over it (Settings) is
 * added to [pages], and the bar at the bottom, which lies on both, is drawn through all of them: with the map alone it showed the
 * hidden streets while the finger was scrolling Settings.
 */
object MapBackdrop {
    var map by mutableStateOf<GlassBackdrop?>(null)
        internal set
    internal val pages = mutableStateListOf<GlassBackdrop>()
}

/** Records what it wraps so that [realGlass] can draw it again. Goes before the page's own entrance, to record that as well. */
fun Modifier.glassBackdropSource(isPage: Boolean): Modifier = composed {
    // Nobody would look at the copy: the drawn glass needs nothing from behind, and Expressive is not glass
    if (LocalGlassQuality.current == GlassQuality.DRAWN || ToBusThemeTokens.isExpressive) return@composed this
    val layer = rememberGraphicsLayer()
    val backdrop = remember(layer) { GlassBackdrop(layer) }
    DisposableEffect(backdrop) {
        if (isPage) MapBackdrop.pages += backdrop else MapBackdrop.map = backdrop
        onDispose {
            if (isPage) MapBackdrop.pages -= backdrop else if (MapBackdrop.map === backdrop) MapBackdrop.map = null
        }
    }
    onGloballyPositioned { backdrop.origin = it.positionInWindow() }.drawWithContent {
        layer.record { this@drawWithContent.drawContent() }
        drawLayer(layer)
    }
}

@androidx.compose.runtime.Composable
fun isRealGlass(): Boolean =
    LocalGlassQuality.current != GlassQuality.DRAWN && MapBackdrop.map != null && !ToBusThemeTokens.isExpressive

/**
 * Glass that shows what lies behind it, blurred and, where the phone can ([GlassQuality.LENS]), bent at the edges like a lens.
 * [veil] is the smoke inside the glass that keeps the text above readable. The lens paints outside its outline too: whoever uses it
 * clips to its shape or, when clipping its content would be costly (a long list), asks for [isClipped], which cuts the glass alone.
 * A sheet standing on the bottom of the screen goes on below it by [sinksBy]: its round lower corners and rim must not be seen.
 */
fun Modifier.realGlass(
    corner: () -> Dp,
    veil: Color = Color(0x8C10141F),
    blur: Dp = 5.dp,
    edge: Dp = 13.dp,
    bend: Dp = 20.dp,
    isOverPages: Boolean = false,
    isClipped: Boolean = false,
    sinksBy: Dp = 0.dp,
): Modifier = composed {
    val quality = LocalGlassQuality.current
    if (quality == GlassQuality.DRAWN) return@composed this
    val glass = rememberGraphicsLayer()
    val lens = remember { Lens() }
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null, androidx.compose.runtime.neverEqualPolicy()) }
    onGloballyPositioned { coordinates = it }.drawBehind {
        val below = listOfNotNull(MapBackdrop.map) + if (isOverPages) MapBackdrop.pages else emptyList()
        if (below.isEmpty()) return@drawBehind
        val at = coordinates?.takeIf { it.isAttached }?.positionInWindow() ?: return@drawBehind
        val size = Size(size.width, size.height + sinksBy.toPx())
        if (size.minDimension < 1f || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return@drawBehind
        val isLens = quality == GlassQuality.LENS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        val radius = corner().toPx().coerceIn(0f, size.minDimension / 2f)
        glass.renderEffect = if (isLens) {
            lens.effect(size, radius, edge.toPx(), bend.toPx(), blur.toPx(), veil, density)
        } else {
            lens.blur(blur.toPx())
        }
        glass.record(size = IntSize(size.width.roundToInt(), size.height.roundToInt())) {
            below.forEach { translate(it.origin.x - at.x, it.origin.y - at.y) { drawLayer(it.layer) } }
        }
        if (isLens) {
            if (isClipped) clipPath(lens.outline(size, radius)) { drawLayer(glass) } else drawLayer(glass)
        } else {
            // Without the lens nothing cuts the corners nor lights the rim. A denser veil, too: it cannot thicken where the map is bright
            clipPath(lens.outline(size, radius)) {
                drawLayer(glass)
                drawRect(veil.copy(alpha = veil.alpha + (1f - veil.alpha) * 0.42f), size = size)
            }
            val stroke = 1.1f * density
            drawRoundRect(
                brush = LiquidGlassBrushes.HighContrastCircleRimBrush,
                topLeft = Offset(stroke / 2f, stroke / 2f),
                size = Size(size.width - stroke, size.height - stroke),
                cornerRadius = CornerRadius(radius, radius),
                style = Stroke(stroke),
            )
        }
    }
}

/** Keeps the costly objects of one glass until its shape changes. */
private class Lens {
    private var blurred: Pair<Float, androidx.compose.ui.graphics.RenderEffect>? = null
    private var outlined: Triple<Size, Float, Path>? = null

    @RequiresApi(31)
    fun blur(radius: Float): androidx.compose.ui.graphics.RenderEffect {
        blurred?.let { if (it.first == radius) return it.second }
        return RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP).asComposeRenderEffect()
            .also { blurred = radius to it }
    }

    fun outline(size: Size, radius: Float): Path {
        outlined?.let { if (it.first == size && it.second == radius) return it.third }
        return Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(radius, radius))) }
            .also { outlined = Triple(size, radius, it) }
    }

    private var key: List<Any>? = null
    private var effect: androidx.compose.ui.graphics.RenderEffect? = null

    @RequiresApi(33)
    fun effect(size: Size, corner: Float, edge: Float, bend: Float, blur: Float, veil: Color, density: Float): androidx.compose.ui.graphics.RenderEffect {
        val newKey = listOf(size, corner, edge, bend, blur, veil)
        effect?.let { if (key == newKey) return it }
        val shader = RuntimeShader(LENS).apply {
            setFloatUniform("size", size.width, size.height)
            setFloatUniform("radius", corner.coerceAtMost(size.minDimension / 2f))
            setFloatUniform("edge", edge.coerceAtMost(size.minDimension / 2f))
            setFloatUniform("bend", bend)
            setFloatUniform("px", density)
            setFloatUniform("veil", veil.red, veil.green, veil.blue, veil.alpha)
        }
        val soft = RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
        return RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(shader, "map"), soft)
            .asComposeRenderEffect().also { effect = it; key = newKey }
    }
}

private const val LENS = """
uniform shader map;
uniform float2 size;
uniform float radius;
uniform float edge;
uniform float bend;
uniform float px;
uniform float4 veil;

half4 main(float2 p) {
    float2 q = p - size * 0.5;
    float2 w = abs(q) - (size * 0.5 - radius);
    float m = max(w.x, w.y);
    float inside = radius - length(max(w, 0.0)) - min(m, 0.0);
    float2 g = m > 0.0 ? normalize(max(w, 0.0001)) : (w.x > w.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
    float2 n = g * float2(q.x < 0.0 ? -1.0 : 1.0, q.y < 0.0 ? -1.0 : 1.0);
    // Height of a rounded edge: flat in the middle, steeper and steeper towards the rim
    float t = clamp(1.0 - inside / edge, 0.0, 1.0);
    float slope = 1.0 - sqrt(max(1.0 - t * t, 0.0));
    float2 off = -n * slope * bend;
    // The three colours bend a little differently, as in real glass
    half3 c = half3(map.eval(p + off * 1.10).r, map.eval(p + off).g, map.eval(p + off * 0.90).b);
    half grey = dot(c, half3(0.3, 0.59, 0.11));
    c = clamp(mix(half3(grey), c, 1.45), 0.0, 1.0);
    // Thicker where the map is bright: white text must stay readable on the light map too
    float cover = veil.a + (1.0 - veil.a) * 0.62 * grey;
    c = mix(c, half3(veil.rgb), half(cover * (1.0 - 0.35 * slope)));
    // One light from the top left, its weaker reflection on the opposite rim
    float a = dot(n, normalize(float2(-0.55, -0.83)));
    float light = pow(max(a, 0.0), 2.0) + 0.50 * pow(max(-a, 0.0), 3.0);
    float rim = smoothstep(1.7 * px, 0.4 * px, inside);
    float glow = t * t * 0.13;
    c += half3(rim * (0.12 + 0.72 * light) + glow * (0.25 + light));
    return half4(clamp(c, 0.0, 1.0), 1.0);
}
"""
