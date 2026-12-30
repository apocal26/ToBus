package com.tobus.ui.glass

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

/** Resizing a glass pill or morphing the dock must reuse the compiled shader and blur instead of recreating them every frame. */
class RealGlassLensCacheTest {
    private class FakeShader {
        var width = 0f
        var height = 0f
        var radius = 0f
        var edge = 0f
        var bend = 0f
        var density = 0f
        var veil = Color.Unspecified
    }

    private data class FakeBlur(val radius: Float)
    private class FakeEffect(val label: String)

    @Test
    fun `resizing a glass surface reuses one shader and one blur effect while updating uniforms`() {
        var shaderCount = 0
        var blurCount = 0
        var chainCount = 0
        var lastShader: FakeShader? = null

        val cache = LensEffectCache<FakeShader, FakeBlur, FakeEffect>(
            createShader = {
                shaderCount++
                FakeShader().also { lastShader = it }
            },
            applyUniforms = { shader, width, height, radius, edge, bend, density, veil ->
                shader.width = width
                shader.height = height
                shader.radius = radius
                shader.edge = edge
                shader.bend = bend
                shader.density = density
                shader.veil = veil
            },
            createBlur = { r ->
                blurCount++
                FakeBlur(r)
            },
            createBlurOnly = { b -> FakeEffect("blur:${b.radius}") },
            createLensChain = { _, b ->
                chainCount++
                FakeEffect("chain:$chainCount:${b.radius}")
            },
        )

        val veil = Color(0x8C10141F)
        val first = cache.effect(width = 400f, height = 100f, corner = 99f, edge = 36f, bend = 55f, blur = 14f, veil = veil, density = 2.75f)
        val same = cache.effect(width = 400f, height = 100f, corner = 99f, edge = 36f, bend = 55f, blur = 14f, veil = veil, density = 2.75f)
        assertSame(first, same)
        assertEquals(1, shaderCount)
        assertEquals(1, blurCount)
        assertEquals(1, chainCount)

        // Simulate 20 frames of horizontal pill resize during rapid line swipes
        var latest = first
        for (step in 1..20) {
            latest = cache.effect(
                width = 400f + step * 3f,
                height = 100f,
                corner = 99f,
                edge = 36f,
                bend = 55f,
                blur = 14f,
                veil = veil,
                density = 2.75f,
            )
        }
        assertNotSame(first, latest)
        assertEquals(1, shaderCount)
        assertEquals(1, blurCount)
        assertEquals(21, chainCount)
        assertEquals(460f, lastShader!!.width, 0.001f)
        assertEquals(50f, lastShader!!.radius, 0.001f) // clamped to minDim / 2
    }

    @Test
    fun `blur and density changes invalidate only what changed`() {
        var shaderCount = 0
        var blurCount = 0
        var chainCount = 0
        var blurOnlyCount = 0

        val cache = LensEffectCache<FakeShader, FakeBlur, FakeEffect>(
            createShader = {
                shaderCount++
                FakeShader()
            },
            applyUniforms = { _, _, _, _, _, _, _, _ -> },
            createBlur = { r ->
                blurCount++
                FakeBlur(r)
            },
            createBlurOnly = { b ->
                blurOnlyCount++
                FakeEffect("blur:${b.radius}")
            },
            createLensChain = { _, b ->
                chainCount++
                FakeEffect("chain:$chainCount:${b.radius}")
            },
        )

        val veil = Color(0x8C10141F)
        val e1 = cache.effect(300f, 90f, 45f, 20f, 30f, blur = 14f, veil = veil, density = 2.5f)
        val e2 = cache.effect(300f, 90f, 45f, 20f, 30f, blur = 14f, veil = veil, density = 3.0f)
        assertNotSame(e1, e2)
        assertEquals(1, shaderCount)
        assertEquals(1, blurCount)
        assertEquals(2, chainCount)

        // Changing blur radius rebuilds the blur effect without recompiling the shader
        val e3 = cache.effect(300f, 90f, 45f, 20f, 30f, blur = 28f, veil = veil, density = 3.0f)
        assertNotSame(e2, e3)
        assertEquals(1, shaderCount)
        assertEquals(2, blurCount)
        assertEquals(3, chainCount)

        // Blur-only path shares the cached native blur and invalidates when radius changes
        val b1 = cache.blurOnly(28f)
        val b2 = cache.blurOnly(28f)
        assertSame(b1, b2)
        assertEquals(2, blurCount)
        assertEquals(1, blurOnlyCount)

        val b3 = cache.blurOnly(16f)
        assertNotSame(b1, b3)
        assertEquals(3, blurCount)
        assertEquals(2, blurOnlyCount)
    }
}
