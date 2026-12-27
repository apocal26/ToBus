package com.tobus.widget

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoriteAlertsEmptyBodyTest {
    @Test
    fun emptyBody_hiddenWhenShelterFillsCompactHeight() {
        assertFalse(FavoriteAlertsWidgetProvider.showAlertsEmptyBody(hasShelter = true, heightDp = 180))
        assertFalse(FavoriteAlertsWidgetProvider.showAlertsEmptyBody(hasShelter = true, heightDp = 210))
        assertFalse(FavoriteAlertsWidgetProvider.showAlertsEmptyBody(hasShelter = true, heightDp = 239))
    }

    @Test
    fun emptyBody_visibleWhenTallOrWithoutShelter() {
        assertTrue(FavoriteAlertsWidgetProvider.showAlertsEmptyBody(hasShelter = true, heightDp = 240))
        assertTrue(FavoriteAlertsWidgetProvider.showAlertsEmptyBody(hasShelter = true, heightDp = 300))
        assertTrue(FavoriteAlertsWidgetProvider.showAlertsEmptyBody(hasShelter = false, heightDp = 140))
        assertTrue(FavoriteAlertsWidgetProvider.showAlertsEmptyBody(hasShelter = false, heightDp = 190))
    }
}
