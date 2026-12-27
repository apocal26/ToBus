package com.tobus.widget

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.tobus.R
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** "Servizio regolare" in the alerts widget: seen cut on a 4x2 widget of a real phone (27/12/2026), under the shelter. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "xxhdpi")
class FavoriteAlertsEmptyBodyTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    /** Lays the real layout out at that size, and says which of the visible texts do not fit. */
    private fun cutTexts(widthDp: Int, heightDp: Int, lineCount: Int, body: String): List<String> {
        val isNarrow = FavoriteAlertsWidgetProvider.resolveLayoutProfile(widthDp, heightDp).isNarrowWidth
        val hasShelter = FavoriteAlertsWidgetProvider.showAlertsShelter(heightDp, isNarrow, lineCount)
        val hasBody = FavoriteAlertsWidgetProvider.showAlertsEmptyBody(hasShelter, heightDp)
        val density = context.resources.displayMetrics.density
        fun px(dp: Int) = (dp * density).toInt()
        val root = LayoutInflater.from(context).inflate(R.layout.widget_favorite_alerts, null)
        px(if (isNarrow) 10 else 12).let { root.setPadding(it, it, it, it) }
        fun show(id: Int, visible: Boolean) { root.findViewById<View>(id).visibility = if (visible) View.VISIBLE else View.GONE }
        show(R.id.alerts_widget_list, false)
        show(R.id.alerts_widget_empty_container, true)
        show(R.id.alerts_widget_shelter, hasShelter)
        show(R.id.alerts_widget_empty_body, hasBody)
        val texts = listOf(R.id.alerts_widget_empty_title to FavoriteAlertsWidgetProvider.allClearTitle(widthDp), R.id.alerts_widget_empty_body to body)
            .map { (id, text) -> root.findViewById<TextView>(id).also { it.text = text } }
        root.measure(
            View.MeasureSpec.makeMeasureSpec(px(widthDp), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(px(heightDp), View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        val box = root.findViewById<ViewGroup>(R.id.alerts_widget_empty_container)
        return texts.filter { it.visibility == View.VISIBLE }
            .filter { minOf(it.height, box.height - box.paddingBottom - it.top) < it.layout.height || it.top < 0 }
            .map { it.text.toString() }
    }

    @Test
    fun nothingIsCut_atAnyHeight_narrowAndWide() {
        val cut = mutableListOf<String>()
        for (height in 180..300 step 5) {
            for ((width, lines, body) in listOf(
                Triple(150, 1, "sulla linea 9"),
                Triple(150, 3, "sulle linee 4, 9, 35"),
                Triple(180, 2, "sulle linee 4, 9"),
                Triple(200, 5, "sulle linee 4, 9, 35, 55, 68"),
                Triple(330, 1, "Nessun avviso o deviazione attiva sulla linea 9."),
                Triple(330, 3, "Nessun avviso o deviazione attiva sulle linee 4, 9, 35."),
            )) {
                cutTexts(width, height, lines, body).forEach { cut += "$width x $height: $it" }
            }
        }
        assertTrue(cut.joinToString("\n"), cut.isEmpty())
    }

    @Test
    fun narrowWidgetWithSeveralLines_alwaysSaysWhichOnes() {
        for (height in 180..300 step 5) {
            val hasShelter = FavoriteAlertsWidgetProvider.showAlertsShelter(height, isNarrow = true, lineCount = 3)
            assertTrue("$height", FavoriteAlertsWidgetProvider.showAlertsEmptyBody(hasShelter, height))
        }
    }

    @Test
    fun shelterStaysOnTheUsualWideWidget() {
        assertTrue(FavoriteAlertsWidgetProvider.showAlertsShelter(210, isNarrow = false, lineCount = 3))
        assertFalse(FavoriteAlertsWidgetProvider.showAlertsShelter(180, isNarrow = false, lineCount = 3))
    }
}
