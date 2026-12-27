package com.tobus.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Bundle
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.tobus.R
import com.tobus.data.model.AppLocale
import com.tobus.notifications.StopNoticeKind
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Measures the real stops widget empty layout across heights (180-300 dp), narrow and wide widths,
 * and every [stopWidgetEmptyMessage] variant in both Italian and English so the shelter never clips text.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "xxhdpi")
class StopArrivalsEmptyBodyTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @After
    fun resetLocale() {
        AppLocale.setTestLocaleOverride(null)
    }

    private fun optionsFor(widthDp: Int, heightDp: Int): Bundle = Bundle().apply {
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, heightDp)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, heightDp)
    }

    /** Lays the real layout out at that size and returns empty message text if it does not fully fit. */
    private fun isEmptyTextCut(widthDp: Int, heightDp: Int, body: String): Boolean {
        val options = optionsFor(widthDp, heightDp)
        val densityMode = StopArrivalsWidgetProvider.resolveDensity(widthDp)
        val isNarrow = densityMode == StopWidgetRowCache.DensityMode.NARROW
        val hasShelter = StopArrivalsWidgetProvider.isTallEnoughForShelter(context, options)
        val density = context.resources.displayMetrics.density
        fun px(dp: Int) = (dp * density).toInt()

        val root = LayoutInflater.from(context).inflate(R.layout.widget_stop_arrivals, null)
        px(if (isNarrow) 10 else 12).let { root.setPadding(it, it, it, it) }

        root.findViewById<TextView>(R.id.stop_widget_title).text = "Stazione Porta Susa"
        root.findViewById<TextView>(R.id.stop_widget_subtitle).apply {
            text = stopWidgetSubtitle("1949", "L.4,9,35+1", "14:25", null, isNarrow)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (isNarrow) 11f else 12f)
        }
        root.findViewById<View>(R.id.stop_widget_list).visibility = View.GONE
        root.findViewById<View>(R.id.stop_widget_empty).visibility = View.VISIBLE
        root.findViewById<View>(R.id.stop_widget_shelter).visibility = if (hasShelter) View.VISIBLE else View.GONE

        val textView = root.findViewById<TextView>(R.id.stop_widget_empty_text).apply {
            text = body
        }

        root.measure(
            View.MeasureSpec.makeMeasureSpec(px(widthDp), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(px(heightDp), View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)

        val box = root.findViewById<ViewGroup>(R.id.stop_widget_empty)
        val availableHeight = box.height - box.paddingBottom - textView.top
        return textView.top < 0 || minOf(textView.height, availableHeight) < textView.layout.height
    }

    private fun messageVariants(): List<Pair<String, String>> = listOf(
        "savedBoardTime" to stopWidgetEmptyMessage("Stazione Porta Susa", emptyList(), "14:25", false, null),
        "nothingRead" to stopWidgetEmptyMessage("Stazione Porta Susa", emptyList(), null, true, null),
        "notice_suspended" to stopWidgetEmptyMessage("Stazione Porta Susa", emptyList(), null, false, StopNoticeKind.SUSPENDED),
        "notice_moved" to stopWidgetEmptyMessage("Stazione Porta Susa", emptyList(), null, false, StopNoticeKind.MOVED),
        "notice_other" to stopWidgetEmptyMessage("Stazione Porta Susa", emptyList(), null, false, StopNoticeKind.OTHER),
        "filtered_4_lines" to stopWidgetEmptyMessage("Stazione Porta Susa", listOf("4", "9", "35", "55"), null, false, null),
        "unfiltered" to stopWidgetEmptyMessage("Porta Nuova", emptyList(), null, false, null),
    )

    @Test
    fun emptyTextIsNeverCut_whenShelterIsShown() {
        val cut = mutableListOf<String>()
        for ((lang, isItalian) in listOf("IT" to true, "EN" to false)) {
            AppLocale.setTestLocaleOverride(isItalian)
            val variants = messageVariants()
            for (height in 180..300 step 5) {
                for (width in listOf(150, 165, 180, 190, 200, 230, 260, 290, 320, 330, 360)) {
                    if (!StopArrivalsWidgetProvider.isTallEnoughForShelter(context, optionsFor(width, height))) continue
                    for ((label, message) in variants) {
                        if (isEmptyTextCut(width, height, message)) {
                            cut += "$lang $width x $height [$label]: $message"
                        }
                    }
                }
            }
        }
        assertTrue("Cut texts with shelter shown (${cut.size}):\n${cut.joinToString("\n")}", cut.isEmpty())
    }

    @Test
    fun wideWidgetEmptyTextIsNeverCut_atAnyHeight() {
        val cut = mutableListOf<String>()
        for ((lang, isItalian) in listOf("IT" to true, "EN" to false)) {
            AppLocale.setTestLocaleOverride(isItalian)
            val variants = messageVariants()
            for (height in 180..300 step 5) {
                for (width in listOf(200, 260, 330)) {
                    for ((label, message) in variants) {
                        if (isEmptyTextCut(width, height, message)) {
                            val hasShelter = StopArrivalsWidgetProvider.isTallEnoughForShelter(context, optionsFor(width, height))
                            cut += "$lang $width x $height (shelter=$hasShelter) [$label]: $message"
                        }
                    }
                }
            }
        }
        assertTrue("Cut texts on wide widget (${cut.size}):\n${cut.joinToString("\n")}", cut.isEmpty())
    }

    @Test
    fun shelterStaysOnTallWidgetsAndStaysHiddenBelowThreshold() {
        assertFalse(StopArrivalsWidgetProvider.isTallEnoughForShelter(context, optionsFor(330, 180)))
        assertFalse(StopArrivalsWidgetProvider.isTallEnoughForShelter(context, optionsFor(150, 285)))
        // The usual 4x2 of a Pixel launcher: 360 x 224 dp. One threshold for every width would have taken the shelter away from it.
        assertTrue(StopArrivalsWidgetProvider.isTallEnoughForShelter(context, optionsFor(360, 224)))
        assertTrue(StopArrivalsWidgetProvider.isTallEnoughForShelter(context, optionsFor(150, 290)))
    }
}
