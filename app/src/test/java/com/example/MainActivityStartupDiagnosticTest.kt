package com.example

import android.content.Context
import android.widget.FrameLayout
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.data.preferences.ToBusPreferences
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.maplibre.android.MapLibre
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.OnMapReadyCallback
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

import org.robolectric.shadows.ShadowViewGroup

@Implements(MapLibre::class)
class ShadowMapLibre {
    companion object {
        @JvmStatic
        @Implementation
        fun getInstance(context: Context): MapLibre? = null
    }
}

@Implements(MapView::class)
class ShadowMapView : ShadowViewGroup() {
    @Implementation
    fun __constructor__(context: Context, options: MapLibreMapOptions?) {}

    @Implementation
    fun onCreate(savedInstanceState: android.os.Bundle?) {}

    @Implementation
    fun onStart() {}

    @Implementation
    fun onResume() {}

    @Implementation
    fun onPause() {}

    @Implementation
    fun onStop() {}

    @Implementation
    fun onDestroy() {}

    @Implementation
    fun addOnDidFailLoadingMapListener(listener: MapView.OnDidFailLoadingMapListener) {}

    @Implementation
    fun removeOnDidFailLoadingMapListener(listener: MapView.OnDidFailLoadingMapListener) {}

    @Implementation
    fun getMapAsync(callback: OnMapReadyCallback) {}
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], shadows = [ShadowMapLibre::class, ShadowMapView::class])
class MainActivityStartupDiagnosticTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun launchesFreshInstallMainActivityWithoutCrash() {
        composeRule.waitForIdle()
        Thread.sleep(500)
        composeRule.waitForIdle()
    }
}
