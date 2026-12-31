package com.tobus.widget

import android.content.Context
import android.content.res.Configuration
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.tobus.R
import com.tobus.data.model.settings.MapStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The map credit must always be there, and must never get in the way: tiny, single corner, no overlaps. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetMapCreditTest {

    private val base = ApplicationProvider.getApplicationContext<Context>()

    private fun inflate(layout: Int, widthDp: Int, heightDp: Int, style: MapStyle, fontScale: Float = 1f): View {
        val config = Configuration(base.resources.configuration).apply { this.fontScale = fontScale }
        val context = base.createConfigurationContext(config)
        val views = RemoteViews(context.packageName, layout)
        views.setTextViewText(R.id.widget_time_pill, "23:22")
        WidgetMapCredit.apply(views, style)
        val density = context.resources.displayMetrics.density
        val (w, h) = (widthDp * density).toInt() to (heightDp * density).toInt()
        return views.apply(context, FrameLayout(context)).apply {
            measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
            )
            layout(0, 0, w, h)
        }
    }

    private val sizes = listOf(
        Triple(R.layout.widget_bus_map_square, 110, 110), // smallest size a launcher can give
        Triple(R.layout.widget_bus_map_square, 160, 160),
        Triple(R.layout.widget_bus_map, 340, 170),
    )

    @Test
    fun creditNeverTouchesTheTimePillNorTheWidgetEdge() {
        for ((layout, w, h) in sizes) for (style in MapStyle.entries) {
            val root = inflate(layout, w, h, style)
            val credit = root.findViewById<TextView>(R.id.widget_map_credit)
            val pill = root.findViewById<View>(R.id.widget_time_pill)
            assertEquals(WidgetMapCredit.labelFor(style), credit.text.toString())
            assertTrue("$w dp, $style: credit over the time pill", credit.left >= pill.right)
            assertTrue("$w dp, $style: credit outside the widget", credit.right <= root.width && credit.bottom <= root.height)
        }
    }

    @Test
    fun creditDoesNotGrowWithTheSystemFont() {
        val normal = inflate(R.layout.widget_bus_map_square, 160, 160, MapStyle.DARK)
        val huge = inflate(R.layout.widget_bus_map_square, 160, 160, MapStyle.DARK, fontScale = 2f)
        fun View.creditSize() = findViewById<TextView>(R.id.widget_map_credit).textSize
        assertEquals(normal.creditSize(), huge.creditSize(), 0.01f)
    }

    @Test
    fun openStreetMapIsAlwaysCredited() {
        for (style in MapStyle.entries) assertTrue(WidgetMapCredit.labelFor(style).contains("OpenStreetMap"))
    }
}
