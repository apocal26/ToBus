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
        val mapBackdrop = MapBackdrop.map
        val pages = if (isOverPages) MapBackdrop.pages else null
        if (mapBackdrop == null && pages.isNullOrEmpty()) return@drawBehind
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
            if (mapBackdrop != null) {
                translate(mapBackdrop.origin.x - at.x, mapBackdrop.origin.y - at.y) { drawLayer(mapBackdrop.layer) }
            }
            if (pages != null) {
                for (i in 0 until pages.size) {
                    val page = pages[i]
                    translate(page.origin.x - at.x, page.origin.y - at.y) { drawLayer(page.layer) }
                }
            }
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

/**
 * Reuses the compiled AGSL shader and native blur effect across size/corner animations (e.g. rapid top-pill
 * line swipes or Dynamic Island morphing) so resizing never recompiles the shader or reallocates the blur.
 */
internal class LensEffectCache<S, B, E>(
    private val createShader: () -> S,
    private val applyUniforms: (shader: S, width: Float, height: Float, radius: Float, edge: Float, bend: Float, density: Float, veil: Color) -> Unit,
    private val createBlur: (radius: Float) -> B,
    private val createBlurOnly: (blur: B) -> E,
    private val createLensChain: (shader: S, blur: B) -> E,
) {
    private var shader: S? = null
    private var blurRadius = Float.NaN
    private var cachedBlur: B? = null
    private var cachedBlurOnly: E? = null

    private var cachedEffect: E? = null
    private var lastWidth = Float.NaN
    private var lastHeight = Float.NaN
    private var lastCorner = Float.NaN
    private var lastEdge = Float.NaN
    private var lastBend = Float.NaN
    private var lastBlur = Float.NaN
    private var lastDensity = Float.NaN
    private var lastVeil = Color.Unspecified

    fun blurOnly(radius: Float): E {
        val b = blur(radius)
        val existing = cachedBlurOnly
        if (existing != null) return existing
        return createBlurOnly(b).also { cachedBlurOnly = it }
    }

    fun effect(
        width: Float,
        height: Float,
        corner: Float,
        edge: Float,
        bend: Float,
        blur: Float,
        veil: Color,
        density: Float,
    ): E {
        val existing = cachedEffect
        if (existing != null &&
            lastWidth == width &&
            lastHeight == height &&
            lastCorner == corner &&
            lastEdge == edge &&
            lastBend == bend &&
            lastBlur == blur &&
            lastDensity == density &&
            lastVeil == veil
        ) {
            return existing
        }
        val minDim = minOf(width, height)
        val s = shader ?: createShader().also { shader = it }
        applyUniforms(
            s,
            width,
            height,
            corner.coerceAtMost(minDim / 2f),
            edge.coerceAtMost(minDim / 2f),
            bend,
            density,
            veil,
        )
        val soft = blur(blur)
        return createLensChain(s, soft).also {
            cachedEffect = it
            lastWidth = width
            lastHeight = height
            lastCorner = corner
            lastEdge = edge
            lastBend = bend
            lastBlur = blur
            lastDensity = density
            lastVeil = veil
        }
    }

    private fun blur(radius: Float): B {
        val existing = cachedBlur
        if (existing != null && blurRadius == radius) return existing
        cachedBlurOnly = null
        return createBlur(radius).also {
            blurRadius = radius
            cachedBlur = it
        }
    }
}

/** Keeps the costly objects of one glass until its shape changes. */
private class Lens {
    private var outlined: Triple<Size, Float, Path>? = null
    private var blurCache: LensEffectCache<Unit, RenderEffect, androidx.compose.ui.graphics.RenderEffect>? = null
    private var lensCache: LensEffectCache<RuntimeShader, RenderEffect, androidx.compose.ui.graphics.RenderEffect>? = null

    @RequiresApi(31)
    fun blur(radius: Float): androidx.compose.ui.graphics.RenderEffect {
        val cache = blurCache ?: LensEffectCache<Unit, RenderEffect, androidx.compose.ui.graphics.RenderEffect>(
            createShader = {},
            applyUniforms = { _, _, _, _, _, _, _, _ -> },
            createBlur = { r -> RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP) },
            createBlurOnly = { it.asComposeRenderEffect() },
            createLensChain = { _, b -> b.asComposeRenderEffect() },
        ).also { blurCache = it }
        return cache.blurOnly(radius)
    }

    fun outline(size: Size, radius: Float): Path {
        outlined?.let { if (it.first == size && it.second == radius) return it.third }
        return Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(radius, radius))) }
            .also { outlined = Triple(size, radius, it) }
    }

    @RequiresApi(33)
    fun effect(size: Size, corner: Float, edge: Float, bend: Float, blur: Float, veil: Color, density: Float): androidx.compose.ui.graphics.RenderEffect {
        val cache = lensCache ?: LensEffectCache<RuntimeShader, RenderEffect, androidx.compose.ui.graphics.RenderEffect>(
            createShader = { RuntimeShader(LENS) },
            applyUniforms = { shader, width, height, radius, e, b, px, v ->
                shader.setFloatUniform("size", width, height)
                shader.setFloatUniform("radius", radius)
                shader.setFloatUniform("edge", e)
                shader.setFloatUniform("bend", b)
                shader.setFloatUniform("px", px)
                shader.setFloatUniform("veil", v.red, v.green, v.blue, v.alpha)
            },
            createBlur = { r -> RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP) },
            createBlurOnly = { it.asComposeRenderEffect() },
            createLensChain = { shader, soft ->
                RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(shader, "map"), soft).asComposeRenderEffect()
            },
        ).also { lensCache = it }
        return cache.effect(size.width, size.height, corner, edge, bend, blur, veil, density)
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
