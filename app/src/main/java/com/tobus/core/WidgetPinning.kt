// Shared AppWidget pinning capability check used across Home screen widgets and settings.
package com.tobus.core

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Build

fun isPinWidgetSupported(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
    val manager = AppWidgetManager.getInstance(context.applicationContext)
    return manager.isRequestPinAppWidgetSupported
}
