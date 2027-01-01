package com.tobus.widget

import com.tobus.data.preferences.getMapWidgetRenderedLine
import com.tobus.data.preferences.setMapWidgetRenderedLine
import android.app.Application
import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.tobus.data.preferences.ToBusPreferences
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Android empties the widgets on app update and restart: "already drawn, keep it" then kept a blank, dead widget. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapWidgetDrawnFlagTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val widgetId = 81

    /** A new process, as after an update or a restart. */
    private fun newProcess(): ToBusPreferences = ToBusPreferences::class.java
        .getDeclaredConstructor(Context::class.java)
        .apply { isAccessible = true }
        .newInstance(app)

    @Test
    fun `the drawing survives the end of the process`() {
        newProcess().setMapWidgetRenderedLine(widgetId, "4")
        assertEquals("4", newProcess().getMapWidgetRenderedLine(widgetId))
    }

    @Test
    fun `the drawing is gone after a restart`() {
        newProcess().setMapWidgetRenderedLine(widgetId, "4")
        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 7)
        assertEquals("", newProcess().getMapWidgetRenderedLine(widgetId))
    }

    @Test
    fun `the drawing is gone after an app update`() {
        newProcess().setMapWidgetRenderedLine(widgetId, "4")
        shadowOf(app.packageManager).getInternalMutablePackageInfo(app.packageName).lastUpdateTime += 1_000L
        assertEquals("", newProcess().getMapWidgetRenderedLine(widgetId))
    }

    @Test
    fun `a flag saved by v1_1_0 is not trusted`() {
        app.getSharedPreferences("tobus_device_local_prefs", Context.MODE_PRIVATE).edit()
            .putString("map_widget_rendered_line_$widgetId", "4")
            .putString("last_widget_rendered_line", "4")
            .commit()
        assertEquals("", newProcess().getMapWidgetRenderedLine(widgetId))
    }
}
