package com.tobus.ui.widgetconfig

import com.tobus.data.model.settings.WidgetCameraMode
import com.tobus.data.model.settings.WidgetDirectionFilter
import com.tobus.data.model.settings.WidgetFramingRadius
import com.tobus.data.model.settings.WidgetMapConfig
import com.tobus.data.model.settings.WidgetThemeMode

/**
 * Pure builder for [WidgetMapConfig] shared by live preview rendering and widget confirmation
 * in [WidgetMapConfigStep]. Preserves the saved format where framingRadius and anchorStopId
 * are nulled outside the camera modes that use them.
 */
internal fun buildWidgetMapConfig(
    lineCode: String,
    directionFilter: WidgetDirectionFilter,
    cameraMode: WidgetCameraMode,
    framingRadius: WidgetFramingRadius,
    anchorStopId: String?,
    themeMode: WidgetThemeMode,
): WidgetMapConfig = WidgetMapConfig(
    lineCode = lineCode,
    directionFilter = directionFilter,
    cameraMode = cameraMode,
    framingRadius = if (cameraMode.supportsFramingRadius) framingRadius else null,
    anchorStopId = if (cameraMode == WidgetCameraMode.AROUND_FAVORITE_STOP) anchorStopId else null,
    themeMode = themeMode,
)
