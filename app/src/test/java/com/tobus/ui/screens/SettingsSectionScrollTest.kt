package com.tobus.ui.screens

import com.tobus.ui.settings.SETTINGS_SECTION_KEYS
import com.tobus.ui.settings.settingsTargetIndexForSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsSectionScrollTest {

    @Test
    fun firstSectionAlwaysStaysAtTopInBothLayouts() {
        val first = SETTINGS_SECTION_KEYS.first()
        assertEquals(0, settingsTargetIndexForSection(first, isWideScreen = true))
        assertEquals(0, settingsTargetIndexForSection(first, isWideScreen = false))
    }

    @Test
    fun compactAndWideMapEveryLaterSectionToMatchingKey() {
        for (idx in 1 until SETTINGS_SECTION_KEYS.size) {
            val key = SETTINGS_SECTION_KEYS[idx]
            assertEquals("wide index for $key", idx, settingsTargetIndexForSection(key, isWideScreen = true))
            assertEquals("compact index for $key", idx + 1, settingsTargetIndexForSection(key, isWideScreen = false))
        }
    }

    @Test
    fun unknownOrNullSectionReturnsNull() {
        assertNull(settingsTargetIndexForSection(null, isWideScreen = true))
        assertNull(settingsTargetIndexForSection("studio_top_bar", isWideScreen = true))
        assertNull(settingsTargetIndexForSection("widget_showcase_band", isWideScreen = false))
    }
}
