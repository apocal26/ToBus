package com.tobus

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.test.core.app.ApplicationProvider
import com.tobus.data.model.settings.RouteColorPalette
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class WidgetExpressivePreSStyleTest {

    private fun themedContext(nightMode: Boolean): Context {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val cfg = Configuration(base.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (nightMode) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
        return base.createConfigurationContext(cfg)
    }

    private fun assertContrastAtLeast(
        label: String,
        fg: Int,
        bg: Int,
        minRatio: Double = 4.5,
    ) {
        val opaqueBg = Color.rgb(Color.red(bg), Color.green(bg), Color.blue(bg))
        val effectiveFg = if (Color.alpha(fg) < 255) ColorUtils.compositeColors(fg, opaqueBg) else fg
        val ratio = ColorUtils.calculateContrast(effectiveFg, opaqueBg)
        assertTrue(
            "$label contrast ${"%.2f".format(ratio)}:1 is below $minRatio:1 (fg=#${Integer.toHexString(fg)}, bg=#${Integer.toHexString(bg)})",
            ratio >= minRatio,
        )
    }

    @Test
    fun expressivePreS_fallbackTokensAndCobaltBadge_meetWcagAA_inBothLightAndDark() {
        for (isDark in listOf(false, true)) {
            val mode = if (isDark) "PreS-Dark" else "PreS-Light"
            val ctx = themedContext(nightMode = isDark)

            val surface = ContextCompat.getColor(ctx, R.color.widget_exp_surface)
            val card = ContextCompat.getColor(ctx, R.color.widget_exp_card)
            val mapPill = ContextCompat.getColor(ctx, R.color.widget_exp_map_pill)
            val primary = ContextCompat.getColor(ctx, R.color.widget_exp_primary)
            val onPrimary = ContextCompat.getColor(ctx, R.color.widget_exp_on_primary)
            val primaryContainer = ContextCompat.getColor(ctx, R.color.widget_exp_primary_container)
            val onPrimaryContainer = ContextCompat.getColor(ctx, R.color.widget_exp_on_primary_container)
            val rowHighlight = ContextCompat.getColor(ctx, R.color.widget_exp_row_highlight_bg)
            val secondaryContainer = ContextCompat.getColor(ctx, R.color.widget_exp_secondary_container)
            val onSecondaryContainer = ContextCompat.getColor(ctx, R.color.widget_exp_on_secondary_container)
            val tertiary = ContextCompat.getColor(ctx, R.color.widget_exp_tertiary)
            val onTertiary = ContextCompat.getColor(ctx, R.color.widget_exp_on_tertiary)
            val onSurface = ContextCompat.getColor(ctx, R.color.widget_exp_on_surface)
            val onSurfaceVariant = ContextCompat.getColor(ctx, R.color.widget_exp_on_surface_variant)
            val etaSchedBg = ContextCompat.getColor(ctx, R.color.widget_exp_eta_sched_bg)
            val liveBg = ContextCompat.getColor(ctx, R.color.widget_exp_live_bg)
            val liveInk = ContextCompat.getColor(ctx, R.color.widget_exp_live_ink)

            assertContrastAtLeast("$mode onSurface on surface", onSurface, surface)
            assertContrastAtLeast("$mode onSurfaceVariant on surface", onSurfaceVariant, surface)
            assertContrastAtLeast("$mode onSurface on card", onSurface, card)
            assertContrastAtLeast("$mode onSurfaceVariant on card", onSurfaceVariant, card)
            assertContrastAtLeast("$mode onSurface on mapPill", onSurface, mapPill)
            assertContrastAtLeast("$mode onSurfaceVariant on mapPill", onSurfaceVariant, mapPill)
            assertContrastAtLeast("$mode onPrimary on primary", onPrimary, primary)
            assertContrastAtLeast("$mode onPrimaryContainer on primaryContainer", onPrimaryContainer, primaryContainer)
            assertContrastAtLeast("$mode onPrimaryContainer on rowHighlight", onPrimaryContainer, rowHighlight)
            assertContrastAtLeast("$mode onSecondaryContainer on secondaryContainer", onSecondaryContainer, secondaryContainer)
            assertContrastAtLeast("$mode onTertiary on tertiary", onTertiary, tertiary)
            assertContrastAtLeast("$mode onSurfaceVariant on etaSchedBg", onSurfaceVariant, etaSchedBg)
            assertContrastAtLeast("$mode liveInk on liveBg", liveInk, liveBg)
            assertContrastAtLeast("$mode liveInk on card", liveInk, card)
            assertContrastAtLeast("$mode liveInk on rowHighlight", liveInk, rowHighlight)

            val alertPairs = listOf(
                "CRITICAL" to (R.color.widget_exp_alert_critical_ink to R.color.widget_exp_alert_critical_bg),
                "DISRUPTION" to (R.color.widget_exp_alert_disruption_ink to R.color.widget_exp_alert_disruption_bg),
                "NOTICE" to (R.color.widget_exp_alert_notice_ink to R.color.widget_exp_alert_notice_bg),
                "POSITIVE" to (R.color.widget_exp_alert_positive_ink to R.color.widget_exp_alert_positive_bg),
                "INFO" to (R.color.widget_exp_alert_info_ink to R.color.widget_exp_alert_info_bg),
            )
            for ((cat, pair) in alertPairs) {
                val ink = ContextCompat.getColor(ctx, pair.first)
                val bg = ContextCompat.getColor(ctx, pair.second)
                assertContrastAtLeast("$mode $cat status ink on alert card", ink, bg)
                assertContrastAtLeast("$mode $cat title onSurface on alert card", onSurface, bg)
                assertContrastAtLeast("$mode $cat body onSurfaceVariant on alert card", onSurfaceVariant, bg)
            }
        }

        val baseCtx = ApplicationProvider.getApplicationContext<Context>()
        val cobaltDrawable = ContextCompat.getDrawable(baseCtx, R.drawable.widget_badge_cobalt) as? GradientDrawable
        assertNotNull("Expected GradientDrawable for widget_badge_cobalt", cobaltDrawable)
        val cobaltFill = cobaltDrawable!!.color?.defaultColor
        assertNotNull("Expected solid fill color for widget_badge_cobalt", cobaltFill)
        assertContrastAtLeast(
            "Cobalt badge onPrimaryArgb on widget_badge_cobalt",
            RouteColorPalette.COBALT_MAGENTA.onPrimaryArgb,
            cobaltFill!!,
        )
        assertContrastAtLeast(
            "Cobalt badge explicit #0B0F1A on widget_badge_cobalt",
            0xFF0B0F1A.toInt(),
            cobaltFill,
        )
    }
}
