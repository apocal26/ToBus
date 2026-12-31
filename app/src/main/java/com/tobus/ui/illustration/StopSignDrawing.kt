package com.tobus.ui.illustration

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** What moves in the stop sign, read while drawing only. As it is here, the sign is at rest. */
internal interface StopSignPose {
    /** 1 = still under the pavement, 0 = planted. */
    val rise: Float get() = 0f

    /** Place of the loading wave on the four LEDs; under -0.5 there is none. */
    val ledWave: Float get() = -1f
    val ledPulse: Float get() = 0f
    val favoriteGlow: Float get() = 0f
    val turnX: Float get() = 0f
    val turnY: Float get() = 0f
    val sway: Float get() = 0f
    val glintSweep: Float get() = 0f
    val metroBoost: Float get() = 0f

    object AtRest : StopSignPose
}

/**
 * The stop sign ("palina") of ToBus: one drawing for the stop card, where [InteractiveStopSignBadge] moves it, and for the
 * widgets, where it is a still picture (`WidgetMiniatures`). Everything that does not move is computed here, once; the result
 * draws it in a square slot of [size]. [portalClip] is the badge the sign comes out of, null when it stands by itself.
 */
internal fun stopSignDrawing(
    size: Size,
    density: Density,
    palette: StopSignPalette,
    isFavorite: Boolean,
    hasImminentArrival: Boolean,
    isMetro: Boolean,
    portalClip: Path?,
    pose: StopSignPose,
): DrawScope.() -> Unit {
    val w = size.width
    val h = size.height
    val everything = Path().apply { addRect(Rect(-w, -h, w * 2f, h * 2f)) }

    val framing = computeStopSignFraming(canvasWidthPx = w, canvasHeightPx = h)
    val isoScale = framing.isoScale
    val originX = framing.originX
    val originY = framing.originY

    fun iso(x: Float, y: Float, z: Float): Offset =
        projectIsoPoint(x, y, z, originX, originY, isoScale)

    val halfW = STOP_SIGN_BOARD_WIDTH * 0.5f
    val depth = STOP_SIGN_BOARD_DEPTH
    val zBot = STOP_SIGN_BOARD_Z_BOT
    val zTop = STOP_SIGN_BOARD_Z_TOP
    val boardH = zTop - zBot

    val bodyCornerR = (isoScale * 0.095f).coerceIn(1.8f, 4.4f)
    val panelCornerR = (isoScale * 0.055f).coerceIn(1.1f, 2.5f)
    val pillCornerR = (isoScale * 0.042f).coerceIn(0.8f, 1.8f)

    // 1. Sidewalk plinth + ground contact shadow (firmly seated inside pedestal)
    val poleX = depth * 0.5f
    val plinthCenter = iso(poleX, 0f, 0.02f)
    val shadowRx = (isoScale * 0.40f).coerceAtLeast(1f)
    val shadowRy = (isoScale * 0.17f).coerceAtLeast(1f)
    val contactShadowBrush = Brush.radialGradient(
        colors = listOf(
            palette.contactShadowColor,
            palette.contactShadowColor.copy(alpha = palette.contactShadowColor.alpha * 0.35f),
            Color.Transparent,
        ),
        center = Offset(plinthCenter.x, plinthCenter.y + shadowRy * 0.15f),
        radius = shadowRx * 1.18f,
    )

    val plinthRx = isoScale * 0.28f
    val plinthRy = isoScale * 0.125f
    val plinthHeightPx = (isoScale * 0.075f).coerceIn(1.4f, 3.2f)
    val plinthTopCenter = Offset(plinthCenter.x, plinthCenter.y - plinthHeightPx)
    val plinthSidePath = Path().apply {
        addOval(
            Rect(
                left = plinthCenter.x - plinthRx,
                top = plinthCenter.y - plinthRy,
                right = plinthCenter.x + plinthRx,
                bottom = plinthCenter.y + plinthRy,
            ),
        )
        addRect(
            Rect(
                left = plinthCenter.x - plinthRx,
                top = plinthTopCenter.y,
                right = plinthCenter.x + plinthRx,
                bottom = plinthCenter.y,
            ),
        )
    }
    val plinthTopRect = Rect(
        left = plinthTopCenter.x - plinthRx,
        top = plinthTopCenter.y - plinthRy,
        right = plinthTopCenter.x + plinthRx,
        bottom = plinthTopCenter.y + plinthRy,
    )

    // 2. Cylindrical metallic post with 3D horizontal shading + left specular wire
    val poleTopPt = iso(poleX, 0f, zBot + 0.04f)
    val poleHalfW = (with(density) { 2.6.dp.toPx() } * 0.5f).coerceIn(1.8f, 5.4f)
    val poleLeft = plinthTopCenter.x - poleHalfW
    val poleRight = plinthTopCenter.x + poleHalfW
    val poleRect = Rect(
        left = poleLeft,
        top = poleTopPt.y,
        right = poleRight,
        bottom = plinthTopCenter.y + plinthRy * 0.18f,
    )
    val poleBrush = Brush.horizontalGradient(
        colorStops = arrayOf(
            0.0f to palette.poleMid,
            0.28f to palette.poleLight,
            0.64f to palette.poleMid,
            1.0f to palette.poleShadow,
        ),
        startX = poleLeft,
        endX = poleRight,
    )
    // The board hides the light from the top of the post: without it the board looks glued on
    val boardShadeTop = iso(0f, 0f, zBot).y
    val boardShadeBottom = boardShadeTop + (poleRect.bottom - boardShadeTop) * 0.62f
    val boardShadeBrush = Brush.verticalGradient(
        colors = listOf(Color.Black.copy(alpha = 0.46f), Color.Transparent),
        startY = boardShadeTop,
        endY = boardShadeBottom,
    )
    val poleHighlightX = poleLeft + poleHalfW * 0.58f
    val poleHighlightStroke = (w * 0.011f).coerceIn(0.65f, 1.3f)

    // 3. Sculpted 3/4 isometric totem head (front broad face + right flank + beveled crown)
    val pBotFL = iso(0f, halfW, zBot)
    val pBotFR = iso(0f, -halfW, zBot)
    val pBotRR = iso(depth, -halfW, zBot)
    val pTopFL = iso(0f, halfW, zTop)
    val pTopFR = iso(0f, -halfW, zTop)
    val pTopRR = iso(depth, -halfW, zTop)
    val pTopRL = iso(depth, halfW, zTop)

    val frontFacePath = buildRoundedIsoPolyPath(
        listOf(pBotFL, pBotFR, pTopFR, pTopFL),
        cornerRadiusPx = bodyCornerR * 0.90f,
    )
    val flankPath = buildRoundedIsoPolyPath(
        listOf(pBotFR, pBotRR, pTopRR, pTopFR),
        cornerRadiusPx = bodyCornerR * 0.72f,
    )
    val crownPath = buildRoundedIsoPolyPath(
        listOf(pTopFR, pTopRR, pTopRL, pTopFL),
        cornerRadiusPx = bodyCornerR * 0.85f,
    )
    val outerOutline = buildRoundedIsoPolyPath(
        listOf(pBotFL, pBotFR, pBotRR, pTopRR, pTopRL, pTopFL),
        cornerRadiusPx = bodyCornerR * 0.92f,
    )

    val frontFaceBrush = Brush.verticalGradient(
        colors = listOf(palette.faceTop, palette.faceBottom),
        startY = pTopFL.y,
        endY = pBotFR.y,
    )
    val flankBrush = Brush.verticalGradient(
        colors = listOf(palette.flankTop, palette.flankBottom),
        startY = pTopFR.y,
        endY = pBotRR.y,
    )
    val crownBrush = Brush.linearGradient(
        colors = listOf(palette.crownFront, palette.crownRear),
        start = pTopFL,
        end = pTopRR,
    )

    // Helper to build a rounded quad strictly on the front isometric face (x = 0)
    fun frontQuad(yLeft: Float, yRight: Float, zLow: Float, zHigh: Float, cornerR: Float): Path =
        buildRoundedIsoPolyPath(
            listOf(
                iso(0f, yLeft, zLow),
                iso(0f, yRight, zLow),
                iso(0f, yRight, zHigh),
                iso(0f, yLeft, zHigh),
            ),
            cornerRadiusPx = cornerR,
        )

    val faceInsetY = STOP_SIGN_BOARD_WIDTH * 0.085f
    val yInnerL = halfW - faceInsetY
    val yInnerR = -halfW + faceInsetY

    // Band 1: Recessed obsidian electronic LED visor + 4 micro-LEDs
    // (sleek ultra-slim ~11% indicator slit on Metro totem so the red square + white "M" stays iconic & spacious)
    val ledPanelZTop = zTop - boardH * (if (isMetro) 0.055f else 0.07f)
    val ledPanelZBot = zTop - boardH * (if (isMetro) 0.165f else 0.37f)
    val ledPanelPath = frontQuad(yInnerL, yInnerR, ledPanelZBot, ledPanelZTop, panelCornerR * (if (isMetro) 0.65f else 1f))

    val ledCount = 4
    val ledMarginY = (yInnerL - yInnerR) * 0.08f
    val ledSpanY = (yInnerL - yInnerR) - ledMarginY * 2f
    val ledSlotY = ledSpanY / ledCount
    val ledHalfSlotY = ledSlotY * 0.33f
    val ledZMid = (ledPanelZTop + ledPanelZBot) * 0.5f
    val ledHalfZ = (ledPanelZTop - ledPanelZBot) * (if (isMetro) 0.26f else 0.24f)
    val ledPaths = List(ledCount) { idx ->
        val cy = yInnerL - ledMarginY - ledSlotY * (idx + 0.5f)
        frontQuad(
            yLeft = cy + ledHalfSlotY,
            yRight = cy - ledHalfSlotY,
            zLow = ledZMid - ledHalfZ,
            zHigh = ledZMid + ledHalfZ,
            cornerR = pillCornerR * 0.65f,
        )
    }
    val ledCenters = List(ledCount) { idx ->
        val cy = yInnerL - ledMarginY - ledSlotY * (idx + 0.5f)
        iso(0f, cy, ledZMid)
    }
    // Light of the four LEDs on the dark glass around them
    val ledPanelLightBrush = Brush.radialGradient(
        colors = listOf(palette.ledActiveColor, palette.ledActiveColor.copy(alpha = 0f)),
        center = iso(0f, 0f, ledZMid),
        radius = STOP_SIGN_BOARD_WIDTH * 0.50f * isoScale,
    )
    val ledGlowR = (isoScale * 0.068f).coerceIn(1.3f, 3.0f)

    val metroPlateZTop = ledPanelZBot - boardH * 0.038f
    val metroPlateZBot = zBot + boardH * 0.055f

    // Band 2 (~18% height): Direction / line accent band wrapping around to the 3D flank
    val bandZTop = ledPanelZBot - boardH * 0.055f
    val bandZBot = bandZTop - boardH * 0.175f
    val frontAccentBandPath = frontQuad(
        yLeft = halfW - 0.03f,
        yRight = -halfW + 0.03f,
        zLow = bandZBot,
        zHigh = bandZTop,
        cornerR = pillCornerR * 0.7f,
    )
    val flankAccentBandPath = buildRoundedIsoPolyPath(
        listOf(
            iso(0.015f, -halfW, if (isMetro) metroPlateZBot else bandZBot),
            iso(depth - 0.02f, -halfW, if (isMetro) metroPlateZBot else bandZBot),
            iso(depth - 0.02f, -halfW, if (isMetro) metroPlateZTop else bandZTop),
            iso(0.015f, -halfW, if (isMetro) metroPlateZTop else bandZTop),
        ),
        cornerRadiusPx = pillCornerR * 0.5f,
    )

    // Band 3 (Standard ~38% height): Satin lower route-lines card with 3 crisp geometric pills
    val lowerZTop = bandZBot - boardH * 0.05f
    val lowerZBot = zBot + boardH * 0.075f
    val lowerPanelPath = frontQuad(yInnerL, yInnerR, lowerZBot, lowerZTop, panelCornerR)

    val lowerH = lowerZTop - lowerZBot
    val pillInsetY = (yInnerL - yInnerR) * 0.09f
    val pLeft = yInnerL - pillInsetY
    val pRight = yInnerR + pillInsetY
    val pSpan = pLeft - pRight

    // Row 1: 1 accent route pill + 1 neutral route pill
    val row1ZTop = lowerZTop - lowerH * 0.16f
    val row1ZBot = lowerZTop - lowerH * 0.46f
    val routePillAccentPath = frontQuad(
        yLeft = pLeft,
        yRight = pLeft - pSpan * 0.42f,
        zLow = row1ZBot,
        zHigh = row1ZTop,
        cornerR = pillCornerR,
    )
    val routePillNeutral1Path = frontQuad(
        yLeft = pLeft - pSpan * 0.52f,
        yRight = pRight,
        zLow = row1ZBot,
        zHigh = row1ZTop,
        cornerR = pillCornerR,
    )
    // Row 2: 1 wide neutral route pill
    val row2ZTop = lowerZBot + lowerH * 0.40f
    val row2ZBot = lowerZBot + lowerH * 0.14f
    val routePillNeutral2Path = frontQuad(
        yLeft = pLeft,
        yRight = pLeft - pSpan * 0.68f,
        zLow = row2ZBot,
        zHigh = row2ZTop,
        cornerR = pillCornerR,
    )

    // Official Italian / Turin Metro main emblem (~66% height):
    // vivid red enameled square plate + bold flared white geometric "M" filled polygon
    // projected in true 3/4 isometric perspective (zero system font scaling artifacts!)
    val metroPlatePath = if (isMetro) {
        frontQuad(yInnerL, yInnerR, metroPlateZBot, metroPlateZTop, panelCornerR * 0.85f)
    } else {
        null
    }
    val metroPlateHighlightOverlayColor = palette.metroRedHighlight
    val metroMPath = if (isMetro) {
        // Helper mapping normalized emblem coordinates u (0=left..1=right),
        // v (0=bottom..1=top) directly onto the front isometric face
        fun emblemPt(u: Float, v: Float): Offset = iso(
            x = 0f,
            y = yInnerL + (yInnerR - yInnerL) * u,
            z = metroPlateZBot + (metroPlateZTop - metroPlateZBot) * v,
        )
        // Authentic Italian Metro "M" silhouette: outward-flared outer legs,
        // crisp flat crowns, deep central V, bold flat bottom apex
        val pts = listOf(
            emblemPt(0.070f, 0.155f), // bottom-left outer foot
            emblemPt(0.198f, 0.845f), // top-left outer shoulder
            emblemPt(0.388f, 0.845f), // top-left inner crown
            emblemPt(0.500f, 0.400f), // center upper V notch
            emblemPt(0.612f, 0.845f), // top-right inner crown
            emblemPt(0.802f, 0.845f), // top-right outer shoulder
            emblemPt(0.930f, 0.155f), // bottom-right outer foot
            emblemPt(0.792f, 0.155f), // bottom-right inner foot
            emblemPt(0.700f, 0.655f), // right inner underside peak
            emblemPt(0.568f, 0.155f), // center bottom right
            emblemPt(0.432f, 0.155f), // center bottom left
            emblemPt(0.300f, 0.655f), // left inner underside peak
            emblemPt(0.208f, 0.155f), // bottom-left inner foot
        )
        Path().apply {
            moveTo(pts[0].x, pts[0].y)
            for (idx in 1 until pts.size) {
                lineTo(pts[idx].x, pts[idx].y)
            }
            close()
        }
    } else {
        null
    }
    val metroPlateBorderStroke = Stroke(
        width = (w * 0.011f).coerceIn(0.65f, 1.2f),
        join = StrokeJoin.Round,
    )

    // Favorite warm-gold crown bezel trim (discreet inlaid strip on top crown)
    val favoriteCrownTrim = buildRoundedIsoPolyPath(
        listOf(
            iso(depth * 0.28f, halfW * 0.64f, zTop),
            iso(depth * 0.28f, -halfW * 0.64f, zTop),
            iso(depth * 0.76f, -halfW * 0.64f, zTop),
            iso(depth * 0.76f, halfW * 0.64f, zTop),
        ),
        cornerRadiusPx = pillCornerR * 0.8f,
    )

    // 4. Diagonal specular glass reflection clipped cleanly to front face
    val faceCenter = iso(0f, 0f, (zBot + zTop) * 0.5f)
    val glintW = STOP_SIGN_BOARD_WIDTH * 0.26f * isoScale
    val glintH = (boardH + STOP_SIGN_BOARD_WIDTH * ISO_SIN) * 1.35f * isoScale
    val frontGlintPath = Path().apply {
        val skew = glintH * 0.28f
        moveTo(faceCenter.x - glintW * 0.5f + skew, faceCenter.y - glintH * 0.62f)
        lineTo(faceCenter.x + glintW * 0.5f + skew, faceCenter.y - glintH * 0.62f)
        lineTo(faceCenter.x + glintW * 0.5f - skew, faceCenter.y + glintH * 0.62f)
        lineTo(faceCenter.x - glintW * 0.5f - skew, faceCenter.y + glintH * 0.62f)
        close()
    }

    val glintBrush = glassStreakBrush(palette.glintColor, faceCenter, glintW, lean = 0.56f / 1.24f)

    // Clipped & inset catchlight ridges (zero protruding corner whiskers!)
    val ridgeInset = bodyCornerR * 1.32f
    val ridgeFrontTop = insetSegment(pTopFL, pTopFR, ridgeInset)
    val ridgeRightTop = insetSegment(pTopFR, pTopRR, ridgeInset)
    val ridgeVertical = insetSegment(pTopFR, pBotFR, ridgeInset)

    val ridgeStrokeWidth = (w * 0.017f).coerceIn(0.9f, 1.8f)
    val outlineStroke = Stroke(width = (w * 0.015f).coerceIn(0.85f, 1.55f), join = StrokeJoin.Round)
    val visorBorderStroke = Stroke(width = (w * 0.011f).coerceIn(0.6f, 1.15f), join = StrokeJoin.Round)
    val riseTravelPx = h * 0.58f

    return {
        val risePx = pose.rise.coerceIn(0f, 1.2f) * riseTravelPx
        val wave = pose.ledWave
        val pulse = pose.ledPulse.coerceIn(0f, 1f)
        val favGlow = pose.favoriteGlow.coerceIn(0f, 1f)
        val glintNorm = computeWindshieldGlintShift(
            rotXDeg = pose.turnX,
            rotYDeg = pose.turnY + pose.sway * 0.85f,
            tapSweep = pose.glintSweep,
        )
        val glintShiftPx = glintNorm * (STOP_SIGN_BOARD_WIDTH * 0.44f * isoScale)

        clipPath(portalClip ?: everything) {
            translate(top = risePx) {
                // Ground contact shadow inside pedestal floor
                drawOval(
                    brush = contactShadowBrush,
                    topLeft = Offset(plinthCenter.x - shadowRx, plinthCenter.y - shadowRy * 0.85f),
                    size = Size(shadowRx * 2f, shadowRy * 2f),
                )

                // 1. Sidewalk plinth
                drawPath(path = plinthSidePath, color = palette.plinthSide)
                drawOval(
                    color = palette.plinthTop,
                    topLeft = plinthTopRect.topLeft,
                    size = plinthTopRect.size,
                )

                // 2. Cylindrical metallic post + specular wire highlight
                drawRect(
                    brush = poleBrush,
                    topLeft = poleRect.topLeft,
                    size = poleRect.size,
                )
                drawLine(
                    color = palette.poleHighlight,
                    start = Offset(poleHighlightX, poleRect.top + 1f),
                    end = Offset(poleHighlightX, poleRect.bottom - 1f),
                    strokeWidth = poleHighlightStroke,
                    cap = StrokeCap.Round,
                )

                drawRect(
                    brush = boardShadeBrush,
                    topLeft = Offset(poleLeft, boardShadeTop),
                    size = Size(poleHalfW * 2f, boardShadeBottom - boardShadeTop),
                )

                // 3. Sculpted 3D totem head (base seam seal prevents 1px corner pinhole)
                drawPath(path = outerOutline, color = palette.faceTop)
                drawPath(path = flankPath, brush = flankBrush)
                if (!isMetro) {
                    drawPath(path = flankAccentBandPath, color = palette.accentBand.copy(alpha = 0.78f))
                }
                drawPath(path = frontFacePath, brush = frontFaceBrush)
                drawPath(path = crownPath, brush = crownBrush)

                // Subtle favorite golden crown inlay when stop is favorited
                if (isFavorite) {
                    val trimColor = lerp(
                        palette.favoriteCrownColor,
                        Color.White,
                        (favGlow * 0.45f).coerceIn(0f, 0.45f),
                    )
                    drawPath(
                        path = favoriteCrownTrim,
                        color = trimColor,
                        alpha = (0.86f + favGlow * 0.14f).coerceIn(0f, 1f),
                    )
                }

                // Band 1: Recessed electronic GTT LED visor + 4 micro-LEDs
                // On Metro totem, keep the slim visor calm & understated at rest so the red M dominates cleanly
                drawPath(path = ledPanelPath, color = palette.ledPanelFill)
                // The metro visor stays calm at rest, so its light follows the wave and the pulse only
                val panelLight = if (wave >= -0.5f) 0.26f else (if (isMetro) 0f else 0.20f) + pulse * 0.16f
                drawPath(path = ledPanelPath, brush = ledPanelLightBrush, alpha = panelLight)
                drawPath(path = ledPanelPath, color = palette.ledPanelBorder, style = visorBorderStroke)

                val metroLedRestScale = if (isMetro && !hasImminentArrival && wave < -0.5f) 0.42f else 1f
                for (i in 0 until ledCount) {
                    val intensity = if (wave >= -0.5f) {
                        val dist = abs(i.toFloat() - wave)
                        (1f - dist * 0.72f).coerceIn(0.18f, 1f)
                    } else {
                        ((0.76f + pulse * 0.24f) * metroLedRestScale).coerceIn(0f, 1f)
                    }
                    val glowBoost = if (wave >= -0.5f) {
                        (1f - abs(i.toFloat() - wave) * 0.85f).coerceIn(0f, 1f)
                    } else {
                        pulse
                    }
                    // Crisp double soft halo at low opacity (zero milky blobs, zero allocations)
                    if (glowBoost > 0.04f) {
                        val c = ledCenters[i]
                        val haloScale = if (isMetro) 0.75f else 1f
                        drawCircle(
                            color = palette.ledActiveColor,
                            radius = ledGlowR * 1.42f * haloScale,
                            center = c,
                            alpha = (glowBoost * 0.14f).coerceIn(0f, 0.16f),
                        )
                        drawCircle(
                            color = palette.ledActiveColor,
                            radius = ledGlowR * 0.90f * haloScale,
                            center = c,
                            alpha = (glowBoost * 0.26f).coerceIn(0f, 0.28f),
                        )
                    }
                    val ledColor = lerp(
                        palette.ledIdleColor,
                        if (glowBoost > 0.5f) {
                            lerp(palette.ledActiveColor, Color.White, (glowBoost - 0.5f) * 0.45f)
                        } else {
                            palette.ledActiveColor
                        },
                        intensity,
                    )
                    drawPath(path = ledPaths[i], color = ledColor)
                }

                if (isMetro && metroPlatePath != null && metroMPath != null) {
                    // Official Turin Metro emblem: vivid red background + crisp bold white flared "M"
                    val mBoost = pose.metroBoost.coerceIn(0f, 1f)
                    val plateColor = lerp(
                        palette.metroRed,
                        metroPlateHighlightOverlayColor,
                        mBoost * 0.48f,
                    )
                    drawPath(path = metroPlatePath, color = plateColor)
                    drawPath(
                        path = metroPlatePath,
                        color = palette.silhouetteOutline.copy(alpha = 0.36f),
                        style = metroPlateBorderStroke,
                    )
                    drawPath(
                        path = metroMPath,
                        color = palette.metroLetterColor,
                    )
                } else {
                    // Band 2: Direction / line color accent stripe
                    drawPath(path = frontAccentBandPath, color = palette.accentBand)

                    // Band 3: Satin lower route-lines card with 3 crisp geometric pills
                    drawPath(path = lowerPanelPath, color = palette.lowerPanelFill)
                    drawPath(path = routePillAccentPath, color = palette.routePillAccent)
                    drawPath(path = routePillNeutral1Path, color = palette.routePillNeutral)
                    drawPath(path = routePillNeutral2Path, color = palette.routePillNeutral)
                }

                // 4. Reactive protective glass reflection clipped to front face
                val glintAlphaBoost = if (isMetro) {
                    (palette.glintColor.alpha + pose.metroBoost.coerceIn(0f, 1f) * 0.22f)
                        .coerceIn(0f, 0.72f)
                } else {
                    palette.glintColor.alpha
                }
                clipPath(frontFacePath) {
                    translate(left = glintShiftPx) {
                        drawPath(
                            path = frontGlintPath,
                            brush = glintBrush,
                            alpha = glintAlphaBoost,
                        )
                    }
                }

                // Clipped & inset catchlight ridges + refined outer silhouette outline
                clipPath(outerOutline) {
                    drawLine(
                        color = palette.ridgeCatchlight,
                        start = ridgeFrontTop.first,
                        end = ridgeFrontTop.second,
                        strokeWidth = ridgeStrokeWidth,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = palette.ridgeCatchlight.copy(alpha = palette.ridgeCatchlight.alpha * 0.85f),
                        start = ridgeRightTop.first,
                        end = ridgeRightTop.second,
                        strokeWidth = ridgeStrokeWidth * 0.92f,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = palette.ridgeCatchlight.copy(alpha = palette.ridgeCatchlight.alpha * 0.72f),
                        start = ridgeVertical.first,
                        end = ridgeVertical.second,
                        strokeWidth = ridgeStrokeWidth * 0.85f,
                        cap = StrokeCap.Round,
                    )
                }
                drawPath(
                    path = outerOutline,
                    color = palette.silhouetteOutline,
                    style = outlineStroke,
                )
            }
        }
    }
}
