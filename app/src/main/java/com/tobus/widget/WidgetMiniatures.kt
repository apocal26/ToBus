package com.tobus.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Log
import android.widget.RemoteViews
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.tobus.data.model.settings.UserWidgetSettings
import com.tobus.ui.illustration.StopSignPose
import com.tobus.ui.illustration.detourBarrierDrawing
import com.tobus.ui.illustration.emptyShelterDrawing
import com.tobus.ui.illustration.miniaturePalette
import com.tobus.ui.illustration.resolveStopSignPalette
import com.tobus.ui.illustration.stopSignDrawing
import com.tobus.ui.theme.AccentAmberLightMode
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.AccentEmeraldLightMode
import com.tobus.ui.theme.AccentGold
import com.tobus.ui.theme.AccentOrange
import com.tobus.ui.theme.AccentOrangeLightMode
import com.tobus.ui.theme.AccentRed
import com.tobus.ui.theme.AccentRedLightMode
import com.tobus.ui.theme.buildFallbackExpressiveScheme
import com.tobus.ui.theme.expressiveDirectionColors
import com.tobus.ui.theme.systemMaterialYouScheme
import kotlin.math.ceil

/**
 * The miniatures of the app as still pictures for the widgets. They come from the very drawing code of the screens: a widget
 * cannot show a sign or a shelter different from the ones in the app.
 */
internal object WidgetMiniatures {
    private const val SIGN_SLOT_DP = 42f
    private const val SIGN_WIDTH_DP = 30f

    /** The crown rises a little over its slot. */
    private const val SIGN_TOP_DP = 2f
    private const val SHELTER_WIDTH_DP = 96f
    private const val SHELTER_HEIGHT_DP = 66f
    private const val SHELTER_MARGIN_DP = 3f
    private const val BARRIER_WIDTH_DP = 35f
    private const val BARRIER_HEIGHT_DP = 30f

    /** Sharp enough on every phone, and still a few tens of KB: a widget update has a limited size. */
    private const val MAX_DENSITY = 3f

    fun showStopSign(context: Context, views: RemoteViews, viewId: Int, settings: UserWidgetSettings, useSecondaryAccent: Boolean, isMetro: Boolean) =
        show(context, views, viewId, settings) { isDark -> stopSign(context, settings, isDark, useSecondaryAccent, isMetro) }

    fun showShelter(context: Context, views: RemoteViews, viewId: Int, settings: UserWidgetSettings) =
        show(context, views, viewId, settings) { isDark -> shelter(context, settings, isDark) }

    fun showDetourBarrier(context: Context, views: RemoteViews, viewId: Int, settings: UserWidgetSettings) =
        show(context, views, viewId, settings) { isDark -> detourBarrier(context, settings, isDark) }

    /**
     * From Android 12 a widget can carry the picture for the light and for the dark theme, and changes it together with its
     * other colours; before, the right one comes with the next update.
     * It is only an ornament: if it cannot be drawn (little memory) the widget keeps the picture it has, and shows its times.
     */
    private fun show(context: Context, views: RemoteViews, viewId: Int, settings: UserWidgetSettings, draw: (isDark: Boolean) -> Bitmap) {
        runCatching {
            if (WidgetExpressiveTheme.isExpressive(settings) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                views.setIcon(viewId, "setImageIcon", Icon.createWithBitmap(draw(false)), Icon.createWithBitmap(draw(true)))
            } else {
                val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                views.setImageViewBitmap(viewId, draw(night == Configuration.UI_MODE_NIGHT_YES))
            }
        }.onFailure { Log.w("WidgetMiniatures", "Picture not drawn: ${it.message}") }
    }

    internal fun stopSign(context: Context, settings: UserWidgetSettings, isDark: Boolean, useSecondaryAccent: Boolean, isMetro: Boolean): Bitmap {
        val colors = Colors(context, settings, isDark)
        val route = settings.routeColorPalette
        // As in the stop card: the colour of the route on the map, in both styles
        val accent = Color(if (useSecondaryAccent) route.secondaryArgb else route.primaryArgb)
        val palette = resolveStopSignPalette(
            isExpressive = colors.isExpressive,
            isDarkSurface = colors.isDarkSurface,
            badgeAccent = accent,
            dirColors = if (colors.isExpressive) expressiveDirectionColors(accent, colors.scheme.surfaceContainerLow, colors.isDarkSurface) else null,
            colorScheme = colors.scheme,
            isFavorite = true,
            // Its green LEDs would stay on for minutes after the bus has gone
            hasImminentArrival = false,
            liveEmerald = colors.liveEmerald,
            amberInk = colors.amberInk,
            isMetro = isMetro,
        )
        return picture(context, SIGN_WIDTH_DP, SIGN_SLOT_DP + SIGN_TOP_DP) { density ->
            val slot = SIGN_SLOT_DP * density.density
            val drawSign = stopSignDrawing(
                Size(slot, slot), density, palette, isFavorite = true, hasImminentArrival = false, isMetro, portalClip = null, StopSignPose.AtRest,
            )
            translate(left = (size.width - slot) / 2f, top = SIGN_TOP_DP * density.density) { drawSign() }
        }
    }

    /** Barrier of the detours, with its lamp lit. */
    internal fun detourBarrier(context: Context, settings: UserWidgetSettings, isDark: Boolean): Bitmap {
        val palette = Colors(context, settings, isDark).miniatures(settings)
        return picture(context, BARRIER_WIDTH_DP, BARRIER_HEIGHT_DP) {
            val unit = size.width / 56f
            // Four units above it for the light around the lamp
            translate(top = size.height - 44f * unit) { detourBarrierDrawing(unit, palette)(1f, 0f) }
        }
    }

    internal fun shelter(context: Context, settings: UserWidgetSettings, isDark: Boolean): Bitmap {
        val colors = Colors(context, settings, isDark)
        val accent = colors.accent(settings)
        val palette = colors.miniatures(settings)
        return picture(context, SHELTER_WIDTH_DP, SHELTER_HEIGHT_DP) {
            // A corner of the roof and the shadow go a little beyond the space given to the drawing
            val margin = SHELTER_MARGIN_DP * it.density
            val drawShelter = emptyShelterDrawing(Size(size.width - margin * 2f, size.height - margin), palette, accent)
            translate(left = margin) { drawShelter(0f) }
        }
    }

    private fun picture(context: Context, widthDp: Float, heightDp: Float, draw: DrawScope.(Density) -> Unit): Bitmap {
        val density = Density(context.resources.displayMetrics.density.coerceIn(1f, MAX_DENSITY))
        val image = Bitmap.createBitmap(
            ceil(widthDp * density.density).toInt(),
            ceil(heightDp * density.density).toInt(),
            Bitmap.Config.ARGB_8888,
        )
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(image.asImageBitmap()), Size(image.width.toFloat(), image.height.toFloat())) { draw(density) }
        return image
    }

    /** What `ToBusThemeTokens` gives to the screens. Liquid Glass is always dark, as in the app. */
    private class Colors(context: Context, settings: UserWidgetSettings, isDark: Boolean) {
        val isExpressive = WidgetExpressiveTheme.isExpressive(settings)
        val isDarkSurface = isDark || !isExpressive
        private val isLight = !isDarkSurface
        val scheme: ColorScheme =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) systemMaterialYouScheme(context, isDarkSurface)
            else buildFallbackExpressiveScheme(settings.routeColorPalette, isDarkSurface)
        val liveEmerald = if (isLight) AccentEmeraldLightMode else AccentEmerald
        val amberInk = if (isLight) AccentAmberLightMode else AccentGold
        val orangeInk = if (isLight) AccentOrangeLightMode else AccentOrange
        val redInk = if (isLight) AccentRedLightMode else AccentRed

        fun accent(settings: UserWidgetSettings) = if (isExpressive) scheme.primary else Color(settings.routeColorPalette.primaryArgb)

        fun miniatures(settings: UserWidgetSettings) =
            miniaturePalette(isExpressive, isDarkSurface, accent(settings), scheme, amberInk, orangeInk, redInk)
    }
}
